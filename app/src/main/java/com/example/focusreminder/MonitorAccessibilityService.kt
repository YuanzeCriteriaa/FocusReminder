package com.example.focusreminder

import android.accessibilityservice.AccessibilityService
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.util.Log

/**
 * 无障碍服务：用于在后台稳定运行检测循环。
 * 无障碍服务由系统保障、在厂商 ROM 上不易被冻结，
 * 因此是让“到达阈值提醒”能在 OPPO 后台稳定弹出的可靠载体。
 * 本服务仅读取前台应用信息以计时，不执行任何自动操作。
 *
 * 抗冻结说明：OPPO 等厂商可能冻结进程内的 Handler 定时器，因此除 Handler 定时器外，
 * 这里还注册了 AlarmManager 周期闹钟（AlarmReceiver）作为兜底唤醒，并写入心跳供 UI 判断。
 */
class MonitorAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var helper: DetectionHelper? = null
    private lateinit var state: MonitorState
    private var lastEventPkg: String? = null

    private val tickRunnable = object : Runnable {
        override fun run() {
            // 定时器补充：用 UsageStats 判定前台应用
            doTick(lastEventPkg)
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    // 低频兜底定时器：即使长时间没有事件，也每 30 秒强制检测一次，
    // 用墙钟 elapsed 累计停留时长，尽量覆盖“在目标应用静止不动”的情况（如 5 分钟）。
    private val fallbackRunnable = object : Runnable {
        override fun run() {
            doTick(lastEventPkg)
            handler.postDelayed(this, FALLBACK_INTERVAL_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        state = MonitorState(this)
        val store = RuleStore(this)
        val session = SessionStore(this)
        helper = DetectionHelper(this, store, session)
        handler.removeCallbacks(tickRunnable)
        handler.removeCallbacks(fallbackRunnable)
        handler.post(tickRunnable)
        handler.postDelayed(fallbackRunnable, FALLBACK_INTERVAL_MS)
        scheduleAlarm(this)
        Log.d(TAG, "无障碍服务已连接，检测已开始（事件驱动+低频兜底+AlarmManager）")
        instance = this
        isConnectedFlag(this, true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 事件驱动：每次系统推送窗口事件时，用事件本身的前台包名立即检测一次。
        val pkg = event?.packageName?.toString()
        if (pkg == null) return
        lastEventPkg = pkg
        doTick(pkg)
    }

    private fun doTick(eventPkg: String?) {
        // 检测真的被触发，记录心跳（供 UI 判断是否被冻结）
        touchHeartbeat(this)
        // 若监控开关已关闭，则停止检测
        if (!state.enabled) {
            Log.d(TAG, "监控已停止，暂停检测")
            helper?.clearActive()
            return
        }
        if (eventPkg != null) {
            Log.d(TAG, "事件检测：$eventPkg")
            helper?.tickWithForeground(eventPkg)
        } else {
            helper?.tick()
        }
    }

    override fun onInterrupt() {
        // 系统中断时无特殊处理
    }

    override fun onUnbind(intent: Intent?): Boolean {
        handler.removeCallbacks(tickRunnable)
        handler.removeCallbacks(fallbackRunnable)
        cancelAlarm(this)
        helper = null
        instance = null
        isConnectedFlag(this, false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(tickRunnable)
        handler.removeCallbacks(fallbackRunnable)
        cancelAlarm(this)
        instance = null
        isConnectedFlag(this, false)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "MonitorAccessibility"
        private const val POLL_INTERVAL_MS = 5_000L
        private const val FALLBACK_INTERVAL_MS = 30_000L
        private const val ALARM_INTERVAL_MS = 30_000L
        private const val PREFS_NAME = "acc_state"
        private const val KEY_CONNECTED = "actually_connected"
        private const val KEY_LAST_HEARTBEAT = "last_heartbeat"

        /** 当前已连接的无障碍服务实例（用于执行“回主页”等全局动作） */
        @Volatile
        private var instance: MonitorAccessibilityService? = null

        /** 回到系统桌面（把当前前台应用切到后台）。返回是否执行成功。 */
        fun goHome(): Boolean {
            val svc = instance ?: return false
            return svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        }

        /**
         * AlarmManager 兜底回调（由 AlarmReceiver 调用）：
         * 无论服务实例是否在，都先写一次心跳；若实例存在且监控开启，则执行一次检测。
         * 返回是否真正触发了检测。
         */
        fun onAlarmTick(context: Context): Boolean {
            touchHeartbeat(context)
            val svc = instance ?: return false
            if (svc.state.enabled) {
                svc.doTick(svc.lastEventPkg)
                return true
            }
            return false
        }

        /** 记录检测心跳时间戳（供 UI 判断后台检测是否被冻结） */
        fun touchHeartbeat(context: Context) {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putLong(KEY_LAST_HEARTBEAT, System.currentTimeMillis()).apply()
        }

        /** 最近一次检测心跳时间戳；从未检测返回 0 */
        fun getLastHeartbeat(context: Context): Long {
            return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getLong(KEY_LAST_HEARTBEAT, 0L)
        }

        /** 注册 AlarmManager 周期兜底闹钟（OPPO 冻结 Handler 定时器时的备用唤醒） */
        private fun scheduleAlarm(context: Context) {
            val appCtx = context.applicationContext
            val am = appCtx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = PendingIntent.getBroadcast(
                appCtx, 0,
                Intent(appCtx, AlarmReceiver::class.java)
                    .setAction(AlarmReceiver.ACTION_ALARM),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.setRepeating(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + ALARM_INTERVAL_MS,
                ALARM_INTERVAL_MS,
                pi
            )
        }

        private fun cancelAlarm(context: Context) {
            val appCtx = context.applicationContext
            val am = appCtx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val pi = PendingIntent.getBroadcast(
                appCtx, 0,
                Intent(appCtx, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_ALARM),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.cancel(pi)
        }

        /** 记录/清除“服务真正连接运行”标志 */
        private fun isConnectedFlag(context: Context, connected: Boolean) {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_CONNECTED, connected).apply()
        }

        /** 无障碍服务是否真正连接运行中（用于区分“仅启用但未真正拉起”） */
        fun isActuallyRunning(context: Context): Boolean {
            return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_CONNECTED, false)
        }

        /** 检查本无障碍服务是否已开启 */
        fun isEnabled(context: Context): Boolean {
            val enabled = enabledServices(context)
            return enabled.any { it == context.packageName + "/" + MonitorAccessibilityService::class.java.name }
        }

        /** 无障碍设置页入口 Intent */
        fun settingsIntent(): Intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

        private fun enabledServices(context: Context): Set<String> {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return emptySet()
            return enabled.split(':').filter { it.isNotEmpty() }.toSet()
        }
    }
}
