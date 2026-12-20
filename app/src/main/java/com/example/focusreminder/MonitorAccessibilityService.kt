package com.example.focusreminder

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.example.focusreminder.core.notification.NotificationIds
import com.example.focusreminder.focus.overlay.FocusOverlayConfigStore
import com.example.focusreminder.focus.overlay.FocusOverlayController
import com.example.focusreminder.focus.service.HealthCheckScheduler
import com.example.focusreminder.notifications.PaymentScreenDetector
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
    /** 专供专注计时自动监测的前台包名（含本应用本身，仅过滤瞬态包），避免切回时账误留旧包名。 */
    private var lastForegroundPkgForTimer: String? = null
    private var screenReceiverRegistered = false
    private var lastPresetCheck = 0L
    private var lastEventTick = 0L
    private var cachedHeartbeat = 0L
    private var lastHeartbeatFlush = 0L
    private var paymentDetector: PaymentScreenDetector? = null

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

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> notifyFocusTimerForeground(
                    pkg = lastForegroundPkgForTimer,
                    screenOffOrLocked = true
                )
                Intent.ACTION_USER_PRESENT -> notifyFocusTimerForeground(
                    pkg = lastForegroundPkgForTimer,
                    screenOffOrLocked = false
                )
            }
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
        cachedHeartbeat = lastHeartbeat
        lastHeartbeatFlush = System.currentTimeMillis()

        helper = DetectionHelper(
            this,
            { repository.currentEnabledRules() },
            session,
            state,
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
                onDelay = { detection.onOverlayDelay() },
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
        paymentDetector = PaymentScreenDetector(
            application as FocusBookApplication,
            (application as FocusBookApplication).container.appScope
        )
        registerScreenReceiverIfNeeded()
        Log.d(TAG, "无障碍服务已连接，检测已开始（事件 + 5s + 30s+ 健康告警）")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        lastEventPkg = pkg
        // 读屏捕捉微信支付成功页：独立于专注检测，不受下方节流影响
        if (pkg == PaymentScreenDetector.WECHAT_PACKAGE) {
            paymentDetector?.onAccessibilityEvent(event, rootInActiveWindow)
        }
        // 遮罩事件可能来自本应用，不能把它当成离开目标应用。
        if (pkg == packageName && helper?.isOverlayShowing() == true) return
        if (!DetectionHelper.isTransientPackage(pkg)) {
            lastForegroundPkgForTimer = pkg
        }
        if (pkg != packageName && !DetectionHelper.isTransientPackage(pkg)) {
            lastAppPkg = pkg
        }
        // 高峰期事件每秒多次：节流到 EVENT_TICK_THROTTLE_MS，漏掉的由 5s 轮询兜底。
        val now = System.currentTimeMillis()
        if (now - lastEventTick < EVENT_TICK_THROTTLE_MS) return
        lastEventTick = now
        doTick(pkg)
    }

    private fun doTick(eventPkg: String?) {
        updateHeartbeat()
        maybeCheckPresetExpiry()
        // v2.15.0 专注计时自动监测：独立于监控总开关，在 state.enabled 检查之前执行。
        val timerPkg = if (ComposeShellActivity.isForeground && helper?.isOverlayShowing() != true) {
            packageName
        } else {
            lastForegroundPkgForTimer
        }
        notifyFocusTimerForeground(pkg = timerPkg, screenOffOrLocked = isScreenOffOrLocked())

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

    /** 更新心跳：写内存缓存，每 HEARTBEAT_FLUSH_MS 才落盘一次，避免热路径每事件写 prefs。 */
    private fun updateHeartbeat() {
        val now = System.currentTimeMillis()
        cachedHeartbeat = now
        if (now - lastHeartbeatFlush >= HEARTBEAT_FLUSH_MS) {
            lastHeartbeatFlush = now
            writeHeartbeat(this, now)
        }
    }

    private fun isScreenOffOrLocked(): Boolean {
        val pm = getSystemService(PowerManager::class.java)
        val km = getSystemService(KeyguardManager::class.java)
        val interactive = pm?.isInteractive ?: true
        val locked = km?.isKeyguardLocked ?: false
        return !interactive || locked
    }

    private fun notifyFocusTimerForeground(pkg: String?, screenOffOrLocked: Boolean) {
        val app = application as? FocusBookApplication ?: return
        app.container.appScope.launch {
            runCatching {
                app.container.focusTimerController.onForegroundObserved(
                    packageName = pkg,
                    isScreenOffOrLocked = screenOffOrLocked
                )
            }
        }
    }

    private fun registerScreenReceiverIfNeeded() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(screenReceiver, filter)
            }
            screenReceiverRegistered = true
        }
    }

    private fun unregisterScreenReceiverIfNeeded() {
        if (!screenReceiverRegistered) return
        runCatching { unregisterReceiver(screenReceiver) }
        screenReceiverRegistered = false
    }

    /** 立即把内存中的心跳落盘（服务解绑/销毁时调用）。 */
    private fun flushHeartbeat() {
        if (cachedHeartbeat > 0L) {
            writeHeartbeat(this, cachedHeartbeat)
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        handler.removeCallbacks(tickRunnable)
        handler.removeCallbacks(fallbackRunnable)
        unregisterScreenReceiverIfNeeded()
        flushHeartbeat()
        helper?.shutdownEnforcement()
        helper = null
        instance = null
        isConnectedFlag(this, false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(tickRunnable)
        handler.removeCallbacks(fallbackRunnable)
        unregisterScreenReceiverIfNeeded()
        flushHeartbeat()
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
        private const val EVENT_TICK_THROTTLE_MS = 500L
        private const val HEARTBEAT_FLUSH_MS = 15_000L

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

        private fun writeHeartbeat(context: Context, timestamp: Long) {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_LAST_HEARTBEAT, timestamp)
                .apply()
        }

        /** 最近一次检测心跳时间戳；从未检测返回 0。 */
        fun getLastHeartbeat(context: Context): Long =
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getLong(KEY_LAST_HEARTBEAT, 0L)

        /**
         * UI 实时心跳：优先读本进程内存缓存（prefs 落盘节流 15s，直接读会显示
         * 「缓慢 20 秒前」假警报）；服务未连接时退回 prefs（进程被杀后仍有值）。
         */
        fun currentHeartbeat(context: Context): Long {
            val svc = instance ?: return getLastHeartbeat(context)
            return svc.cachedHeartbeat.takeIf { it > 0L } ?: getLastHeartbeat(context)
        }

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
