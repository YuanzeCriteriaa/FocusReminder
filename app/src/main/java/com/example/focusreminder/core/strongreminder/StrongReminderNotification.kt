package com.example.focusreminder.core.strongreminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.core.notification.NotificationIds

/**
 * 强提醒大卡（v2.9.14）。HIGH 渠道 heads-up 横幅 + 锁屏可见；豁免免扰照弹（同 v2.9.11
 * 截止先例：不参与 QuietHours 顺延）。渠道名一次定好，发布后不可改（v2.9.11 渠道名固化教训）。
 * step① 系统富样式（BigTextStyle）；step② 换 RemoteViews 大窗格（底色/点线/胶囊按钮）。
 */
object StrongReminderNotification {
    const val CHANNEL_ID = "strong_reminder"
    const val CHANNEL_NAME = "强提醒"
    const val CHANNEL_DESC = "强提醒：Wakeup 式大卡到点提醒（课程/日程/待办/提醒通用）"

    const val ACTION_FOCUS = "com.example.focusreminder.strongreminder.ACTION_FOCUS"
    const val ACTION_TODO_DONE = "com.example.focusreminder.strongreminder.ACTION_TODO_DONE"
    const val ACTION_REMINDER_DONE = "com.example.focusreminder.strongreminder.ACTION_REMINDER_DONE"
    const val EXTRA_ITEM_ID = "strong_item_id"
    const val EXTRA_OCCURRENCE_KEY = "strong_occurrence_key"

    fun notificationId(type: String, itemId: Long, occurrenceKey: Long): Int =
        NotificationIds.strongReminderNotificationId(
            StrongReminderCard.typeCode(type), itemId, occurrenceKey
        )

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
                description = CHANNEL_DESC
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
        )
    }

    fun post(
        context: Context,
        spec: StrongCardSpec,
        ongoing: Boolean,
        deleteIntent: android.app.PendingIntent? = null
    ) {
        ensureChannel(context)
        val id = notificationId(spec.type, spec.itemId, spec.occurrenceKey)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(spec.headline)
            .setContentText(spec.subtitle)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(listOf(spec.subtitle, spec.statusLine).filter { it.isNotBlank() }.joinToString("\n"))
            )
            .setSubText(spec.cornerText)
            .setContentIntent(openIntent(context, spec))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            // 同卡换文案静默；首次弹出照常响铃横幅。
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(false)
        spec.colorHex?.let { hex ->
            runCatching { builder.setColor(Color.parseColor(hex)) }
        }
        if (ongoing) {
            builder.setOngoing(true)
        }
        if (spec.showFocusButton) {
            builder.addAction(
                0, "开专注",
                actionIntent(context, ACTION_FOCUS, spec, offset = 1)
            )
        }
        if (spec.showDoneButton) {
            val label = if (spec.type == StrongReminderCard.TYPE_TODO) "✓ 完成" else "✓ 完成"
            builder.addAction(
                0, label,
                actionIntent(context, doneActionFor(spec.type), spec, offset = 2)
            )
        }
        try {
            val manager = NotificationManagerCompat.from(context)
            // 非静默（首弹/间隔型每次到点）先撤再发强制响铃横幅；静默（链换「正在上课」文案）
            // 原地更新，靠 setOnlyAlertOnce 不重响。
            if (!spec.silent) manager.cancel(id)
            val notification = builder.setOnlyAlertOnce(true).build()
            if (deleteIntent != null) notification.deleteIntent = deleteIntent
            manager.notify(id, notification)
        } catch (_: SecurityException) {
            // 未授予通知权限时静默失败
        }
    }

    fun cancel(context: Context, type: String, itemId: Long, occurrenceKey: Long) {
        NotificationManagerCompat.from(context)
            .cancel(notificationId(type, itemId, occurrenceKey))
    }

    private fun doneActionFor(type: String): String = when (type) {
        StrongReminderCard.TYPE_TODO -> ACTION_TODO_DONE
        else -> ACTION_REMINDER_DONE
    }

    private fun openIntent(context: Context, spec: StrongCardSpec): PendingIntent =
        PendingIntent.getActivity(
            context,
            notificationId(spec.type, spec.itemId, spec.occurrenceKey),
            Intent(context, ComposeShellActivity::class.java).apply {
                putExtra(ComposeShellActivity.EXTRA_ROUTE, spec.route)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun actionIntent(
        context: Context,
        action: String,
        spec: StrongCardSpec,
        offset: Int
    ): PendingIntent = PendingIntent.getBroadcast(
        context,
        notificationId(spec.type, spec.itemId, spec.occurrenceKey) + offset,
        Intent(context, StrongReminderActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_ITEM_ID, spec.itemId)
            putExtra(EXTRA_OCCURRENCE_KEY, spec.occurrenceKey)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}
