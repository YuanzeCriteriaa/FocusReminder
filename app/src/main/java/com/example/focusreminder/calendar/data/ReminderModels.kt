package com.example.focusreminder.calendar.data

import java.time.LocalDate
import java.util.Locale

data class ReminderInput(
    val id: Long = 0L,
    val title: String = "",
    val notes: String = "",
    val dateMode: String = ReminderRules.DATE_SINGLE,
    val startDate: LocalDate,
    val endDate: LocalDate? = null,
    val recurrenceType: String? = null,
    val recurrenceWeekdays: Set<Int> = emptySet(),
    val intervalValue: Int = 1,
    val timeMode: String = ReminderRules.TIME_TIMES,
    val timesOfDay: List<Int> = listOf(9 * 60),
    val intervalStartMinute: Int = 8 * 60,
    val intervalEndMinute: Int = 22 * 60,
    val intervalMinutes: Int = 120,
    val advanceMinutes: Int = 0,
    val snoozeMinutes: Int = 10,
    val maxSnooze: Int = -1,
    val dismissMode: String = ReminderRules.DISMISS_STICKY,
    val enabled: Boolean = true,
    /** 强提醒（v2.9.14）：到点弹大卡并语音播报，替代原提醒通知。 */
    val strongReminderEnabled: Boolean = false,
    /** 强提醒卡片底色（#RRGGBB），null = 默认深色磨砂底。 */
    val strongReminderColor: String? = null
)

data class ReminderSlot(
    val scheduledAt: Long,
    val date: LocalDate,
    val minuteOfDay: Int
)

data class ReminderAlarmPlan(
    val triggerAt: Long,
    val kind: String,
    val scheduledAt: Long
)

data class ReminderOverviewItem(
    val reminderId: Long,
    val title: String,
    val notes: String?,
    val enabled: Boolean,
    val status: String,
    val nextTriggerAt: Long?,
    val isToday: Boolean,
    val isPast: Boolean = false
)

object ReminderRules {
    const val DATE_SINGLE = "SINGLE"
    const val DATE_RANGE = "RANGE"
    const val DATE_RECURRING = "RECURRING"

    const val REC_DAILY = "DAILY"
    const val REC_WEEKLY = "WEEKLY"
    const val REC_EVERY_N_DAYS = "EVERY_N_DAYS"
    const val REC_EVERY_N_WEEKS = "EVERY_N_WEEKS"

    const val TIME_TIMES = "TIMES"
    const val TIME_INTERVAL = "INTERVAL"
    const val TIME_DISPLAY_ONLY = "DISPLAY_ONLY"

    const val DISMISS_STICKY = "STICKY"
    const val DISMISS_SWIPE_SNOOZE = "SWIPE_SNOOZE"

    const val ALARM_FIRST = "FIRST"
    const val ALARM_PENDING = "PENDING"

    const val MAX_TIMES = 5

    fun statusLabel(status: String?): String = when (status) {
        "PENDING" -> "待确认"
        "MISSED" -> "未确认"
        "DONE" -> "已完成"
        "SKIPPED" -> "已跳过"
        else -> "计划"
    }

    fun formatTime(minuteOfDay: Int): String {
        val safe = minuteOfDay.coerceIn(0, 24 * 60 - 1)
        return String.format(Locale.US, "%02d:%02d", safe / 60, safe % 60)
    }

    fun parseWeekdays(raw: String?): Set<Int> =
        raw.orEmpty()
            .split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }
            .toSet()

    fun weekdayLabel(day: Int): String = when (day) {
        1 -> "一"
        2 -> "二"
        3 -> "三"
        4 -> "四"
        5 -> "五"
        6 -> "六"
        else -> "日"
    }

    fun weekdaysLabel(weekdays: Set<Int>): String =
        weekdays.sorted().joinToString("、") { "周${weekdayLabel(it)}" }
}
