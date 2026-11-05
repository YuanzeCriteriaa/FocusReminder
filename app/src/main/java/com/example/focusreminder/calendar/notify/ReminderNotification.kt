package com.example.focusreminder.calendar.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.core.database.ReminderItemEntity
import com.example.focusreminder.core.database.ReminderOccurrenceEntity
import com.example.focusreminder.core.notification.NotificationIds
import com.example.focusreminder.core.notification.StickyRepostReceiver
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object ReminderNotification {

    const val CHANNEL_ID = "reminder_alert"

    const val KIND_ADVANCE = "ADVANCE"
    const val KIND_ON_TIME = "ON_TIME"
    const val KIND_REPEAT = "REPEAT"
    const val KIND_FINAL = "FINAL"

    fun post(
        context: Context,
        item: ReminderItemEntity,
        occurrence: ReminderOccurrenceEntity,
        kind: String
    ) {
        ensureChannel(context)
        val notificationId = notificationId(item.id)
        val final = kind == KIND_FINAL
        val title = item.title?.trim().takeUnless { it.isNullOrBlank() } ?: "提醒"
        val note = item.notes?.trim().takeUnless { it.isNullOrBlank() }
        val timeText = TIME_FORMAT.format(
            Instant.ofEpochMilli(occurrence.scheduledAt)
                .atZone(ZoneId.systemDefault())
        )
        val lead = when (kind) {
            KIND_ADVANCE -> "还有 ${item.advanceMinutes} 分钟 · $timeText"
            KIND_REPEAT -> "还没完成 · 第 ${occurrence.repeatCount} 次提醒 · $timeText"
            KIND_FINAL -> "本次提醒未确认 · $timeText"
            else -> "到时间了 · $timeText"
        }
        val text = if (note == null) lead else "$lead\n$note"

        val openIntent = Intent(context, ComposeShellActivity::class.java).apply {
            putExtra(ComposeShellActivity.EXTRA_ROUTE, "calendar")
            putExtra(
                ComposeShellActivity.EXTRA_CALENDAR_DATE,
                Instant.ofEpochMilli(occurrence.scheduledAt)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
                    .toString()
            )
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            context,
            notificationId * 10 + 5,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openPi)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOnlyAlertOnce(false)
            // 强提醒：不可划掉，只能进入 APP 结束（onResume 统一清理）
            .setOngoing(true)
            .setAutoCancel(false)

        if (final) {
            builder.setSilent(true).setOnlyAlertOnce(true)
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            builder.setDefaults(Notification.DEFAULT_ALL)
        }

        val notification = builder.build()
        notification.deleteIntent = StickyRepostReceiver.deleteIntent(
            context,
            notificationId,
            notification
        )

        try {
            val manager = NotificationManagerCompat.from(context)
            manager.cancel(notificationId)
            manager.notify(notificationId, notification)
        } catch (_: SecurityException) {
            // 未授予通知权限时静默失败；闹钟状态仍会推进。
        }
    }

    fun cancel(context: Context, itemId: Long) {
        if (itemId <= 0L) return
        runCatching {
            NotificationManagerCompat.from(context).cancel(notificationId(itemId))
        }
    }

    fun notificationId(itemId: Long): Int {
        val offset = ((itemId % 9_000L) + 9_000L) % 9_000L
        return NotificationIds.REMINDER_START + offset.toInt()
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "定时提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "到点持续响铃和震动，直到确认、延后或跳过"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 300, 200, 300)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .build()
            )
        }
        manager.createNotificationChannel(channel)
    }

    private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
}
