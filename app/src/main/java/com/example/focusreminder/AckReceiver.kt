package com.example.focusreminder

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * 接收「我知道了」确认动作：标记已确认、重置计时、关闭对应通知。
 * 也处理「划掉通知=延后」：只设置 snoozeUntil，不标记已确认。
 */
class AckReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val ruleId = intent.getLongExtra(EXTRA_RULE_ID, -1L)
        if (ruleId < 0) return
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)

        if (intent.action == ACTION_SNOOZE) {
            val minutes = intent.getIntExtra(EXTRA_SNOOZE_MINUTES, 10).coerceAtLeast(1)
            val store = SessionStore(context)
            store.setSnoozeUntil(ruleId, System.currentTimeMillis() + minutes * 60_000L)
            store.clearNotified(ruleId)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (notificationId > 0) nm.cancel(notificationId)
            Log.d("AckReceiver", "规则 $ruleId 通知被划掉，$minutes 分钟后继续提醒")
            return
        }

        val store = SessionStore(context)
        store.markAcknowledged(ruleId, true)
        store.resetTiming(ruleId)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (notificationId > 0) {
            nm.cancel(notificationId)
        }
        Log.d("AckReceiver", "已确认规则 $ruleId，重置计时并停止反复提醒")

        val shouldClose = intent.getBooleanExtra(EXTRA_CLOSE_APP, false)
        if (shouldClose) {
            val ok = MonitorAccessibilityService.goHome()
            Log.d("AckReceiver", "关闭应用（回桌面）执行结果：$ok")
        }
    }

    companion object {
        const val EXTRA_RULE_ID = "rule_id"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
        const val EXTRA_CLOSE_APP = "close_app"
        const val EXTRA_SNOOZE_MINUTES = "snooze_minutes"
        const val ACTION_ACK = "com.example.focusreminder.ACTION_ACK"
        const val ACTION_SNOOZE = "com.example.focusreminder.ACTION_SNOOZE"
    }
}
