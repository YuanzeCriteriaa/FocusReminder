package com.example.focusreminder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.util.Log
import com.example.focusreminder.focus.overlay.FocusOverlayConfig
import com.example.focusreminder.focus.overlay.FocusOverlayConfigStore
import com.example.focusreminder.focus.overlay.FocusOverlayController

/**
 * 检测核心逻辑：判断当前前台应用、累计停留时长、触发通知和强拦截。
 * 规则由 [rulesProvider] 提供，检测服务不再直接依赖 SharedPreferences 规则存储。
 */
class DetectionHelper(
    private val context: Context,
    private val rulesProvider: () -> List<Rule>,
    private val session: SessionStore,
    private val segmentSink: (ruleId: Long, packageName: String, startAt: Long, endAt: Long) -> Unit =
        { _, _, _, _ -> },
    private val overlayConfigProvider: () -> FocusOverlayConfig
) {
    private val TAG = "FocusDetection"
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    var overlayController: FocusOverlayController? = null

    fun isOverlayShowing(): Boolean =
        overlayController?.isShowing == true || enforcement.values.any { it.overlayShowing }

    private data class EnforcementState(
        var graceUntil: Long = 0L,
        var snoozeUntil: Long = 0L,
        var restUntil: Long = 0L,
        var emergencyUntil: Long = 0L,
        var overlayShowing: Boolean = false,
        var lastExtensionAt: Long = 0L
    )

    private val enforcement = mutableMapOf<Long, EnforcementState>()
    private var activeRule: Rule? = null
    private var activeElapsed: Long = 0L
    private var activeCanDelay: Boolean = false
    private var lastKnownForeground: String? = null

    fun tick() {
        doCheck(getForegroundPackage())
    }

    fun tickWithForeground(packageName: String) {
        doCheck(packageName)
    }

    /** 暂停所有在场规则（快捷暂停 / 停止监控 / 息屏时调用）。 */
    fun pauseAll(now: Long = System.currentTimeMillis()) {
        for (rule in rulesProvider()) {
            val start = session.getStart(rule.id)
            if (start != 0L) {
                session.pause(rule.id, now)
                recordSegment(rule, start, now)
            }
        }
    }

    /** 记录并清除所有会话计时（监控停止时调用）。 */
    fun clearActive() {
        pauseAll()
        session.clearActive()
    }

    /** 监控被用户停止/暂停时清理强拦截状态。 */
    fun shutdownEnforcement() {
        Log.d(TAG, "清理强拦截状态（监控停止/暂停/无规则）")
        overlayController?.hide()
        enforcement.clear()
        activeRule = null
        activeElapsed = 0L
    }

    fun onOverlayLeave() {
        val rule = activeRule
        Log.d(TAG, "遮罩操作：立即离开")
        overlayController?.hide()
        rule?.let {
            session.resetRule(it.id)
            notificationManager.cancel(it.notificationId)
        }
        MonitorAccessibilityService.goHome()
        clearActiveEnforcement()
    }

    fun onOverlayAutoHome() = onOverlayLeave()

    fun onOverlayDelay() {
        val rule = activeRule ?: return
        val now = System.currentTimeMillis()
        val state = enforcement.getOrPut(rule.id) { EnforcementState() }
        if (!canDelay(state, now)) return
        Log.d(TAG, "遮罩操作：再坚持 5 分钟")
        overlayController?.hide()
        state.overlayShowing = false
        state.graceUntil = 0L
        state.snoozeUntil = now + EXTENSION_MILLIS
        state.lastExtensionAt = now
        notificationManager.cancel(rule.notificationId)
        session.resetRule(rule.id)
        clearActiveEnforcement()
    }

    fun onOverlayRest(minutes: Int) {
        val rule = activeRule ?: return
        val now = System.currentTimeMillis()
        val state = enforcement.getOrPut(rule.id) { EnforcementState() }
        Log.d(TAG, "遮罩操作：休息 $minutes 分钟")
        overlayController?.hide()
        state.overlayShowing = false
        state.graceUntil = 0L
        state.snoozeUntil = 0L
        state.restUntil = now + minutes.coerceIn(1, 180) * 60_000L
        notificationManager.cancel(rule.notificationId)
        session.resetRule(rule.id)
        clearActiveEnforcement()
    }

    fun onOverlayEmergency() {
        val rule = activeRule ?: return
        val now = System.currentTimeMillis()
        val state = enforcement.getOrPut(rule.id) { EnforcementState() }
        Log.d(TAG, "遮罩操作：紧急使用 60 秒")
        overlayController?.hide()
        state.overlayShowing = false
        state.graceUntil = 0L
        state.emergencyUntil = now + EMERGENCY_MILLIS
        notificationManager.cancel(rule.notificationId)
        session.resetRule(rule.id)
        clearActiveEnforcement()
    }

    private fun clearActiveEnforcement() {
        activeRule = null
        activeElapsed = 0L
        activeCanDelay = false
    }

    /** 设置页预览遮罩，不写入真实规则状态。 */
    fun showPreviewOverlay() {
        val previewRule = Rule(
            id = -1L,
            packageName = context.packageName,
            appLabel = "预览应用",
            thresholdMillis = 10 * 60_000L,
            message = "这是强拦截遮罩预览，按钮和倒计时都可实际操作。",
            notificationId = 0
        )
        activeRule = previewRule
        activeElapsed = 12 * 60_000L
        activeCanDelay = true
        overlayController?.show(
            rule = previewRule,
            elapsedMillis = activeElapsed,
            canDelay = true,
            countdownOverride = 60
        )
    }

    private fun recordSegment(rule: Rule, startAt: Long, endAt: Long) {
        if (startAt > 0L && endAt > startAt) {
            segmentSink(rule.id, rule.packageName, startAt, endAt)
        }
    }

    private fun doCheck(current: String?) {
        val monitorState = MonitorState(context)
        val now = System.currentTimeMillis()

        if (!monitorState.enabled) {
            shutdownEnforcement()
            clearActive()
            return
        }
        if (monitorState.pausedUntil > now) {
            shutdownEnforcement()
            pauseAll(now)
            return
        }
        if (!isScreenInteractive()) {
            hideOverlayForScreenOff()
            pauseAll(now)
            return
        }

        val rules = rulesProvider().filter { it.enabled }
        if (rules.isEmpty()) {
            shutdownEnforcement()
            return
        }

        Log.d(TAG, "tick: foreground=$current")

        if (current == null) {
            // 前台查询偶发为空时不做“已离开”判断，避免遮罩被误关。
            pauseAll(now)
            return
        }
        if (current == context.packageName) {
            handleLeavingTarget(rules, now)
            pauseAll(now)
            return
        }

        if (isTransientOverlay(current)) {
            return
        }

        val rule = rules.firstOrNull { it.packageName == current }
        if (rule == null) {
            handleLeavingTarget(rules, now)
            pauseAllExcept(rules, activeRuleId = null, now)
            resetTimedOutRules(rules, now)
            return
        }

        val state = enforcement.getOrPut(rule.id) { EnforcementState() }

        if (state.overlayShowing) {
            activeRule = rule
            activeElapsed = session.getTotalElapsed(rule.id, now)
            return
        }

        if (state.restUntil > now) {
            pauseAllExcept(rules, rule.id, now)
            return
        }
        if (state.restUntil != 0L) {
            state.restUntil = 0L
            session.resetRule(rule.id)
            beginGrace(rule, state, now)
            return
        }

        if (state.emergencyUntil > now) {
            pauseAllExcept(rules, rule.id, now)
            return
        }
        if (state.emergencyUntil != 0L) {
            state.emergencyUntil = 0L
            session.resetRule(rule.id)
            beginGrace(rule, state, now)
            return
        }

        if (state.snoozeUntil > now) {
            pauseAllExcept(rules, rule.id, now)
            session.enter(rule.id, now, rule.shortLeaveGraceMillis)
            return
        }
        if (state.snoozeUntil != 0L) {
            state.snoozeUntil = 0L
            session.resetRule(rule.id)
            beginGrace(rule, state, now)
            return
        }

        pauseAllExcept(rules, rule.id, now)
        session.enter(rule.id, now, rule.shortLeaveGraceMillis)
        val elapsed = session.getTotalElapsed(rule.id, now)
        activeRule = rule
        activeElapsed = elapsed
        Log.d(
            TAG,
            "tick: 在 ${rule.appLabel} 已停留 ${elapsed / 1000} 秒 / 阈值 ${rule.thresholdMillis / 1000} 秒"
        )

        if (elapsed < rule.thresholdMillis) {
            if (state.graceUntil != 0L) state.graceUntil = 0L
            return
        }

        if (!rule.strongMode && now < session.getSnoozeUntil(rule.id)) {
            return
        }

        if (rule.strongMode) {
            if (state.graceUntil == 0L) {
                beginGrace(rule, state, now)
                return
            }
            if (now < state.graceUntil) {
                Log.d(TAG, "强拦截宽限剩余 ${(state.graceUntil - now) / 1000} 秒")
                return
            }
            showOverlay(rule, state, now, elapsed)
            return
        }

        if (rule.repeatIntervalMillis > 0L) {
            if (session.isAcknowledged(rule.id)) {
                val lastNotified = session.getLastNotified(rule.id)
                if (lastNotified != null && now - lastNotified < rule.thresholdMillis) {
                    return
                }
                notifyAlert(rule, strong = false)
                session.markNotified(rule.id, now)
            } else {
                val lastAlert = session.getLastNotified(rule.id)
                if (lastAlert == null || now - lastAlert >= rule.repeatIntervalMillis) {
                    notifyAlert(rule, strong = false)
                    session.markNotified(rule.id, now)
                }
            }
        } else {
            val lastNotified = session.getLastNotified(rule.id)
            if (lastNotified != null && now - lastNotified < rule.thresholdMillis) {
                return
            }
            notifyAlert(rule, strong = false)
            session.markNotified(rule.id, now)
        }
    }

    private fun beginGrace(rule: Rule, state: EnforcementState, now: Long) {
        val config = overlayConfigProvider().sanitized()
        state.graceUntil = now + config.graceSeconds * 1_000L
        Log.d(
            TAG,
            "开始宽限：${rule.appLabel}，${config.graceSeconds} 秒后遮罩，graceUntil=${state.graceUntil}"
        )
        notifyAlert(rule, strong = true)
        session.markNotified(rule.id, now)
    }

    private fun showOverlay(rule: Rule, state: EnforcementState, now: Long, elapsed: Long) {
        val controller = overlayController
        if (controller == null) {
            state.graceUntil = now + GRACE_RETRY_MILLIS
            Log.e(TAG, "遮罩控制器未初始化，稍后重试")
            return
        }
        state.graceUntil = 0L
        state.overlayShowing = true
        activeRule = rule
        activeElapsed = elapsed
        activeCanDelay = canDelay(state, now)
        // 遮罩覆盖期间用户并没有在使用目标应用，停止累计，避免总时长虚高。
        val sessionStart = session.getStart(rule.id)
        if (sessionStart != 0L) {
            session.pause(rule.id, now)
            recordSegment(rule, sessionStart, now)
        }
        notificationManager.cancel(rule.notificationId)
        controller.show(rule, elapsed, activeCanDelay)
        Log.d(TAG, "显示强拦截遮罩：${rule.appLabel}，已停留 ${elapsed / 1000} 秒")
        if (!controller.isShowing) {
            state.overlayShowing = false
            state.graceUntil = now + GRACE_RETRY_MILLIS
            Log.e(TAG, "遮罩显示失败，稍后重试")
        }
    }

    private fun handleLeavingTarget(rules: List<Rule>, now: Long) {
        for (rule in rules) {
            val state = enforcement[rule.id] ?: continue
            if (state.overlayShowing) {
                overlayController?.hide()
                state.overlayShowing = false
                state.graceUntil = 0L
                // 按用户选择：遮罩期间按 Home/切走视为一次 60 秒紧急使用
                state.emergencyUntil = now + EMERGENCY_MILLIS
                session.resetRule(rule.id)
                notificationManager.cancel(rule.notificationId)
            } else if (state.graceUntil != 0L) {
                state.graceUntil = 0L
                session.resetRule(rule.id)
            }
        }
        clearActiveEnforcement()
    }

    private fun hideOverlayForScreenOff() {
        overlayController?.hide()
        enforcement.values.forEach {
            it.overlayShowing = false
            it.graceUntil = 0L
        }
        clearActiveEnforcement()
    }

    private fun canDelay(state: EnforcementState, now: Long): Boolean =
        state.lastExtensionAt == 0L || now - state.lastExtensionAt >= EXTENSION_COOLDOWN_MILLIS

    private fun pauseAllExcept(rules: List<Rule>, activeRuleId: Long?, now: Long) {
        for (rule in rules) {
            if (rule.id == activeRuleId) continue
            val start = session.getStart(rule.id)
            if (start != 0L) {
                session.pause(rule.id, now)
                recordSegment(rule, start, now)
            }
        }
    }

    private fun resetTimedOutRules(rules: List<Rule>, now: Long) {
        for (rule in rules) {
            val lastLeft = session.getLastLeft(rule.id)
            if (lastLeft != 0L && now - lastLeft > rule.shortLeaveGraceMillis) {
                val start = session.getStart(rule.id)
                if (start != 0L) {
                    recordSegment(rule, start, now)
                }
                session.resetRule(rule.id)
            }
        }
    }

    private fun isScreenInteractive(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isInteractive
    }

    private fun getForegroundPackage(): String? {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val end = System.currentTimeMillis()
        // 60 秒窗口在长时间停留时拿不到新的前台事件，扩大窗口并缓存最近一次结果。
        val begin = end - 5 * 60_000
        val events = usm.queryEvents(begin, end)
        val event = UsageEvents.Event()
        var foreground: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            when (event.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                    foreground = event.packageName
                }

                UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                    if (event.packageName == foreground) foreground = null
                }
            }
        }
        if (foreground != null) {
            lastKnownForeground = foreground
        }
        val resolved = foreground ?: lastKnownForeground
        if (resolved == context.packageName) return null
        return resolved
    }

    /** 瞬态系统覆盖层：系统 UI、输入法不算离开目标应用。 */
    private fun isTransientOverlay(packageName: String): Boolean =
        isTransientPackage(packageName)

    private fun notifyAlert(rule: Rule, strong: Boolean) {
        val content = rule.message.ifBlank { "你已在「${rule.appLabel}」停留超过阈值，注意休息！" }
        val finalContent = if (strong) {
            val grace = overlayConfigProvider().sanitized().graceSeconds
            "$content；$grace 秒后将全屏强制休息"
        } else {
            content
        }
        val notificationId = rule.notificationId.takeIf { it > 0 }
            ?: ((rule.syncId.hashCode() and 0x7FFFFFFF) % 9_999 + 1)

        val pi = PendingIntent.getActivity(
            context,
            notificationId * 10,
            Intent(context, ComposeShellActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val ackIntent = Intent(AckReceiver.ACTION_ACK).apply {
            setPackage(context.packageName)
            putExtra(AckReceiver.EXTRA_RULE_ID, rule.id)
            putExtra(AckReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val ackPi = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 1,
            ackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val closeIntent = Intent(AckReceiver.ACTION_ACK).apply {
            setPackage(context.packageName)
            putExtra(AckReceiver.EXTRA_RULE_ID, rule.id)
            putExtra(AckReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            putExtra(AckReceiver.EXTRA_CLOSE_APP, true)
        }
        val closePi = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 2,
            closeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val swipeSnoozePi = if (!strong && !rule.notificationSticky) {
            val snoozeIntent = Intent(AckReceiver.ACTION_SNOOZE).apply {
                setPackage(context.packageName)
                putExtra(AckReceiver.EXTRA_RULE_ID, rule.id)
                putExtra(AckReceiver.EXTRA_NOTIFICATION_ID, notificationId)
                putExtra(AckReceiver.EXTRA_SNOOZE_MINUTES, rule.swipeSnoozeMinutes)
            }
            PendingIntent.getBroadcast(
                context,
                notificationId * 10 + 3,
                snoozeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            null
        }

        val ackText = rule.ackText?.trim()
        val closeText = rule.closeText?.trim()

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "专注提醒", NotificationManager.IMPORTANCE_HIGH)
            )
            Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }

        builder
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(rule.appLabel)
            .setContentText(finalContent)
            .setStyle(Notification.BigTextStyle().bigText(finalContent))
            .setContentIntent(pi)
            .setOngoing(strong || rule.notificationSticky)
            .setAutoCancel(false)
            .setOnlyAlertOnce(false)

        swipeSnoozePi?.let(builder::setDeleteIntent)

        if (!strong && !ackText.isNullOrBlank()) {
            builder.addAction(0, ackText, ackPi)
        }
        if (!closeText.isNullOrBlank()) {
            builder.addAction(0, closeText, closePi)
        }

        notificationManager.notify(notificationId, builder.build())
    }

    companion object {
        private const val CHANNEL_ID = "focus_alert"
        private const val EXTENSION_MILLIS = 5 * 60 * 1000L
        private const val EXTENSION_COOLDOWN_MILLIS = 30 * 60 * 1000L
        private const val EMERGENCY_MILLIS = 60 * 1000L
        private const val GRACE_RETRY_MILLIS = 5 * 1000L

        private val IME_PACKAGES = listOf(
            "com.sohu.inputmethod.sogou",
            "com.tencent.qqpinyin",
            "com.qq.pinyin",
            "com.baidu.input",
            "com.baidu.input_huawei",
            "com.google.android.inputmethod.latin",
            "com.iflytek.inputmethod",
            "com.swiftkey.swiftkey",
            "com.huawei.inputmethod",
            "com.bbk.inputmethod",
            "com.jeejen.family.ime"
        )

        fun isTransientPackage(packageName: String): Boolean {
            val lp = packageName.lowercase()
            if (lp == "android" || lp.startsWith("com.android.systemui")) return true
            if (lp.contains("inputmethod") || lp.contains(".ime")) return true
            if (IME_PACKAGES.any { lp == it || lp.startsWith("$it.") }) return true
            return false
        }
    }
}
