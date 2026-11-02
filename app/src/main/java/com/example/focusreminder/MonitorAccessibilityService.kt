package com.example.focusreminder

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.example.focusreminder.core.notification.NotificationIds
import com.example.focusreminder.focus.overlay.FocusOverlayConfigStore
import com.example.focusreminder.focus.overlay.FocusOverlayController
import com.example.focusreminder.focus.service.HealthCheckScheduler
import kotlinx.coroutines.launch

/**
 * 无障碍服务：承载检测循环。
 * 无障碍服务由系统保障、在厂商 ROM 上不易被冻结。
 * 服务被杀后不再做 UsageStats 自动检测，只由 HealthCheckReceiver 发健康告警。
 */
class MonitorAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var helper: DetectionHelper? = null
    private lateinit var state: MonitorState
    private lateinit var session: SessionStore
    private var lastEventPkg: String? = null
    private var lastAppPkg: String? = null
    private var lastPresetCheck = 0L

    private val repository
        get() = (application as FocusBookApplication).container.focusRuleRepository

    private val tickRunnable = object : Runnable {
        override fun run() {
            // 定时轮询使用最后一次非系统 UI 的应用事件包名。
            // 通知/系统 UI 会把 lastEventPkg 留在 SystemUI，但不应影响目标应用判断。
            doTick(lastAppPkg)
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    private val fallbackRunnable = object : Runnable {
        override fun run() {
            doTick(lastAppPkg)
            handler.postDelayed(this, FALLBACK_INTERVAL_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        state = MonitorState(this)
        session = SessionStore(this)

        // 进程被杀/重启后，旧 start 可能把停机时间算进累计；
        // 用上次心跳判断是否已经中断超过 90 秒。
        val lastHeartbeat = getLastHeartbeat(this)
        if (lastHeartbeat > 0L &&
            System.currentTimeMillis() - lastHeartbeat > STALE_SESSION_MS
        ) {
            session.clearActive()
        }

        helper = DetectionHelper(
            this,
            { repository.currentEnabledRules() },
            session,
            { ruleId, packageName, startAt, endAt ->
                (application as FocusBookApplication).container.appScope.launch {
                    (application as FocusBookApplication).container.focusStatsRepository.recordSegment(
                        ruleId = ruleId,
                        packageName = packageName,
                        startAt = startAt,
                        endAt = endAt
                    )
                }
            },
            overlayConfigProvider = { FocusOverlayConfigStore(this).load() }
        ).also { detection ->
            detection.overlayController = FocusOverlayController(
                context = this,
                configProvider = { FocusOverlayConfigStore(this).load() },
                onLeave = { detection.onOverlayLeave() },
                onDelay = { detection.onOverlayDelay() },
                onRest = { detection.onOverlayRest(it) },
                onEmergency = { detection.onOverlayEmergency() },
                onCountdownFinished = { detection.onOverlayAutoHome() }
            )
        }
        (application as FocusBookApplication).container.appScope.launch {
            repository.refresh()
            val container = (application as FocusBookApplication).container
            container.focusPresetManager.ensureInitialized()
            container.focusPresetManager.checkExpiry()
        }

        handler.removeCallbacks(tickRunnable)
        handler.removeCallbacks(fallbackRunnable)
        handler.post(tickRunnable)
        handler.postDelayed(fallbackRunnable, FALLBACK_INTERVAL_MS)

        if (state.enabled && state.pausedUntil <= System.currentTimeMillis()) {
            HealthCheckScheduler.schedule(this)
        }
        cancelHealthNotification(this)

        instance = this
        isConnectedFlag(this, true)
        Log.d(TAG, "无障碍服务已连接，检测已开始（事件 + 5s + 30s+ 健康告警）")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        lastEventPkg = pkg
        // 遮罩事件可能来自本应用，不能把它当成离开目标应用。
        if (pkg == packageName && helper?.isOverlayShowing() == true) return
        if (pkg != packageName && !DetectionHelper.isTransientPackage(pkg)) {
            lastAppPkg = pkg
        }
        doTick(pkg)
    }

    private fun doTick(eventPkg: String?) {
        touchHeartbeat(this)
        maybeCheckPresetExpiry()

        if (!state.enabled) {
            helper?.shutdownEnforcement()
            helper?.clearActive()
            return
        }

        val now = System.currentTimeMillis()
        if (state.pausedUntil > now) {
            helper?.shutdownEnforcement()
            helper?.pauseAll(now)
            return
        }

        if (eventPkg != null) {
            helper?.tickWithForeground(eventPkg)
        } else {
            helper?.tick()
        }
    }

    private fun maybeCheckPresetExpiry() {
        val now = System.currentTimeMillis()
        if (now - lastPresetCheck < PRESET_CHECK_INTERVAL_MS) return
        lastPresetCheck = now
        val container = (application as FocusBookApplication).container
        container.appScope.launch {
            container.focusPresetManager.checkExpiry()
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        handler.removeCallbacks(tickRunnable)
        handler.removeCallbacks(fallbackRunnable)
        helper?.shutdownEnforcement()
        helper = null
        instance = null
        isConnectedFlag(this, false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(tickRunnable)
        handler.removeCallbacks(fallbackRunnable)
        helper?.shutdownEnforcement()
        instance = null
        isConnectedFlag(this, false)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "MonitorAccessibility"
        private const val POLL_INTERVAL_MS = 5_000L
        private const val FALLBACK_INTERVAL_MS = 30_000L
        private const val STALE_SESSION_MS = 90_000L
        private const val PRESET_CHECK_INTERVAL_MS = 10_000L

        private const val PREFS_NAME = "acc_state"
        private const val KEY_CONNECTED = "actually_connected"
        private const val KEY_LAST_HEARTBEAT = "last_heartbeat"

        @Volatile
        private var instance: MonitorAccessibilityService? = null

        /** 回到系统桌面（把当前前台应用切到后台）。返回是否执行成功。 */
        fun goHome(): Boolean {
            val svc = instance ?: return false
            return svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        }

        /** 设置页预览全屏遮罩；无障碍服务未连接时返回 false。 */
        fun showPreviewOverlay(): Boolean {
            val svc = instance ?: return false
            val detection = svc.helper ?: return false
            detection.showPreviewOverlay()
            return true
        }

        /** 记录检测心跳时间戳（供 UI 和健康检查判断后台是否被冻结）。 */
        fun touchHeartbeat(context: Context) {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_LAST_HEARTBEAT, System.currentTimeMillis())
                .apply()
        }

        /** 最近一次检测心跳时间戳；从未检测返回 0。 */
        fun getLastHeartbeat(context: Context): Long =
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getLong(KEY_LAST_HEARTBEAT, 0L)

        /** 取消健康告警。 */
        fun cancelHealthNotification(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NotificationIds.HEALTH)
        }

        private fun isConnectedFlag(context: Context, connected: Boolean) {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_CONNECTED, connected)
                .apply()
        }

        /** 无障碍服务是否真正连接运行中。 */
        fun isActuallyRunning(context: Context): Boolean =
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_CONNECTED, false)

        /** 检查本无障碍服务是否已开启。 */
        fun isEnabled(context: Context): Boolean {
            val enabled = enabledServices(context)
            return enabled.any {
                it == context.packageName + "/" + MonitorAccessibilityService::class.java.name
            }
        }

        /** 无障碍设置页入口。 */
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
