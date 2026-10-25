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
import android.util.Log

/**
 * 检测核心逻辑：判断当前前台应用、累计停留时长、触发提醒。
 * 被 MonitorService 与 MonitorWorker 共用。
 */
class DetectionHelper(
    private val context: Context,
    private val store: RuleStore,
    private val session: SessionStore
) {
    private val TAG = "MonitorService"

    fun tick() {
        // 用 UsageStats 自行判定前台应用
        doCheck(getForegroundPackage())
    }

    /**
     * 事件驱动检测：直接以给定前台包名进行计时判定，
     * 包名通常来自无障碍事件的 packageName，最实时准确。
     */
    fun tickWithForeground(packageName: String) {
        doCheck(packageName)
    }

    private fun doCheck(current: String?) {
        val rules = store.loadRules()
        if (rules.isEmpty()) {
            Log.d(TAG, "tick: no rules")
            return
        }

        Log.d(TAG, "tick: foreground=$current")
        val now = System.currentTimeMillis()

        // 前台为监控 App 自己（打开本 App/本 App 悬浮窗）：不累计、不重置，仅暂停其它规则
        if (current == null || current == context.packageName) {
            Log.d(TAG, "tick: 前台为本监控 App，暂停其它规则")
            pauseAllExcept(rules, activeRuleId = null, now)
            // 监控 App 自己的窗口不累计任何目标应用，但不清空，保持已有状态
            return
        }

        // 瞬态豁免：SystemUI 通知栏、输入法等视为“用户仍停留在目标应用”，
        // 既不计时增量也不暂停，保持当前的累计与在场状态。
        if (isTransientOverlay(current)) {
            Log.d(TAG, "tick: $current 为瞬态系统覆盖层，保持累计")
            return
        }

        val rule = rules.firstOrNull { it.packageName == current }

        // 当前不在任何规则内：把所有仍“在场”的规则暂停（短离开续算由 enter 决定），
        // 并重置已离开超时的规则。
        if (rule == null) {
            Log.d(TAG, "tick: $current 不在规则内，暂停其它在场规则")
            pauseAllExcept(rules, activeRuleId = null, now)
            resetTimedOutRules(rules, now)
            return
        }

        // 命中目标应用：先暂停其它规则（从 B 切到 A，B 应暂停），再对 A 累计。
        pauseAllExcept(rules, activeRuleId = rule.id, now)

        // 进入/继续 A 的在场计时；enter 用该规则自定义的短离开宽限决定续算或重置。
        session.enter(rule.id, now, rule.shortLeaveGraceMillis)
        val elapsed = session.getTotalElapsed(rule.id, now)
        Log.d(TAG, "tick: 在 ${rule.appLabel} 已停留 ${elapsed / 1000} 秒 / 阈值 ${rule.thresholdMillis / 1000} 秒")

        if (elapsed < rule.thresholdMillis) {
            Log.d(TAG, "tick: 尚未达到阈值，继续累计")
            return
        }

        if (rule.repeatIntervalMillis > 0L) {
            // “重复提醒”模式
            if (session.isAcknowledged(rule.id)) {
                // 已确认：按通常去重，一个阈值窗口内不再重复提醒
                val lastNotified = session.getLastNotified(rule.id)
                if (lastNotified != null && now - lastNotified < rule.thresholdMillis) {
                    Log.d(TAG, "tick: 已确认且去重窗口内，跳过")
                    return
                }
                Log.d(TAG, "tick: 达到阈值，触发提醒 ${rule.appLabel}")
                notifyAlert(rule)
                session.markNotified(rule.id, now)
            } else {
                // 未确认：按规则设置的间隔反复提醒直到确认
                val lastAlert = session.getLastNotified(rule.id)
                if (lastAlert == null || now - lastAlert >= rule.repeatIntervalMillis) {
                    Log.d(TAG, "tick: 未确认，按 ${rule.repeatIntervalMillis / 1000} 秒间隔反复提醒 ${rule.appLabel}")
                    notifyAlert(rule)
                    session.markNotified(rule.id, now)
                } else {
                    Log.d(TAG, "tick: 未确认但尚未到重复间隔，跳过")
                }
            }
        } else {
            // “不重复”模式：达到阈值只提醒一次，一个阈值窗口内去重
            val lastNotified = session.getLastNotified(rule.id)
            if (lastNotified != null && now - lastNotified < rule.thresholdMillis) {
                Log.d(TAG, "tick: 去重窗口内已提醒，跳过")
                return
            }
            Log.d(TAG, "tick: 达到阈值，触发提醒 ${rule.appLabel}（不重复）")
            notifyAlert(rule)
            session.markNotified(rule.id, now)
        }
    }

    /**
     * 暂停除 activeRuleId 外所有“正在场”的规则：
     * 把它们的在场段折入累计并记录离开时刻（短离开由 enter 决定后续算还是重置）。
     * 口径 P：一个应用离开/切换不影响其它应用的独立累计。
     */
    private fun pauseAllExcept(rules: List<Rule>, activeRuleId: Long?, now: Long) {
        for (r in rules) {
            if (r.id == activeRuleId) continue
            if (session.getStart(r.id) != 0L) {
                session.pause(r.id, now)
                Log.d(TAG, "tick: 暂停 ${r.appLabel}（离开目标应用）")
            }
        }
    }

    /**
     * 重置所有“离开已超过各自短离开宽限”的规则（即长离开 → 彻底重置）。
     */
    private fun resetTimedOutRules(rules: List<Rule>, now: Long) {
        for (r in rules) {
            val lastLeft = session.getLastLeft(r.id)
            if (lastLeft != 0L && now - lastLeft > r.shortLeaveGraceMillis) {
                session.resetRule(r.id)
                Log.d(TAG, "tick: ${r.appLabel} 离开超过 ${r.shortLeaveGraceMillis / 1000} 秒，彻底重置")
            }
        }
    }

    /** 清除所有会话计时（监控停止时调用） */
    fun clearActive() {
        session.clearActive()
    }

    /** 获取当前前台应用包名（通过最近一次 MOVE_TO_FOREGROUND 事件判定） */
    private fun getForegroundPackage(): String? {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val end = System.currentTimeMillis()
        val begin = end - 60_000
        val events = usm.queryEvents(begin, end)
        val event = UsageEvents.Event()
        var foreground: String? = null
        var lastEventType = -1
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            when (event.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                    foreground = event.packageName
                    lastEventType = event.eventType
                }
                UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                    if (event.packageName == foreground) foreground = null
                    lastEventType = event.eventType
                }
            }
        }
        Log.d(TAG, "getForegroundPackage -> $foreground  (事件类型=$lastEventType)")
        if (foreground == context.packageName) return null   // 前台是监控 App 自己，视为不在监控目标
        return foreground
    }

    /** 判断是否为瞬态系统覆盖层（通知栏 SystemUI、输入法键盘等）。
     *  这些出现时用户往往仍停留在目标应用，不应中断或清除已累计时长。
     *  注意：桌面 Launcher 不再豁免——回到桌面视为“离开目标应用”，走短离开暂停/重置。 */
    private fun isTransientOverlay(packageName: String): Boolean {
        val lp = packageName.lowercase()
        if (lp == "android" || lp.startsWith("com.android.systemui")) return true
        // 输入法/软键盘：含 inputmethod、ime，或为常见输入法包名。
        // 用户输入时仍停留在目标应用，不应因输入法抢前台而重置停留计时。
        if (lp.contains("inputmethod") || lp.contains(".ime")) return true
        if (IME_PACKAGES.any { lp == it || lp.startsWith("$it.") }) return true
        return false
    }

    private fun notifyAlert(rule: Rule) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val content = rule.message.ifBlank { "你已在「${rule.appLabel}」停留超过阈值，注意休息！" }

        val pi = PendingIntent.getActivity(
            context, rule.id.toInt(),
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // “我知道了”确认动作：点击后标记已确认并关闭通知，停止反复提醒
        val ackIntent = Intent(AckReceiver.ACTION_ACK).apply {
            setPackage(context.packageName)
            putExtra(AckReceiver.EXTRA_RULE_ID, rule.id)
        }
        val ackPi = PendingIntent.getBroadcast(
            context, rule.id.toInt(),
            ackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // “我知道了，关闭应用”：确认 + 通过无障碍回桌面把目标应用切到后台
        val closeIntent = Intent(AckReceiver.ACTION_ACK).apply {
            setPackage(context.packageName)
            putExtra(AckReceiver.EXTRA_RULE_ID, rule.id)
            putExtra(AckReceiver.EXTRA_CLOSE_APP, true)
        }
        val closePi = PendingIntent.getBroadcast(
            context, rule.id.toInt() + 1000,
            closeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // 按规则配置按钮文字；文字为 null 或空白则不显示对应按钮
        val ackText = rule.ackText?.trim()
        val closeText = rule.closeText?.trim()

        val notif: Notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "提醒", NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(channel)
            val b = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(rule.appLabel)
                .setContentText(content)
                .setStyle(Notification.BigTextStyle().bigText(content))
                .setContentIntent(pi)
            if (!ackText.isNullOrBlank()) b.addAction(0, ackText, ackPi)
            if (!closeText.isNullOrBlank()) b.addAction(0, closeText, closePi)
            b.setAutoCancel(true).build()
        } else {
            @Suppress("DEPRECATION")
            val b = Notification.Builder(context)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(rule.appLabel)
                .setContentText(content)
                .setStyle(Notification.BigTextStyle().bigText(content))
                .setContentIntent(pi)
            if (!ackText.isNullOrBlank()) b.addAction(0, ackText, ackPi)
            if (!closeText.isNullOrBlank()) b.addAction(0, closeText, closePi)
            b.setAutoCancel(true).build()
        }
        nm.notify(rule.id.toInt(), notif)
    }

    companion object {
        private const val CHANNEL_ID = "focus_reminder_alert"

        /** 常见输入法包名（用于豁免，防止输入法抢前台导致停留计时被重置）。
         *  覆盖主流输入法；其余通过包名含 inputmethod / .ime 兜底。 */
        private val IME_PACKAGES = listOf(
            "com.sohu.inputmethod.sogou",           // 搜狗输入法
            "com.tencent.qqpinyin",                 // 腾讯 QQ拼音
            "com.qq.pinyin",                        // QQ拼音（部分版本）
            "com.baidu.input",                      // 百度输入法
            "com.baidu.input_huawei",               // 华为·百度输入法定制
            "com.google.android.inputmethod.latin", // Gboard
            "com.iflytek.inputmethod",              // 讯飞输入法
            "com.swiftkey.swiftkey",                // SwiftKey
            "com.huawei.inputmethod",               // 华为输入法
            "com.bbk.inputmethod",                  // vivo 输入法
            "com.jeejen.family.ime"                 // 手心输入法（小米、OPPO 等）
        )
    }
}
