package com.example.focusreminder.calendar.data

import com.example.focusreminder.core.database.ReminderItemEntity
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderScheduleCalculatorTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun item(
        dateMode: String = ReminderRules.DATE_RECURRING,
        startDate: String = "2026-11-02",
        endDate: String? = null,
        recurrenceType: String = ReminderRules.REC_DAILY,
        weekdays: String = "",
        interval: Int = 1,
        timeMode: String = ReminderRules.TIME_TIMES,
        times: String = "480,780",
        intervalStart: Int = 480,
        intervalEnd: Int = 720,
        intervalMinutes: Int = 60,
        advance: Int = 0
    ): ReminderItemEntity = ReminderItemEntity(
        id = 1L,
        title = null,
        notes = null,
        dateMode = dateMode,
        startDate = startDate,
        endDate = endDate,
        recurrenceType = if (dateMode == ReminderRules.DATE_RECURRING) recurrenceType else null,
        recurrenceWeekdays = weekdays,
        intervalValue = interval,
        timeMode = timeMode,
        timeMinutes = if (timeMode == ReminderRules.TIME_TIMES) times else null,
        intervalStartMinute = if (timeMode == ReminderRules.TIME_INTERVAL) intervalStart else null,
        intervalEndMinute = if (timeMode == ReminderRules.TIME_INTERVAL) intervalEnd else null,
        intervalMinutes = if (timeMode == ReminderRules.TIME_INTERVAL) intervalMinutes else null,
        advanceMinutes = advance,
        snoozeMinutes = 10,
        maxSnooze = -1,
        dismissMode = ReminderRules.DISMISS_STICKY,
        enabled = true,
        createdAt = 0L,
        updatedAt = 0L,
        syncId = "test"
    )

    @Test
    fun dailyTimesAndAdvance() {
        val value = item(advance = 5)
        assertTrue(ReminderScheduleCalculator.matchesDate(value, LocalDate.of(2026, 11, 3)))
        val slots = ReminderScheduleCalculator.slotsOnDate(
            value,
            LocalDate.of(2026, 11, 3),
            zone
        )
        assertEquals(2, slots.size)
        assertEquals(8 * 60, slots[0].minuteOfDay)
        assertEquals(5L * 60_000L, slots[0].scheduledAt - ReminderScheduleCalculator.firstAlertAt(
            value,
            slots[0].scheduledAt
        ))
    }

    @Test
    fun weeklyUsesSelectedWeekdays() {
        val value = item(
            recurrenceType = ReminderRules.REC_WEEKLY,
            weekdays = "1,3,5"
        )
        assertTrue(ReminderScheduleCalculator.matchesDate(value, LocalDate.of(2026, 11, 2))) // Mon
        assertFalse(ReminderScheduleCalculator.matchesDate(value, LocalDate.of(2026, 11, 3))) // Tue
        assertTrue(ReminderScheduleCalculator.matchesDate(value, LocalDate.of(2026, 11, 4))) // Wed
    }

    @Test
    fun everyNDaysCountsFromStart() {
        val value = item(
            recurrenceType = ReminderRules.REC_EVERY_N_DAYS,
            interval = 3
        )
        assertTrue(ReminderScheduleCalculator.matchesDate(value, LocalDate.of(2026, 11, 2)))
        assertFalse(ReminderScheduleCalculator.matchesDate(value, LocalDate.of(2026, 11, 3)))
        assertFalse(ReminderScheduleCalculator.matchesDate(value, LocalDate.of(2026, 11, 4)))
        assertTrue(ReminderScheduleCalculator.matchesDate(value, LocalDate.of(2026, 11, 5)))
    }

    @Test
    fun everyNWeeksSupportsMultipleWeekdays() {
        val value = item(
            recurrenceType = ReminderRules.REC_EVERY_N_WEEKS,
            weekdays = "1,3",
            interval = 2
        )
        // Week of 2026-11-02 is the anchor week.
        assertTrue(ReminderScheduleCalculator.matchesDate(value, LocalDate.of(2026, 11, 2)))
        assertTrue(ReminderScheduleCalculator.matchesDate(value, LocalDate.of(2026, 11, 4)))
        // Following week (11-09/11-11) is skipped.
        assertFalse(ReminderScheduleCalculator.matchesDate(value, LocalDate.of(2026, 11, 9)))
        assertFalse(ReminderScheduleCalculator.matchesDate(value, LocalDate.of(2026, 11, 11)))
        // Two weeks later is included again.
        assertTrue(ReminderScheduleCalculator.matchesDate(value, LocalDate.of(2026, 11, 16)))
        assertTrue(ReminderScheduleCalculator.matchesDate(value, LocalDate.of(2026, 11, 18)))
    }

    @Test
    fun singleAndRangeStopAtEnd() {
        val single = item(
            dateMode = ReminderRules.DATE_SINGLE,
            startDate = "2026-11-02"
        )
        assertTrue(ReminderScheduleCalculator.matchesDate(single, LocalDate.of(2026, 11, 2)))
        assertFalse(ReminderScheduleCalculator.matchesDate(single, LocalDate.of(2026, 11, 3)))
        assertNull(
            ReminderScheduleCalculator.nextSlot(
                single,
                LocalDate.of(2026, 11, 3).atStartOfDay(zone).toInstant().toEpochMilli(),
                zone
            )
        )

        val range = item(
            dateMode = ReminderRules.DATE_RANGE,
            startDate = "2026-11-02",
            endDate = "2026-11-04"
        )
        assertTrue(ReminderScheduleCalculator.matchesDate(range, LocalDate.of(2026, 11, 4)))
        assertFalse(ReminderScheduleCalculator.matchesDate(range, LocalDate.of(2026, 11, 5)))
    }

    @Test
    fun intervalModeGeneratesWindow() {
        val value = item(
            timeMode = ReminderRules.TIME_INTERVAL,
            intervalStart = 8 * 60,
            intervalEnd = 12 * 60,
            intervalMinutes = 60
        )
        assertEquals(
            listOf(480, 540, 600, 660, 720),
            ReminderScheduleCalculator.timesOfDay(value)
        )
        val slots = ReminderScheduleCalculator.slotsOnDate(
            value,
            LocalDate.of(2026, 11, 3),
            zone
        )
        assertEquals(5, slots.size)
    }

    @Test
    fun nextSlotAfterPendingOccurrence() {
        val value = item(times = "480", recurrenceType = ReminderRules.REC_DAILY)
        val first = ReminderScheduleCalculator.nextSlot(
            value,
            LocalDate.of(2026, 11, 3).atTime(7, 0).atZone(zone).toInstant().toEpochMilli(),
            zone
        )
        assertNotNull(first)
        val next = ReminderScheduleCalculator.nextSlotAfter(value, first!!.scheduledAt, zone)
        assertNotNull(next)
        assertTrue(next!!.scheduledAt > first.scheduledAt)
    }

    @Test
    fun displayOnlyHasDateButNoNotificationSlot() {
        val value = item(
            dateMode = ReminderRules.DATE_SINGLE,
            startDate = "2026-11-03",
            timeMode = ReminderRules.TIME_DISPLAY_ONLY
        )
        assertTrue(ReminderScheduleCalculator.matchesDate(value, LocalDate.of(2026, 11, 3)))
        assertNull(
            ReminderScheduleCalculator.nextSlot(
                value,
                LocalDate.of(2026, 11, 2).atStartOfDay(zone).toInstant().toEpochMilli(),
                zone
            )
        )
        assertEquals(
            LocalDate.of(2026, 11, 3),
            ReminderScheduleCalculator.nextDisplayDate(value, LocalDate.of(2026, 11, 2))
        )
    }
}
