package com.example.focusreminder.focus.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.MonitorAccessibilityService
import com.example.focusreminder.MonitorState
import com.example.focusreminder.core.notification.NotificationIds
import com.example.focusreminder.core.notification.StickyRepostReceiver

/**
 * 无障碍服务被系统杀掉时，只发健康告警，不做 UsageStats 自动检测。
 * 心跳恢复后自动取消告警。
 */
class HealthCheckReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val now = System.currentTimeMillis()
        val state = MonitorState(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (!state.enabled || state.pausedUntil > now) {
            nm.cancel(NotificationIds.HEALTH)
            return
        }

        val lastHeartbeat = MonitorAccessibilityService.getLastHeartbeat(context)
        val enabledAt = state.enabledAt
        if (enabledAt == 0L) {
            state.enabledAt = now
        }
        val reference = if (lastHeartbeat > 0L) lastHeartbeat else enabledAt

        val stale = reference > 0L && now - reference > STALE_THRESHOLD_MS
        if (!stale) {
            nm.cancel(NotificationIds.HEALTH)
            return
        }

        val pi = PendingIntent.getActivity(
            context,
            NotificationIds.HEALTH,
            Intent(context, ComposeShellActivity::class.java).apply {
                putExtra(EXTRA_OPEN_PERMISSIONS, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "检测健康",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
            Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }

        val notification = builder
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("专注提醒检测已停止")
            .setContentText("点此重新开启无障碍服务")
            .setStyle(Notification.BigTextStyle().bigText("检测心跳已超过 70 秒未更新。请点此进入权限页，重新开启无障碍服务。"))
            .setContentIntent(pi)
            // 强提醒：不可划掉，只能进入 APP 结束
            .setOngoing(true)
            .setAutoCancel(false)
            .build()
        notification.deleteIntent = StickyRepostReceiver.deleteIntent(
            context,
            NotificationIds.HEALTH,
            notification
        )
        nm.notify(NotificationIds.HEALTH, notification)
    }

    companion object {
        const val EXTRA_OPEN_PERMISSIONS = "open_permissions"
        private const val CHANNEL_ID = "monitor_health"
        private const val STALE_THRESHOLD_MS = 70_000L
    }
}
