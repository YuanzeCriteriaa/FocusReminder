package com.example.focusreminder.core.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuietHoursTest {

    private val hour = 60L * 60_000L
    private val day = 24 * hour

    private fun at(hourOfDay: Int, minute: Int = 0): Long {
        // 任取一个基准日 00:00，再加偏移
        val dayStart = 1_700_000_000_000L - (1_700_000_000_000L % day)
        return dayStart + hourOfDay * hour + minute * 60_000L
    }

    @Test
    fun disabledOrSameBoundsNeverQuiet() {
        val off = QuietHours.Config(enabled = false, startMinutes = 23 * 60, endMinutes = 7 * 60)
        assertFalse(QuietHours.inQuiet(off, at(23, 30)))
        val same = QuietHours.Config(enabled = true, startMinutes = 600, endMinutes = 600)
        assertFalse(QuietHours.inQuiet(same, at(10)))
    }

    @Test
    fun sameDayWindow() {
        val config = QuietHours.Config(enabled = true, startMinutes = 13 * 60, endMinutes = 15 * 60)
        assertTrue(QuietHours.inQuiet(config, at(14)))
        assertFalse(QuietHours.inQuiet(config, at(12)))
        assertFalse(QuietHours.inQuiet(config, at(15)))
        // 窗口内顺延到窗口结束
        assertEquals(at(15), QuietHours.adjustFireAt(config, at(14)))
        assertEquals(at(16), QuietHours.adjustFireAt(config, at(16)))
    }

    @Test
    fun overnightWindow() {
        val config = QuietHours.Config(enabled = true, startMinutes = 23 * 60, endMinutes = 7 * 60)
        assertTrue(QuietHours.inQuiet(config, at(23, 30)))
        assertTrue(QuietHours.inQuiet(config, at(3)))
        assertTrue(QuietHours.inQuiet(config, at(0)))
        assertFalse(QuietHours.inQuiet(config, at(7)))
        assertFalse(QuietHours.inQuiet(config, at(12)))
        // 23:30 的通知顺延到次日 07:00
        assertEquals(at(24) + 7 * hour, QuietHours.adjustFireAt(config, at(23, 30)))
        // 03:00 顺延到当天 07:00
        assertEquals(at(7), QuietHours.adjustFireAt(config, at(3)))
    }

    @Test
    fun endAtMidnightMeansWindowEndsNextDay() {
        val config = QuietHours.Config(enabled = true, startMinutes = 23 * 60, endMinutes = 0)
        assertTrue(QuietHours.inQuiet(config, at(23, 30)))
        assertEquals(at(24), QuietHours.adjustFireAt(config, at(23, 30)))
    }
}
