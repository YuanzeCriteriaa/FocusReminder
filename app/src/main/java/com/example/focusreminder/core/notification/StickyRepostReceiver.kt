package com.example.focusreminder.core.notification

import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat

/**
 * 强提醒的"划掉重发"兜底。
 *
 * 提醒类通知均为 ongoing，正常情况下无法划掉；但 Android 14+ 允许用户
 * 划掉 ongoing 通知。这里通过 deleteIntent 在用户划掉的瞬间原样重发，
 * 直到用户点进 APP——程序化 cancel 不触发 deleteIntent，因此进 APP
 * 的清理不会被重发机制干扰。
 */
class StickyRepostReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_REPOST) return
        val id = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        @Suppress("DEPRECATION")
        val notification = intent.getParcelableExtra<Notification>(EXTRA_NOTIFICATION)
        if (id <= 0 || notification == null) return
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // 未授予通知权限时静默失败
        }
    }

    companion object {
        const val ACTION_REPOST = "com.example.focusreminder.ACTION_STICKY_REPOST"
        const val EXTRA_NOTIFICATION = "notification"
        const val EXTRA_NOTIFICATION_ID = "notification_id"

        fun deleteIntent(context: Context, notificationId: Int, notification: Notification): PendingIntent {
            val intent = Intent(context, StickyRepostReceiver::class.java).apply {
                action = ACTION_REPOST
                putExtra(EXTRA_NOTIFICATION_ID, notificationId)
                putExtra(EXTRA_NOTIFICATION, notification)
            }
            return PendingIntent.getBroadcast(
                context,
                notificationId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
