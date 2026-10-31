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

/**
 * 检测核心逻辑：判断当前前台应用、累计停留时长、触发提醒。
 * 规则由 [rulesProvider] 提供，检测服务不再直接依赖 SharedPreferences 规则存储。
 */
class DetectionHelper(
    private val context: Context,
    private val rulesProvider: () -> List<Rule>,
    private val session: SessionStore,
    private val segmentSink: (ruleId: Long, packageName: String, startAt: Long, endAt: Long) -> Unit =
        { _, _, _, _ -> }
) {
    private val TAG = "FocusDetection"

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

    private fun recordSegment(rule: Rule, startAt: Long, endAt: Long) {
        if (startAt > 0L && endAt > startAt) {
            segmentSink(rule.id, rule.packageName, startAt, endAt)
        }
    }

    private fun doCheck(current: String?) {
        val state = MonitorState(context)
        val now = System.currentTimeMillis()

        if (!state.enabled) {
            clearActive()
            return
        }
        if (state.pausedUntil > now) {
            pauseAll(now)
            return
        }
        if (!isScreenInteractive()) {
            pauseAll(now)
            return
        }

        val rules = rulesProvider().filter { it.enabled }
        if (rules.isEmpty()) {
            return
        }

        Log.d(TAG, "tick: foreground=$current")

        // 前台为监控 App 自己：不累计、不重置，仅暂停其它规则
        if (current == null || current == context.packageName) {
            pauseAll(now)
            return
        }

        // 瞬态豁免：SystemUI 通知栏、输入法等视为“用户仍停留在目标应用”
        if (isTransientOverlay(current)) {
            return
        }

        val rule = rules.firstOrNull { it.packageName == current }

        if (rule == null) {
            pauseAllExcept(rules, activeRuleId = null, now)
            resetTimedOutRules(rules, now)
            return
        }

        pauseAllExcept(rules, activeRuleId = rule.id, now)
        session.enter(rule.id, now, rule.shortLeaveGraceMillis)
        val elapsed = session.getTotalElapsed(rule.id, now)
        Log.d(
            TAG,
            "tick: 在 ${rule.appLabel} 已停留 ${elapsed / 1000} 秒 / 阈值 ${rule.thresholdMillis / 1000} 秒"
        )

        if (elapsed < rule.thresholdMillis) {
            return
        }

        if (rule.repeatIntervalMillis > 0L) {
            if (session.isAcknowledged(rule.id)) {
                val lastNotified = session.getLastNotified(rule.id)
                if (lastNotified != null && now - lastNotified < rule.thresholdMillis) {
                    return
                }
                notifyAlert(rule)
                session.markNotified(rule.id, now)
            } else {
                val lastAlert = session.getLastNotified(rule.id)
                if (lastAlert == null || now - lastAlert >= rule.repeatIntervalMillis) {
                    notifyAlert(rule)
                    session.markNotified(rule.id, now)
                }
            }
        } else {
            val lastNotified = session.getLastNotified(rule.id)
            if (lastNotified != null && now - lastNotified < rule.thresholdMillis) {
                return
            }
            notifyAlert(rule)
            session.markNotified(rule.id, now)
        }
    }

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
        val begin = end - 60_000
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
        if (foreground == context.packageName) return null
        return foreground
    }

    /** 瞬态系统覆盖层：系统 UI、输入法不算离开目标应用。 */
    private fun isTransientOverlay(packageName: String): Boolean {
        val lp = packageName.lowercase()
        if (lp == "android" || lp.startsWith("com.android.systemui")) return true
        if (lp.contains("inputmethod") || lp.contains(".ime")) return true
        if (IME_PACKAGES.any { lp == it || lp.startsWith("$it.") }) return true
        return false
    }

    private fun notifyAlert(rule: Rule) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val content = rule.message.ifBlank { "你已在「${rule.appLabel}」停留超过阈值，注意休息！" }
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

        val ackText = rule.ackText?.trim()
        val closeText = rule.closeText?.trim()

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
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
            .setContentText(content)
            .setStyle(Notification.BigTextStyle().bigText(content))
            .setContentIntent(pi)
            .setAutoCancel(true)

        if (!ackText.isNullOrBlank()) {
            builder.addAction(0, ackText, ackPi)
        }
        if (!closeText.isNullOrBlank()) {
            builder.addAction(0, closeText, closePi)
        }

        nm.notify(notificationId, builder.build())
    }

    companion object {
        private const val CHANNEL_ID = "focus_alert"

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
    }
}
