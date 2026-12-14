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
import com.example.focusreminder.core.notification.NotificationRules
import com.example.focusreminder.core.notification.PageDisplayConfig
import com.example.focusreminder.core.notification.StickyRepostReceiver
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
                    ACTION_TASK_DUE -> handleTaskDue(context, app, intent)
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
                showEventNotification(context, reminderId, CalendarRepository.ITEM_EVENT, itemId, event)
            }

            CalendarRepository.ITEM_TASK -> {
                val task = repository.loadTask(itemId)
                if (task == null || task.completedAt != null) {
                    repository.deleteReminder(reminderId)
                    return
                }
                showTaskNotification(context, reminderId, CalendarRepository.ITEM_TASK, itemId, task)
            }
        }
        repository.deleteReminder(reminderId)
        // v2.9.11：截止提前提醒触发后刷汇总常驻——条目此刻可能已到点过期，
        // 按口径退出常驻（没设提前提醒的走 ACTION_TASK_DUE 分支，已覆盖）。
        if (itemType == CalendarRepository.ITEM_TASK) {
            app.container.assignmentRepository.refreshSummary()
        }
    }

    /**
     * 勾了「进常驻汇总」的截止到点（v2.9.11）：先刷常驻（过期项按口径退出），
     * 已设提前提醒行的只撤常驻不重复弹，没设的补弹一次强提醒。
     */
    private suspend fun handleTaskDue(
        context: Context,
        app: FocusBookApplication,
        intent: Intent
    ) {
        val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
        if (taskId <= 0L) return
        val repository = app.container.calendarRepository
        val task = repository.loadTask(taskId) ?: return
        app.container.assignmentRepository.refreshSummary()
        if (task.completedAt != null) return
        if (repository.hasEnabledReminder(CalendarRepository.ITEM_TASK, taskId)) return
        TaskDueNotification.post(context, task)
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

    companion object {
        const val ACTION_FIRE = "com.example.focusreminder.calendar.ACTION_FIRE"
        const val ACTION_COMPLETE = "com.example.focusreminder.calendar.ACTION_COMPLETE"
        const val ACTION_SNOOZE = "com.example.focusreminder.calendar.ACTION_SNOOZE"
        const val ACTION_TASK_DUE = "com.example.focusreminder.calendar.ACTION_TASK_DUE"

        const val EXTRA_REMINDER_ID = "reminder_id"
        const val EXTRA_ITEM_TYPE = "item_type"
        const val EXTRA_ITEM_ID = "item_id"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_NOTIFICATION_ID = "notification_id"

        private const val CHANNEL_ID = "calendar_reminder"
        private const val SNOOZE_MINUTES = 10

        private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
        private val DATE_FORMAT = DateTimeFormatter.ofPattern("M月d日", Locale.getDefault())

        /**
         * 划掉后的重发恢复：提醒行发出后即删（deleteReminder），无法凭 DB 的
         * 提醒行重建，只能凭 deleteIntent 携带的 itemType/itemId 回查实体。
         * 实体已删/截止已完成则不恢复。
         */
        suspend fun repost(
            context: Context,
            reminderId: Long,
            itemType: String?,
            itemId: Long
        ) {
            if (reminderId <= 0L || itemId <= 0L) return
            val app = context.applicationContext as? FocusBookApplication ?: return
            val repository = app.container.calendarRepository
            when (itemType) {
                CalendarRepository.ITEM_EVENT -> {
                    val event = repository.loadEvent(itemId) ?: return
                    showEventNotification(context, reminderId, itemType, itemId, event)
                }

                CalendarRepository.ITEM_TASK -> {
                    val task = repository.loadTask(itemId) ?: return
                    if (task.completedAt != null) {
                        NotificationManagerCompat.from(context)
                            .cancel(CalendarRepository.notificationId(reminderId))
                        return
                    }
                    showTaskNotification(context, reminderId, itemType, itemId, task)
                }
            }
        }

        private fun showEventNotification(
            context: Context,
            reminderId: Long,
            itemType: String,
            itemId: Long,
            event: CalendarEventEntity
        ) {
            // 日历页「隐藏·静默」：强卡/普通通知一并停弹；提醒行删除等状态行为照常（handleFire）。
            if (PageDisplayConfig.isDisturbancePaused(context, PageDisplayConfig.Page.CALENDAR)) return
            // v2.9.14 强提醒：开关开的日程在原提醒时刻弹大卡（原通知跳过、豁免免扰照弹）；
            // startAt 换「正在上课」/ endAt 撤卡由 StrongReminderScheduler 链托管。
            if (event.strongReminderEnabled &&
                com.example.focusreminder.core.strongreminder.StrongReminderConfig.load(context).masterEnabled
            ) {
                postStrongEventCard(context, event)
                return
            }
            // v2.11.0 通知规则：日程提醒（含课程）总开关关=普通通知停弹；强卡已在上分支放行。
            if (!NotificationRules.load(context).calendarReminder) return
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
                itemType = itemType,
                itemId = itemId,
                title = event.title,
                text = detail
            )
        }

        /** v2.9.14：日程强提醒大卡（原提醒时刻首弹；链托管 startAt 换文案与 endAt 撤卡）。 */
        private fun postStrongEventCard(
            context: Context,
            event: CalendarEventEntity
        ) {
            val zone = ZoneId.systemDefault()
            val now = System.currentTimeMillis()
            val config = com.example.focusreminder.core.strongreminder.StrongReminderConfig.load(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE)
                as? android.app.NotificationManager
            val dndActive = nm?.currentInterruptionFilter !=
                android.app.NotificationManager.INTERRUPTION_FILTER_ALL
            val timeText = if (event.allDay) "全天" else {
                val start = Instant.ofEpochMilli(event.startAt).atZone(zone)
                val end = Instant.ofEpochMilli(event.endAt).atZone(zone)
                "${start.format(TIME_FORMAT)}–${end.format(TIME_FORMAT)}"
            }
            val type = com.example.focusreminder.core.strongreminder.StrongReminderCard.TYPE_SCHEDULE
            // 按名规则：提醒文案/播报内容覆盖全局模板
            val rule = event.title.trim().takeIf { it.isNotBlank() }?.let {
                com.example.focusreminder.core.strongreminder.StrongNameRules.get(context, type, it)
            }
            val headline = com.example.focusreminder.core.strongreminder.StrongReminderCard
                .headlineFor(type, event.title, event.location, event.startAt, event.endAt, event.allDay, zone)
            val statusLine = com.example.focusreminder.core.strongreminder.StrongReminderCard
                .statusLineFor(
                    type, rule?.template ?: config.templateFor(type), event.title, event.location,
                    event.startAt, event.endAt, event.allDay, zone, now
                )
            val spec = com.example.focusreminder.core.strongreminder.StrongCardSpec(
                type = type,
                typeCode = com.example.focusreminder.core.strongreminder.StrongReminderCard.typeCode(type),
                itemId = event.id,
                occurrenceKey = event.startAt,
                headline = headline,
                subtitle = com.example.focusreminder.core.strongreminder.StrongReminderCard
                    .subtitleFor(type, event.title, timeText),
                statusLine = statusLine,
                cornerText = if (dndActive) {
                    com.example.focusreminder.core.strongreminder.StrongReminderCard.CORNER_DND
                } else {
                    timeText
                },
                colorHex = event.strongReminderColor,
                route = "calendar",
                showFocusButton = false,
                showDoneButton = false,
                ttsText = rule?.ttsTemplate?.takeIf { it.isNotBlank() }
                    ?.let { tpl ->
                        com.example.focusreminder.core.strongreminder.StrongReminderCard.renderTemplate(
                            tpl, event.title, event.location,
                            com.example.focusreminder.core.strongreminder.StrongReminderCard
                                .minutesUntil(event.startAt, now)
                        )
                    } ?: "$timeText，${event.title}，$statusLine",
                silent = false
            )
            com.example.focusreminder.core.strongreminder.StrongReminderNotification
                .post(context, spec, ongoing = true)
            com.example.focusreminder.core.strongreminder.StrongTtsService
                .speakFromAlarm(context, spec.ttsText)
        }

        private fun showTaskNotification(
            context: Context,
            reminderId: Long,
            itemType: String,
            itemId: Long,
            task: CalendarTaskEntity
        ) {
            // 日历页「隐藏·静默」：截止提前提醒停弹；到点分支由 TaskDueNotification 闸兜底。
            if (PageDisplayConfig.isDisturbancePaused(context, PageDisplayConfig.Page.CALENDAR)) return
            // v2.11.0 通知规则：截止总开关关=提前提醒行停弹（到点补弹闸在 TaskDueNotification）。
            if (!NotificationRules.load(context).taskDue) return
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
                itemType = itemType,
                itemId = itemId,
                title = task.title,
                text = "$timeText · $priorityText"
            )
        }

        private fun notify(
            context: Context,
            reminderId: Long,
            itemType: String,
            itemId: Long,
            title: String,
            text: String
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
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                // 强提醒：不可划掉，只能进入 APP 结束
                .setOngoing(true)
                .setAutoCancel(false)

            val notification = builder.build()
            notification.deleteIntent = StickyRepostReceiver.deleteIntent(
                context,
                StickyRepostReceiver.ACTION_REPOST_CALENDAR,
                notificationId
            ) {
                putExtra(StickyRepostReceiver.EXTRA_CALENDAR_REMINDER_ID, reminderId)
                putExtra(StickyRepostReceiver.EXTRA_ITEM_TYPE, itemType)
                putExtra(StickyRepostReceiver.EXTRA_ITEM_ID, itemId)
            }

            try {
                NotificationManagerCompat.from(context).notify(notificationId, notification)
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
                    description = "日程开始和截止时间提醒"
                }
            )
        }
    }
}
