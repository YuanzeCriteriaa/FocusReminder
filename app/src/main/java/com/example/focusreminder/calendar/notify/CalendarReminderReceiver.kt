package com.example.focusreminder.calendar.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.focusreminder.ComposeShellActivity
import com.example.focusreminder.FocusBookApplication
import com.example.focusreminder.calendar.data.CalendarRepository
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.CalendarTaskEntity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CalendarReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? FocusBookApplication ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ACTION_FIRE -> handleFire(context, app, intent)
                    ACTION_COMPLETE -> handleComplete(context, app, intent)
                    ACTION_SNOOZE -> handleSnooze(context, app, intent)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handleFire(
        context: Context,
        app: FocusBookApplication,
        intent: Intent
    ) {
        val reminderId = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        if (reminderId <= 0L) return
        val repository = app.container.calendarRepository
        val reminder = repository.loadReminder(reminderId) ?: return
        val itemType = reminder.itemType
        val itemId = reminder.itemId

        when (itemType) {
            CalendarRepository.ITEM_EVENT -> {
                val event = repository.loadEvent(itemId)
                if (event == null) {
                    repository.deleteReminder(reminderId)
                    return
                }
                showEventNotification(context, reminderId, event)
            }

            CalendarRepository.ITEM_TASK -> {
                val task = repository.loadTask(itemId)
                if (task == null || task.completedAt != null) {
                    repository.deleteReminder(reminderId)
                    return
                }
                showTaskNotification(context, reminderId, task)
            }
        }
        repository.deleteReminder(reminderId)
    }

    private suspend fun handleComplete(
        context: Context,
        app: FocusBookApplication,
        intent: Intent
    ) {
        val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
        if (taskId <= 0L) return
        app.container.calendarRepository.setTaskCompleted(taskId, true)
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        if (notificationId != 0) {
            NotificationManagerCompat.from(context).cancel(notificationId)
        }
    }

    private suspend fun handleSnooze(
        context: Context,
        app: FocusBookApplication,
        intent: Intent
    ) {
        val itemType = intent.getStringExtra(EXTRA_ITEM_TYPE) ?: return
        val itemId = intent.getLongExtra(EXTRA_ITEM_ID, -1L)
        if (itemId <= 0L) return
        app.container.calendarRepository.snooze(itemType, itemId, SNOOZE_MINUTES)
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        if (notificationId != 0) {
            NotificationManagerCompat.from(context).cancel(notificationId)
        }
    }

    private fun showEventNotification(
        context: Context,
        reminderId: Long,
        event: CalendarEventEntity
    ) {
        val zone = ZoneId.systemDefault()
        val start = Instant.ofEpochMilli(event.startAt).atZone(zone)
        val end = Instant.ofEpochMilli(event.endAt).atZone(zone)
        val timeText = if (event.allDay) {
            "${start.toLocalDate().format(DATE_FORMAT)} 全天"
        } else {
            "${start.format(TIME_FORMAT)}–${end.format(TIME_FORMAT)}"
        }
        val detail = listOfNotNull(timeText, event.location?.takeIf { it.isNotBlank() })
            .joinToString(" · ")
        notify(
            context = context,
            reminderId = reminderId,
            title = event.title,
            text = detail,
            itemType = CalendarRepository.ITEM_EVENT,
            itemId = event.id,
            taskId = null
        )
    }

    private fun showTaskNotification(
        context: Context,
        reminderId: Long,
        task: CalendarTaskEntity
    ) {
        val zone = ZoneId.systemDefault()
        val due = task.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone) }
        val timeText = when {
            due == null -> "无截止时间"
            task.allDay -> "${due.toLocalDate().format(DATE_FORMAT)} 截止"
            else -> "${due.format(DATE_FORMAT)} ${due.format(TIME_FORMAT)} 截止"
        }
        val priorityText = when (task.priority) {
            "HIGH" -> "高优先级"
            "LOW" -> "低优先级"
            else -> "中优先级"
        }
        notify(
            context = context,
            reminderId = reminderId,
            title = task.title,
            text = "$timeText · $priorityText",
            itemType = CalendarRepository.ITEM_TASK,
            itemId = task.id,
            taskId = task.id
        )
    }

    private fun notify(
        context: Context,
        reminderId: Long,
        title: String,
        text: String,
        itemType: String,
        itemId: Long,
        taskId: Long?
    ) {
        ensureChannel(context)
        val notificationId = CalendarRepository.notificationId(reminderId)

        val openIntent = Intent(context, ComposeShellActivity::class.java).apply {
            putExtra(ComposeShellActivity.EXTRA_ROUTE, "calendar")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            context,
            notificationId * 10 + 3,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (taskId != null) {
            val completeIntent = Intent(context, CalendarReminderReceiver::class.java).apply {
                action = ACTION_COMPLETE
                putExtra(EXTRA_TASK_ID, taskId)
                putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            }
            val completePi = PendingIntent.getBroadcast(
                context,
                notificationId * 10 + 1,
                completeIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "完成", completePi)
        }

        val snoozeIntent = Intent(context, CalendarReminderReceiver::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(EXTRA_ITEM_TYPE, itemType)
            putExtra(EXTRA_ITEM_ID, itemId)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
        val snoozePi = PendingIntent.getBroadcast(
            context,
            notificationId * 10 + 2,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        builder.addAction(0, "稍后 $SNOOZE_MINUTES 分钟", snoozePi)

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
            // 用户未授予通知权限时静默失败，不影响闹钟与数据
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "日历提醒",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "日程开始和任务截止提醒"
            }
        )
    }

    companion object {
        const val ACTION_FIRE = "com.example.focusreminder.calendar.ACTION_FIRE"
        const val ACTION_COMPLETE = "com.example.focusreminder.calendar.ACTION_COMPLETE"
        const val ACTION_SNOOZE = "com.example.focusreminder.calendar.ACTION_SNOOZE"

        const val EXTRA_REMINDER_ID = "reminder_id"
        const val EXTRA_ITEM_TYPE = "item_type"
        const val EXTRA_ITEM_ID = "item_id"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_NOTIFICATION_ID = "notification_id"

        private const val CHANNEL_ID = "calendar_reminder"
        private const val SNOOZE_MINUTES = 10

        private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
        private val DATE_FORMAT = DateTimeFormatter.ofPattern("M 月 d 日", Locale.getDefault())
    }
}
