package com.example.focusreminder.calendar.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.room.withTransaction
import com.example.focusreminder.calendar.notify.CalendarReminderReceiver
import com.example.focusreminder.core.database.CalendarCategoryDao
import com.example.focusreminder.core.database.CalendarCategoryEntity
import com.example.focusreminder.core.database.CalendarEventDao
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.CalendarReminderDao
import com.example.focusreminder.core.database.CalendarReminderEntity
import com.example.focusreminder.core.database.CalendarTaskDao
import com.example.focusreminder.core.database.CalendarTaskEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.flow.Flow

data class CalendarEventInput(
    val id: Long = 0L,
    val title: String,
    val allDay: Boolean,
    val startAt: Long,
    val endAt: Long,
    val location: String,
    val notes: String,
    val categoryId: Long?,
    val reminderOffsetMinutes: Int?,
    /** 强提醒（v2.9.14）：null = 保持现有值不动（新建时视为 false）。 */
    val strongReminderEnabled: Boolean? = null,
    /** 强提醒卡底色：null = 保持现有，空串 = 清除回默认深底。 */
    val strongReminderColor: String? = null
)

data class CalendarTaskInput(
    val id: Long = 0L,
    val title: String,
    val allDay: Boolean,
    val dueAt: Long,
    val priority: String,
    val notes: String,
    val categoryId: Long?,
    val reminderOffsetMinutes: Int?,
    val completed: Boolean = false,
    /** 进常驻汇总（与作业共用 200_001）；全天截止强制 false。 */
    val summaryEnabled: Boolean = false
)

class CalendarRepository(
    private val context: Context,
    private val database: com.example.focusreminder.core.database.FocusBookDatabase,
    private val eventDao: CalendarEventDao,
    private val taskDao: CalendarTaskDao,
    private val reminderDao: CalendarReminderDao,
    private val categoryDao: CalendarCategoryDao,
    /** 截止写路径（保存/完成/删除）后的汇总常驻刷新回调（v2.9.11 接 assignmentRepository.refreshSummary）。 */
    private val onTasksChanged: suspend () -> Unit = {},
    /** 日程写路径（保存/删除）后的回调（v2.9.14 接强提醒链 reconcile）。 */
    private val onEventsChanged: suspend () -> Unit = {}
) {

    val categories: Flow<List<CalendarCategoryEntity>> = categoryDao.observeAll()

    fun eventsBetween(startAt: Long, endAt: Long): Flow<List<CalendarEventEntity>> =
        eventDao.observeBetween(startAt, endAt)

    fun tasksBetween(startAt: Long, endAt: Long): Flow<List<CalendarTaskEntity>> =
        taskDao.observeBetween(startAt, endAt)

    suspend fun ensureSeeded() {
        if (categoryDao.count() > 0) return
        val now = System.currentTimeMillis()
        listOf(
            "工作" to "#1E88E5",
            "学习" to "#7B1FA2",
            "生活" to "#43A047",
            "重要" to "#E53935"
        ).forEachIndexed { index, (name, color) ->
            categoryDao.insert(
                CalendarCategoryEntity(
                    name = name,
                    color = color,
                    builtIn = true,
                    sortOrder = index,
                    createdAt = now,
                    updatedAt = now,
                    syncId = UUID.randomUUID().toString()
                )
            )
        }
    }

    suspend fun saveEvent(input: CalendarEventInput): Long =
        database.withTransaction { saveEventLocked(input) }

    private suspend fun saveEventLocked(input: CalendarEventInput): Long {
        val now = System.currentTimeMillis()
        val existing = input.id.takeIf { it > 0L }?.let { eventDao.findById(it) }
        val entity = CalendarEventEntity(
            id = existing?.id ?: 0L,
            title = input.title.trim(),
            allDay = input.allDay,
            startAt = input.startAt,
            endAt = input.endAt,
            startDate = if (input.allDay) isoDate(input.startAt) else null,
            endDate = if (input.allDay) isoDate(input.endAt) else null,
            timeZoneId = ZoneId.systemDefault().id,
            location = input.location.trim().ifBlank { null },
            notes = input.notes.trim().ifBlank { null },
            categoryId = input.categoryId,
            color = existing?.color,
            recurrenceFrequency = existing?.recurrenceFrequency,
            recurrenceInterval = existing?.recurrenceInterval ?: 1,
            recurrenceWeekdays = existing?.recurrenceWeekdays,
            recurrenceDayOfMonth = existing?.recurrenceDayOfMonth,
            recurrenceMonth = existing?.recurrenceMonth,
            recurrenceUntil = existing?.recurrenceUntil,
            recurrenceCount = existing?.recurrenceCount,
            enabled = true,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            syncId = existing?.syncId ?: UUID.randomUUID().toString(),
            strongReminderEnabled = input.strongReminderEnabled
                ?: existing?.strongReminderEnabled ?: false,
            // null = 保持现有值；空串 = 清除回默认深底；其余 = 新底色
            strongReminderColor = when {
                input.strongReminderColor == null -> existing?.strongReminderColor
                input.strongReminderColor.isBlank() -> null
                else -> input.strongReminderColor
            }
        )
        val id = if (existing == null) {
            eventDao.insert(entity)
        } else {
            eventDao.update(entity)
            entity.id
        }
        syncReminder(ITEM_EVENT, id, input.reminderOffsetMinutes, input.startAt)
        onEventsChanged()
        return id
    }

    suspend fun saveTask(input: CalendarTaskInput): Long {
        val id = database.withTransaction { saveTaskLocked(input) }
        onTasksChanged()
        return id
    }

    private suspend fun saveTaskLocked(input: CalendarTaskInput): Long {
        val now = System.currentTimeMillis()
        val existing = input.id.takeIf { it > 0L }?.let { taskDao.findById(it) }
        val entity = CalendarTaskEntity(
            id = existing?.id ?: 0L,
            title = input.title.trim(),
            allDay = input.allDay,
            dueAt = input.dueAt,
            dueDate = if (input.allDay) isoDate(input.dueAt) else null,
            priority = input.priority,
            completedAt = if (input.completed) existing?.completedAt ?: now else null,
            categoryId = input.categoryId,
            notes = input.notes.trim().ifBlank { null },
            recurrenceFrequency = existing?.recurrenceFrequency,
            recurrenceInterval = existing?.recurrenceInterval ?: 1,
            recurrenceWeekdays = existing?.recurrenceWeekdays,
            recurrenceDayOfMonth = existing?.recurrenceDayOfMonth,
            recurrenceMonth = existing?.recurrenceMonth,
            recurrenceUntil = existing?.recurrenceUntil,
            recurrenceCount = existing?.recurrenceCount,
            enabled = true,
            summaryEnabled = if (input.allDay) false else input.summaryEnabled,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            syncId = existing?.syncId ?: UUID.randomUUID().toString()
        )
        val id = if (existing == null) {
            taskDao.insert(entity)
        } else {
            taskDao.update(entity)
            entity.id
        }
        if (entity.completedAt == null) {
            syncReminder(ITEM_TASK, id, input.reminderOffsetMinutes, input.dueAt)
        } else {
            cancelRemindersFor(ITEM_TASK, id)
        }
        rescheduleTaskDueAlarm(id)
        return id
    }

    suspend fun deleteEvent(id: Long) {
        database.withTransaction {
            cancelRemindersFor(ITEM_EVENT, id)
            eventDao.deleteById(id)
        }
        onEventsChanged()
    }

    /** v2.9.14 按名管理：定点改单条日程的强提醒开关/底色（不改其他字段）。 */
    suspend fun setEventStrongReminder(id: Long, enabled: Boolean, colorHex: String?) {
        val existing = eventDao.findById(id) ?: return
        eventDao.update(
            existing.copy(strongReminderEnabled = enabled, strongReminderColor = colorHex)
        )
        onEventsChanged()
    }

    suspend fun deleteTask(id: Long) {
        database.withTransaction {
            cancelRemindersFor(ITEM_TASK, id)
            taskDao.deleteById(id)
        }
        cancelTaskDueAlarm(id)
        onTasksChanged()
    }

    suspend fun setTaskCompleted(id: Long, completed: Boolean) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            taskDao.setCompleted(id, if (completed) now else null, now)
            if (completed) {
                cancelRemindersFor(ITEM_TASK, id)
            }
        }
        if (completed) {
            cancelTaskDueAlarm(id)
        } else {
            rescheduleTaskDueAlarm(id)
        }
        onTasksChanged()
    }

    suspend fun loadEvent(id: Long): CalendarEventEntity? = eventDao.findById(id)

    suspend fun loadTask(id: Long): CalendarTaskEntity? = taskDao.findById(id)

    suspend fun allEvents(): List<CalendarEventEntity> = eventDao.loadAll()

    suspend fun allTasks(): List<CalendarTaskEntity> = taskDao.loadAll()

    suspend fun loadReminder(id: Long): CalendarReminderEntity? = reminderDao.findById(id)

    suspend fun reminderOffset(itemType: String, itemId: Long): Int? =
        reminderDao.findForItem(itemType, itemId).firstOrNull()?.offsetMinutes

    suspend fun deleteReminder(id: Long) {
        reminderDao.findById(id)?.let { CalendarReminderScheduler.cancel(context, it) }
        reminderDao.deleteById(id)
    }

    suspend fun rescheduleAll(context: Context) {
        reminderDao.future(System.currentTimeMillis()).forEach {
            CalendarReminderScheduler.schedule(context, it)
        }
        // 勾了「进常驻汇总」的未完成截止：到点闹钟一并在启动/开机/恢复后重排
        taskDao.loadAll()
            .filter { it.summaryEnabled && it.completedAt == null }
            .forEach { rescheduleTaskDueAlarm(it.id) }
    }

    /** 该条目当前是否还有启用的提醒行（截止到点补弹前检查，已设提前提醒则不重复弹）。 */
    suspend fun hasEnabledReminder(itemType: String, itemId: Long): Boolean =
        reminderDao.findForItem(itemType, itemId).any { it.enabled }

    /**
     * 勾了「进常驻汇总」的未完成截止：到点排精确闹钟（撤常驻；没设提前提醒才补弹）。
     * 不勾开关/全天（无时刻）/已完成/已过期的不排。
     * 「已设提前提醒的到点不重复弹」在**排程时**判定：有提醒行就不排到点闹钟
     * （提前提醒触发后行即删，触发时查会漏判）；编辑改提醒经 saveTaskLocked
     * 重走这里，天然跟随。
     */
    suspend fun rescheduleTaskDueAlarm(taskId: Long) {
        cancelTaskDueAlarm(taskId)
        val task = taskDao.findById(taskId) ?: return
        if (task.completedAt != null || !task.summaryEnabled || task.allDay) return
        val dueAt = task.dueAt ?: return
        if (dueAt <= System.currentTimeMillis()) return
        if (hasEnabledReminder(ITEM_TASK, taskId)) return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = taskDuePendingIntent(context, taskId)
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms()
            ) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, dueAt, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, dueAt, pendingIntent)
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, dueAt, pendingIntent)
        }
    }

    fun cancelTaskDueAlarm(taskId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(taskDuePendingIntent(context, taskId))
    }

    /**
     * 通知上的“稍后提醒”会新建一条一次性提醒，避免与原始重复。
     */
    suspend fun snooze(itemType: String, itemId: Long, minutes: Int): Long =
        database.withTransaction { snoozeLocked(itemType, itemId, minutes) }

    private suspend fun snoozeLocked(itemType: String, itemId: Long, minutes: Int): Long {
        reminderDao.deleteForItem(itemType, itemId)
        val now = System.currentTimeMillis()
        val reminder = CalendarReminderEntity(
            itemType = itemType,
            itemId = itemId,
            offsetMinutes = 0,
            absoluteAt = now + minutes * 60_000L,
            enabled = true,
            createdAt = now
        )
        val id = reminderDao.insert(reminder)
        val saved = reminder.copy(id = id)
        CalendarReminderScheduler.schedule(context, saved)
        return saved.absoluteAt ?: now
    }

    private suspend fun syncReminder(
        itemType: String,
        itemId: Long,
        offsetMinutes: Int?,
        anchorAt: Long
    ) {
        cancelRemindersFor(itemType, itemId)
        if (offsetMinutes == null) return
        val triggerAt = anchorAt - offsetMinutes * 60_000L
        if (triggerAt <= System.currentTimeMillis()) return
        val reminder = CalendarReminderEntity(
            itemType = itemType,
            itemId = itemId,
            offsetMinutes = offsetMinutes,
            absoluteAt = triggerAt,
            enabled = true,
            createdAt = System.currentTimeMillis()
        )
        val id = reminderDao.insert(reminder)
        CalendarReminderScheduler.schedule(context, reminder.copy(id = id))
    }

    private suspend fun cancelRemindersFor(itemType: String, itemId: Long) {
        reminderDao.findForItem(itemType, itemId).forEach {
            CalendarReminderScheduler.cancel(context, it)
        }
        reminderDao.deleteForItem(itemType, itemId)
    }

    private fun isoDate(epochMillis: Long): String =
        Instant.ofEpochMilli(epochMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun todayStartMillis(): Long =
        LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    companion object {
        const val ITEM_EVENT = "EVENT"
        const val ITEM_TASK = "TASK"

        /** 截止到点闹钟 requestCode 基址：避开提醒行用的 reminder.id 小整数空间。 */
        private const val TASK_DUE_REQUEST_BASE = 2_000_000

        fun notificationId(reminderId: Long): Int {
            val offset = ((reminderId % 9000L) + 9000L) % 9000L
            return com.example.focusreminder.core.notification.NotificationIds.CALENDAR_START +
                offset.toInt()
        }

        fun taskDuePendingIntent(context: Context, taskId: Long): PendingIntent {
            val intent = Intent(context, CalendarReminderReceiver::class.java).apply {
                action = CalendarReminderReceiver.ACTION_TASK_DUE
                putExtra(CalendarReminderReceiver.EXTRA_TASK_ID, taskId)
            }
            return PendingIntent.getBroadcast(
                context,
                (TASK_DUE_REQUEST_BASE + taskId).toInt(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        fun reminderLabel(offsetMinutes: Int?): String = when (offsetMinutes) {
            null -> "不提醒"
            0 -> "准时提醒"
            5 -> "提前 5 分钟"
            10 -> "提前 10 分钟"
            30 -> "提前 30 分钟"
            60 -> "提前 1 小时"
            else -> "提前 $offsetMinutes 分钟"
        }
    }
}
