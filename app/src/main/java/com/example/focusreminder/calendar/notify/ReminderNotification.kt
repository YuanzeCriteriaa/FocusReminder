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
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.calendar.data.ReminderRules
import com.example.focusreminder.core.database.ReminderItemEntity
import com.example.focusreminder.core.database.ReminderOccurrenceEntity
import com.example.focusreminder.core.notification.NotificationIds
import com.example.focusreminder.core.notification.NotificationRules
import com.example.focusreminder.core.notification.PageDisplayConfig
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
        // 提醒随日历页：日历页「隐藏·静默」时到点不弹（普通/强卡一并拦），数据不动。
        if (PageDisplayConfig.isDisturbancePaused(context, PageDisplayConfig.Page.CALENDAR)) return
        // v2.9.14 强提醒：开关开的提醒条目改弹 Wakeup 式大卡（生命周期照搬本条目设置，
        // 划掉重发 deleteIntent 照旧；进 APP 清理/贪睡链路不动）。
        if (item.strongReminderEnabled &&
            com.example.focusreminder.core.strongreminder.StrongReminderConfig.load(context).masterEnabled
        ) {
            postStrong(context, item, occurrence, kind)
            return
        }
        // v2.11.0 通知规则：提醒总开关关=普通通知停弹（Wakeup 大卡已在上分支放行）。
        if (!NotificationRules.load(context).reminderAlert) return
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
            KIND_REPEAT -> "第 ${occurrence.repeatCount} 次提醒 · $timeText"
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

        // 通知本体直接确认/延后/跳过（v2.6.0 起被移除，P0 恢复）
        addAction(
            context = context,
            builder = builder,
            action = ReminderReceiver.ACTION_COMPLETE,
            label = "完成",
            item = item,
            occurrence = occurrence,
            notificationId = notificationId,
            offset = 1
        )
        if (!final) {
            addAction(
                context = context,
                builder = builder,
                action = ReminderReceiver.ACTION_SNOOZE,
                label = "延后 ${item.snoozeMinutes} 分钟",
                item = item,
                occurrence = occurrence,
                notificationId = notificationId,
                offset = 2
            )
        }
        addAction(
            context = context,
            builder = builder,
            action = ReminderReceiver.ACTION_SKIP,
            label = "跳过本次",
            item = item,
            occurrence = occurrence,
            notificationId = notificationId,
            offset = 3
        )

        val notification = builder.build()
        notification.deleteIntent = StickyRepostReceiver.deleteIntent(
            context,
            StickyRepostReceiver.ACTION_REPOST_REMINDER,
            notificationId
        ) {
            putExtra(StickyRepostReceiver.EXTRA_REMINDER_ID, item.id)
            putExtra(StickyRepostReceiver.EXTRA_SCHEDULED_AT, occurrence.scheduledAt)
        }

        try {
            val manager = NotificationManagerCompat.from(context)
            manager.cancel(notificationId)
            manager.notify(notificationId, notification)
        } catch (_: SecurityException) {
            // 未授予通知权限时静默失败；闹钟状态仍会推进。
        }
    }

    /**
     * v2.9.14：提醒强提醒大卡。标题大字+第二行时刻+强调行（kind 文案）；
     * ongoing+划掉重发照搬原通知（dismissMode 语义不动）；按钮只留「✓ 完成」；
     * TTS 仅 ADVANCE/ON_TIME 播（REPEAT/FINAL 静默更新）。
     */
    private fun postStrong(
        context: Context,
        item: ReminderItemEntity,
        occurrence: ReminderOccurrenceEntity,
        kind: String
    ) {
        val zone = ZoneId.systemDefault()
        val timeText = TIME_FORMAT.format(
            Instant.ofEpochMilli(occurrence.scheduledAt).atZone(zone)
        )
        val title = item.title?.trim().takeUnless { it.isNullOrBlank() } ?: "提醒"
        // 按名规则：播报内容可覆盖（模板渲染 {标题}）；状态行仍按 kind 语义
        val rule = item.title?.trim()?.takeIf { it.isNotBlank() }?.let {
            com.example.focusreminder.core.strongreminder.StrongNameRules.get(
                context, com.example.focusreminder.core.strongreminder.StrongReminderCard.TYPE_REMINDER, it
            )
        }
        val statusLine = when (kind) {
            KIND_ADVANCE -> "还有 ${item.advanceMinutes} 分钟 · $timeText"
            KIND_REPEAT -> "第 ${occurrence.repeatCount} 次提醒"
            KIND_FINAL -> "本次提醒未确认"
            else -> "到时间了"
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as? android.app.NotificationManager
        val dndActive = nm?.currentInterruptionFilter !=
            android.app.NotificationManager.INTERRUPTION_FILTER_ALL
        val type = com.example.focusreminder.core.strongreminder.StrongReminderCard.TYPE_REMINDER
        val spec = com.example.focusreminder.core.strongreminder.StrongCardSpec(
            type = type,
            typeCode = com.example.focusreminder.core.strongreminder.StrongReminderCard.typeCode(type),
            itemId = item.id,
            occurrenceKey = occurrence.scheduledAt,
            headline = title,
            subtitle = timeText,
            statusLine = statusLine,
            cornerText = if (dndActive) {
                com.example.focusreminder.core.strongreminder.StrongReminderCard.CORNER_DND
            } else {
                timeText
            },
            colorHex = item.strongReminderColor,
            route = "calendar",
            showFocusButton = false,
            showDoneButton = true,
            ttsText = if (kind == KIND_ADVANCE || kind == KIND_ON_TIME) {
                rule?.ttsTemplate?.takeIf { it.isNotBlank() }
                    ?.replace("{标题}", title) ?: "$title，$statusLine"
            } else {
                ""
            },
            silent = kind == KIND_FINAL
        )
        val cardId = com.example.focusreminder.core.strongreminder.StrongReminderNotification
            .notificationId(type, item.id, occurrence.scheduledAt)
        com.example.focusreminder.core.strongreminder.StrongReminderNotification.post(
            context = context,
            spec = spec,
            ongoing = true,
            deleteIntent = StickyRepostReceiver.deleteIntent(
                context,
                StickyRepostReceiver.ACTION_REPOST_REMINDER,
                cardId
            ) {
                putExtra(StickyRepostReceiver.EXTRA_REMINDER_ID, item.id)
                putExtra(StickyRepostReceiver.EXTRA_SCHEDULED_AT, occurrence.scheduledAt)
            }
        )
        com.example.focusreminder.core.strongreminder.StrongTtsService
            .speakFromAlarm(context, spec.ttsText)
    }

    fun cancel(context: Context, itemId: Long) {
        if (itemId <= 0L) return
        runCatching {
            NotificationManagerCompat.from(context).cancel(notificationId(itemId))
        }
    }

    /**
     * 划掉后的重发恢复：按 DB 现状重建通知。
     * occurrence 已完成/跳过或提醒已停用则不恢复；FINAL（未确认）也恢复，
     * 仍需用户处理或进 APP 结束。
     */
    suspend fun repost(context: Context, reminderId: Long, scheduledAt: Long) {
        if (reminderId <= 0L) return
        val app = context.applicationContext as? FocusBookApplication ?: return
        val repository = app.container.reminderRepository
        val item = repository.find(reminderId) ?: return
        if (!item.enabled || item.timeMode == ReminderRules.TIME_DISPLAY_ONLY) return
        val occurrence = repository.findOccurrence(reminderId, scheduledAt)
            ?: repository.findPending(reminderId)
            ?: return
        when (occurrence.status) {
            ReminderOccurrenceEntity.STATUS_PENDING -> {
                val kind = when {
                    occurrence.phase == ReminderOccurrenceEntity.PHASE_ADVANCE -> KIND_ADVANCE
                    occurrence.repeatCount > 0 -> KIND_REPEAT
                    else -> KIND_ON_TIME
                }
                post(context, item, occurrence, kind)
            }

            ReminderOccurrenceEntity.STATUS_MISSED ->
                post(context, item, occurrence, KIND_FINAL)

            else -> return
        }
    }

    fun notificationId(itemId: Long): Int {
        val offset = ((itemId % 9_000L) + 9_000L) % 9_000L
        return NotificationIds.REMINDER_START + offset.toInt()
    }

    private fun addAction(
        context: Context,
        builder: NotificationCompat.Builder,
        action: String,
        label: String,
        item: ReminderItemEntity,
        occurrence: ReminderOccurrenceEntity,
        notificationId: Int,
        offset: Int
    ) {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            this.action = action
            putExtra(ReminderReceiver.EXTRA_REMINDER_ID, item.id)
            putExtra(ReminderReceiver.EXTRA_SCHEDULED_AT, occurrence.scheduledAt)
            putExtra(ReminderReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + offset,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        builder.addAction(0, label, pi)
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
