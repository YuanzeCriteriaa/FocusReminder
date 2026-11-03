package com.example.focusreminder.calendar.data

import com.example.focusreminder.core.database.ReminderItemEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * 纯 JVM 的提醒日期/时间计算，便于单元测试。
 */
object ReminderScheduleCalculator {

    private const val MAX_SEARCH_DAYS = 366 * 5L

    fun timesOfDay(item: ReminderItemEntity): List<Int> = when (item.timeMode) {
        ReminderRules.TIME_TIMES -> item.timeMinutes.orEmpty()
            .split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 0 until 24 * 60 }
            .distinct()
            .sorted()
            .take(ReminderRules.MAX_TIMES)

        ReminderRules.TIME_INTERVAL -> {
            val start = item.intervalStartMinute ?: return emptyList()
            val end = item.intervalEndMinute ?: return emptyList()
            val step = item.intervalMinutes ?: return emptyList()
            if (start !in 0 until 24 * 60 || end !in 0 until 24 * 60 || end < start || step <= 0) {
                emptyList()
            } else {
                generateSequence(start) { it + step }
                    .takeWhile { it <= end }
                    .take(288)
                    .toList()
            }
        }

        else -> emptyList()
    }

    fun matchesDate(item: ReminderItemEntity, date: LocalDate): Boolean {
        val start = parseDate(item.startDate) ?: return false
        if (date.isBefore(start)) return false
        return when (item.dateMode) {
            ReminderRules.DATE_SINGLE -> date == start
            ReminderRules.DATE_RANGE -> {
                val end = parseDate(item.endDate) ?: start
                !date.isAfter(end)
            }

            ReminderRules.DATE_RECURRING -> {
                val end = parseDate(item.endDate)
                if (end != null && date.isAfter(end)) return false
                val weekdays = ReminderRules.parseWeekdays(item.recurrenceWeekdays)
                    .ifEmpty {
                        if (item.recurrenceType == ReminderRules.REC_WEEKLY ||
                            item.recurrenceType == ReminderRules.REC_EVERY_N_WEEKS
                        ) {
                            setOf(start.dayOfWeek.value)
                        } else {
                            emptySet()
                        }
                    }
                when (item.recurrenceType) {
                    ReminderRules.REC_DAILY -> true
                    ReminderRules.REC_WEEKLY -> date.dayOfWeek.value in weekdays
                    ReminderRules.REC_EVERY_N_DAYS -> {
                        val interval = item.intervalValue.coerceAtLeast(1)
                        ChronoUnit.DAYS.between(start, date) % interval == 0L
                    }

                    ReminderRules.REC_EVERY_N_WEEKS -> {
                        if (date.dayOfWeek.value !in weekdays) return false
                        val interval = item.intervalValue.coerceAtLeast(1)
                        val startMonday = start.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                        val dateMonday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                        ChronoUnit.WEEKS.between(startMonday, dateMonday) % interval == 0L
                    }

                    else -> false
                }
            }

            else -> false
        }
    }

    fun slotsOnDate(
        item: ReminderItemEntity,
        date: LocalDate,
        zone: ZoneId
    ): List<ReminderSlot> {
        if (!matchesDate(item, date)) return emptyList()
        return timesOfDay(item).map { minute ->
            ReminderSlot(
                scheduledAt = date.atStartOfDay(zone)
                    .plusMinutes(minute.toLong())
                    .toInstant()
                    .toEpochMilli(),
                date = date,
                minuteOfDay = minute
            )
        }
    }

    fun nextSlot(
        item: ReminderItemEntity,
        afterMillis: Long,
        zone: ZoneId
    ): ReminderSlot? {
        val start = parseDate(item.startDate) ?: return null
        val end = when (item.dateMode) {
            ReminderRules.DATE_SINGLE -> start
            ReminderRules.DATE_RANGE -> parseDate(item.endDate) ?: start
            else -> parseDate(item.endDate)
        }
        val afterDate = Instant.ofEpochMilli(afterMillis).atZone(zone).toLocalDate()
        var date = if (afterDate.isAfter(start)) afterDate else start
        var guard = 0L
        while (guard < MAX_SEARCH_DAYS) {
            guard += 1
            if (end != null && date.isAfter(end)) return null
            if (matchesDate(item, date)) {
                val slot = slotsOnDate(item, date, zone)
                    .firstOrNull { it.scheduledAt > afterMillis }
                if (slot != null) return slot
            }
            date = date.plusDays(1)
        }
        return null
    }

    fun nextSlotAfter(
        item: ReminderItemEntity,
        scheduledAt: Long,
        zone: ZoneId
    ): ReminderSlot? = nextSlot(item, scheduledAt, zone)

    fun nextDisplayDate(
        item: ReminderItemEntity,
        afterDate: LocalDate
    ): LocalDate? {
        val start = parseDate(item.startDate) ?: return null
        val end = when (item.dateMode) {
            ReminderRules.DATE_SINGLE -> start
            ReminderRules.DATE_RANGE -> parseDate(item.endDate) ?: start
            else -> parseDate(item.endDate)
        }
        var date = if (afterDate.isAfter(start)) afterDate else start
        var guard = 0L
        while (guard < MAX_SEARCH_DAYS) {
            guard += 1
            if (end != null && date.isAfter(end)) return null
            if (matchesDate(item, date)) return date
            date = date.plusDays(1)
        }
        return null
    }

    fun firstAlertAt(item: ReminderItemEntity, scheduledAt: Long): Long {
        if (item.timeMode == ReminderRules.TIME_INTERVAL) return scheduledAt
        return scheduledAt - item.advanceMinutes.coerceAtLeast(0) * 60_000L
    }

    fun parseDate(raw: String?): LocalDate? =
        runCatching { raw?.let(LocalDate::parse) }.getOrNull()

    fun timeSummary(item: ReminderItemEntity): String = when (item.timeMode) {
        ReminderRules.TIME_TIMES -> timesOfDay(item)
            .joinToString("、") { ReminderRules.formatTime(it) }
            .ifBlank { "未设置时间" }

        ReminderRules.TIME_INTERVAL -> {
            val start = item.intervalStartMinute
            val end = item.intervalEndMinute
            val step = item.intervalMinutes
            if (start == null || end == null || step == null) {
                "未设置间隔"
            } else {
                "${ReminderRules.formatTime(start)}–${ReminderRules.formatTime(end)} 每 " +
                    intervalLabel(step)
            }
        }

        else -> "全天"
    }

    fun recurrenceSummary(item: ReminderItemEntity): String {
        val weekdays = ReminderRules.parseWeekdays(item.recurrenceWeekdays)
        return when (item.dateMode) {
            ReminderRules.DATE_SINGLE -> "单日"
            ReminderRules.DATE_RANGE -> {
                val start = parseDate(item.startDate)
                val end = parseDate(item.endDate)
                if (start != null && end != null) {
                    "${start.monthValue}/${start.dayOfMonth}–${end.monthValue}/${end.dayOfMonth}"
                } else {
                    "日期范围"
                }
            }

            else -> when (item.recurrenceType) {
                ReminderRules.REC_DAILY -> "每天"
                ReminderRules.REC_WEEKLY -> if (weekdays.isEmpty()) "每周" else
                    ReminderRules.weekdaysLabel(weekdays)
                ReminderRules.REC_EVERY_N_DAYS -> "每 ${item.intervalValue.coerceAtLeast(1)} 天"
                ReminderRules.REC_EVERY_N_WEEKS -> {
                    val days = if (weekdays.isEmpty()) "每周" else ReminderRules.weekdaysLabel(weekdays)
                    "每 ${item.intervalValue.coerceAtLeast(1)} 周 · $days"
                }
                else -> "重复"
            }
        }
    }

    fun summary(item: ReminderItemEntity): String = buildString {
        append(recurrenceSummary(item))
        append(" · ")
        append(timeSummary(item))
        if (item.timeMode != ReminderRules.TIME_DISPLAY_ONLY && item.maxSnooze < 0) {
            append(" · 无限延后")
        }
    }

    private fun intervalLabel(minutes: Int): String {
        val safe = minutes.coerceAtLeast(1)
        return when {
            safe % 60 == 0 -> "${safe / 60} 小时"
            else -> "$safe 分钟"
        }
    }
}
