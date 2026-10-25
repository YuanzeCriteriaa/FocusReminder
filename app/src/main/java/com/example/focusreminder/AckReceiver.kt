package com.example.focusreminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.app.NotificationManager
import android.util.Log

/**
 * 接收“我知道了”确认动作：将该规则的提醒标记为已确认，并关闭对应的提醒通知，
 * 从而不再反复提醒。
 */
class AckReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val ruleId = intent.getLongExtra(EXTRA_RULE_ID, -1L)
        if (ruleId < 0) return
        val store = SessionStore(context)
        store.markAcknowledged(ruleId, true)
        // 点击确认后重置该规则的计时累计（保留“已确认”状态）：
        // 下次进入目标应用从 0 重新累计，不再延续此前的停留时长。
        store.resetTiming(ruleId)
        // 关闭该规则对应的提醒通知
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(ruleId.toInt())
        Log.d("AckReceiver", "已确认规则 $ruleId，重置计时并停止反复提醒")

        // 若点击的是“我知道了，关闭应用”，则通过无障碍回到桌面，把目标应用切到后台
        val shouldClose = intent.getBooleanExtra(EXTRA_CLOSE_APP, false)
        if (shouldClose) {
            val ok = MonitorAccessibilityService.goHome()
            Log.d("AckReceiver", "关闭应用（回桌面）执行结果：$ok")
        }
    }

    companion object {
        const val EXTRA_RULE_ID = "rule_id"
        const val EXTRA_CLOSE_APP = "close_app"
        const val ACTION_ACK = "com.example.focusreminder.ACTION_ACK"
    }
}
