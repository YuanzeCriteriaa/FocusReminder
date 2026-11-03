package com.example.focusreminder.calendar.data

import com.example.focusreminder.core.database.CalendarCategoryEntity
import com.example.focusreminder.core.database.CalendarEventEntity
import com.example.focusreminder.core.database.CalendarTaskEntity
import com.example.focusreminder.core.database.ReminderItemEntity
import com.example.focusreminder.core.database.ReminderOccurrenceEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CalendarSearchFilters(
    val query: String = "",
    val type: String = CalendarSearchEngine.TYPE_ALL,
    val status: String = CalendarSearchEngine.STATUS_ALL,
    val dateStart: Long? = null,
    val dateEnd: Long? = null
)

data class CalendarSearchResult(
    val type: String,
    val id: Long,
    val title: String,
    val subtitle: String,
    val statusKey: String,
    val statusLabel: String,
    val relevantAt: Long,
    val future: Boolean,
    val event: CalendarEventEntity? = null,
    val task: CalendarTaskEntity? = null,
    val reminder: ReminderItemEntity? = null
)

object CalendarSearchEngine {

    const val TYPE_ALL = "ALL"
    const val TYPE_EVENT = "EVENT"
    const val TYPE_TASK = "TASK"
    const val TYPE_REMINDER = "REMINDER"

    const val STATUS_ALL = "ALL"
    const val STATUS_OPEN = "OPEN"
    const val STATUS_DONE = "DONE"
    const val STATUS_PENDING = "PENDING"
    const val STATUS_MISSED = "MISSED"
    const val STATUS_SKIPPED = "SKIPPED"
    const val STATUS_PLANNED = "PLANNED"
    const val STATUS_DISABLED = "DISABLED"
    const val STATUS_ENDED = "ENDED"

    fun search(
        events: List<CalendarEventEntity>,
        tasks: List<CalendarTaskEntity>,
        reminders: List<ReminderItemEntity>,
        occurrences: List<ReminderOccurrenceEntity>,
        categories: List<CalendarCategoryEntity>,
        filters: CalendarSearchFilters,
        zone: ZoneId = ZoneId.systemDefault(),
        now: Long = System.currentTimeMillis()
    ): List<CalendarSearchResult> {
        val query = filters.query.trim().lowercase(Locale.getDefault())
        val categoryNames = categories.associate { it.id to it.name }
        val occurrencesByReminder = occurrences.groupBy { it.reminderId }
        val results = mutableListOf<CalendarSearchResult>()

        if (filters.type == TYPE_ALL || filters.type == TYPE_EVENT) {
            events.forEach { event ->
                if (!eventInDateRange(event, filters)) return@forEach
                if (filters.status != STATUS_ALL) return@forEach
                val category = categoryNames[event.categoryId].orEmpty()
                val status = "日程"
                val subtitle = buildString {
                    append(if (event.allDay) "全天" else "日程")
                    if (category.isNotBlank()) append(" · ").append(category)
                    event.location?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
                    event.notes?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
                }
                val haystack = listOfNotNull(
                    event.title,
                    event.notes,
                    event.location,
                    category,
                    status,
                    dateText(event.startAt, zone)
                ).joinToString(" ").lowercase(Locale.getDefault())
                if (!query.isBlank() && query !in haystack) return@forEach
                results += CalendarSearchResult(
                    type = TYPE_EVENT,
                    id = event.id,
                    title = event.title,
                    subtitle = subtitle,
                    statusKey = STATUS_PLANNED,
                    statusLabel = status,
                    relevantAt = event.startAt,
                    future = event.endAt >= now,
                    event = event
                )
            }
        }

        if (filters.type == TYPE_ALL || filters.type == TYPE_TASK) {
            tasks.forEach { task ->
                if (!taskInDateRange(task, filters)) return@forEach
                val completed = task.completedAt != null
                val statusKey = if (completed) STATUS_DONE else STATUS_OPEN
                if (filters.status != STATUS_ALL && filters.status != statusKey) return@forEach
                val category = categoryNames[task.categoryId].orEmpty()
                val status = if (completed) "已完成" else "未完成"
                val subtitle = buildString {
                    append(if (task.allDay) "全天" else "任务")
                    task.dueAt?.let { append(" · ").append(dateText(it, zone)) }
                    if (category.isNotBlank()) append(" · ").append(category)
                    append(" · ").append(status)
                    task.notes?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
                }
                val haystack = listOfNotNull(
                    task.title,
                    task.notes,
                    category,
                    status,
                    priorityLabel(task.priority),
                    task.dueAt?.let { dateText(it, zone) }
                ).joinToString(" ").lowercase(Locale.getDefault())
                if (!query.isBlank() && query !in haystack) return@forEach
                results += CalendarSearchResult(
                    type = TYPE_TASK,
                    id = task.id,
                    title = task.title,
                    subtitle = subtitle,
                    statusKey = statusKey,
                    statusLabel = status,
                    relevantAt = task.dueAt ?: task.createdAt,
                    future = !completed && (task.dueAt ?: task.createdAt) >= now,
                    task = task
                )
            }
        }

        if (filters.type == TYPE_ALL || filters.type == TYPE_REMINDER) {
            reminders.forEach { item ->
                if (!reminderInDateRange(item, filters, zone)) return@forEach
                val pending = occurrencesByReminder[item.id].orEmpty()
                    .firstOrNull { it.status == ReminderOccurrenceEntity.STATUS_PENDING }
                val latest = occurrencesByReminder[item.id].orEmpty()
                    .maxByOrNull { it.scheduledAt }
                val next = ReminderScheduleCalculator.nextSlot(item, now, zone)
                val displayDate = if (item.timeMode == ReminderRules.TIME_DISPLAY_ONLY) {
                    ReminderScheduleCalculator.nextDisplayDate(item, LocalDate.now())
                } else {
                    null
                }
                val statusKey = when {
                    !item.enabled -> STATUS_DISABLED
                    pending != null -> STATUS_PENDING
                    next != null || displayDate != null -> STATUS_PLANNED
                    latest?.status == ReminderOccurrenceEntity.STATUS_MISSED -> STATUS_MISSED
                    latest?.status == ReminderOccurrenceEntity.STATUS_DONE -> STATUS_DONE
                    latest?.status == ReminderOccurrenceEntity.STATUS_SKIPPED -> STATUS_SKIPPED
                    else -> STATUS_ENDED
                }
                if (filters.status != STATUS_ALL && filters.status != statusKey) return@forEach
                val status = when (statusKey) {
                    STATUS_PENDING -> "待确认"
                    STATUS_MISSED -> "未确认"
                    STATUS_DONE -> "已完成"
                    STATUS_SKIPPED -> "已跳过"
                    STATUS_DISABLED -> "已停用"
                    STATUS_ENDED -> "已结束"
                    else -> "计划"
                }
                val title = item.title?.takeIf { it.isNotBlank() } ?: "提醒"
                val summary = ReminderScheduleCalculator.summary(item)
                val subtitle = buildString {
                    append(summary)
                    append(" · ").append(status)
                    item.notes?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
                }
                val haystack = listOfNotNull(
                    item.title,
                    item.notes,
                    summary,
                    ReminderScheduleCalculator.recurrenceSummary(item),
                    ReminderScheduleCalculator.timeSummary(item),
                    status,
                    next?.scheduledAt?.let { dateText(it, zone) }
                ).joinToString(" ").lowercase(Locale.getDefault())
                if (!query.isBlank() && query !in haystack) return@forEach
                val relevant = pending?.nextAlertAt
                    ?: next?.scheduledAt
                    ?: displayDate?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
                    ?: latest?.scheduledAt
                    ?: startDateMillis(item, zone)
                results += CalendarSearchResult(
                    type = TYPE_REMINDER,
                    id = item.id,
                    title = title,
                    subtitle = subtitle,
                    statusKey = statusKey,
                    statusLabel = status,
                    relevantAt = relevant,
                    future = next != null || displayDate != null,
                    reminder = item
                )
            }
        }

        return results.sortedWith(
            compareBy<CalendarSearchResult> { if (it.future) 0 else 1 }
                .thenBy { if (it.future) it.relevantAt else -it.relevantAt }
        ).take(200)
    }

    private fun eventInDateRange(event: CalendarEventEntity, filters: CalendarSearchFilters): Boolean {
        val start = filters.dateStart ?: return true
        val end = filters.dateEnd ?: Long.MAX_VALUE
        return event.startAt < end && event.endAt > start
    }

    private fun taskInDateRange(task: CalendarTaskEntity, filters: CalendarSearchFilters): Boolean {
        if (filters.dateStart == null && filters.dateEnd == null) return true
        val due = task.dueAt ?: return false
        return due >= (filters.dateStart ?: Long.MIN_VALUE) &&
            due < (filters.dateEnd ?: Long.MAX_VALUE)
    }

    private fun reminderInDateRange(
        item: ReminderItemEntity,
        filters: CalendarSearchFilters,
        zone: ZoneId
    ): Boolean {
        if (filters.dateStart == null && filters.dateEnd == null) return true
        val rangeStart = filters.dateStart?.let {
            Instant.ofEpochMilli(it).atZone(zone).toLocalDate()
        } ?: ReminderScheduleCalculator.parseDate(item.startDate) ?: return false
        val rangeEnd = filters.dateEnd?.let {
            Instant.ofEpochMilli(it).atZone(zone).toLocalDate().minusDays(1)
        } ?: LocalDate.now().plusYears(5)
        val itemStart = ReminderScheduleCalculator.parseDate(item.startDate) ?: return false
        val itemEnd = ReminderScheduleCalculator.parseDate(item.endDate)
        var date = maxOf(rangeStart, itemStart)
        val end = minOf(rangeEnd, itemEnd ?: rangeEnd)
        var guard = 0
        while (!date.isAfter(end) && guard < 366 * 5) {
            guard += 1
            if (ReminderScheduleCalculator.matchesDate(item, date)) {
                if (item.timeMode == ReminderRules.TIME_DISPLAY_ONLY) return true
                if (ReminderScheduleCalculator.timesOfDay(item).isNotEmpty()) return true
            }
            date = date.plusDays(1)
        }
        return false
    }

    private fun startDateMillis(item: ReminderItemEntity, zone: ZoneId): Long =
        ReminderScheduleCalculator.parseDate(item.startDate)
            ?.atStartOfDay(zone)
            ?.toInstant()
            ?.toEpochMilli()
            ?: 0L

    private fun dateText(millis: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(millis)
            .atZone(zone)
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.getDefault()))

    private fun priorityLabel(priority: String): String = when (priority) {
        "HIGH" -> "高优先级"
        "LOW" -> "低优先级"
        else -> "中优先级"
    }
}
