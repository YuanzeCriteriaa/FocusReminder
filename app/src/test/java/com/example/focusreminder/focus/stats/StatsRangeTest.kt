package com.example.focusreminder.focus.stats

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsRangeTest {

    private val today = LocalDate.of(2026, 10, 31)

    @Test
    fun weekRangeAndPreviousWindow() {
        assertEquals(LocalDate.of(2026, 10, 25), StatsRange.WEEK.startDate(today))
        assertEquals(LocalDate.of(2026, 10, 18), StatsRange.WEEK.previousStartDate(today))
        assertEquals(LocalDate.of(2026, 10, 24), StatsRange.WEEK.previousEndDate(today))
    }

    @Test
    fun monthRangeAndPreviousWindow() {
        assertEquals(LocalDate.of(2026, 10, 1), StatsRange.THIS_MONTH.startDate(today))
        assertEquals(LocalDate.of(2026, 9, 1), StatsRange.THIS_MONTH.previousStartDate(today))
        assertEquals(LocalDate.of(2026, 9, 30), StatsRange.THIS_MONTH.previousEndDate(today))
    }

    @Test
    fun last30DaysPreviousWindow() {
        assertEquals(LocalDate.of(2026, 10, 2), StatsRange.MONTH30.startDate(today))
        assertEquals(LocalDate.of(2026, 9, 2), StatsRange.MONTH30.previousStartDate(today))
        assertEquals(LocalDate.of(2026, 10, 1), StatsRange.MONTH30.previousEndDate(today))
    }
}
