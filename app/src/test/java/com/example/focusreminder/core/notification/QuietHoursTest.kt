package com.example.focusreminder.core.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class QuietHoursTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun at(hourOfDay: Int, minute: Int = 0, dayOffset: Long = 0): Long =
        LocalDate.of(2026, 11, 9)
            .plusDays(dayOffset)
            .atTime(hourOfDay % 24, minute)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

    @Test
    fun disabledOrSameBoundsNeverQuiet() {
        val off = QuietHours.Config(enabled = false, startMinutes = 23 * 60, endMinutes = 7 * 60)
        assertFalse(QuietHours.inQuiet(off, at(23, 30), zone))
        val same = QuietHours.Config(enabled = true, startMinutes = 600, endMinutes = 600)
        assertFalse(QuietHours.inQuiet(same, at(10), zone))
    }

    @Test
    fun sameDayWindow() {
        val config = QuietHours.Config(enabled = true, startMinutes = 13 * 60, endMinutes = 15 * 60)
        assertTrue(QuietHours.inQuiet(config, at(14), zone))
        assertFalse(QuietHours.inQuiet(config, at(12), zone))
        assertFalse(QuietHours.inQuiet(config, at(15), zone))
        // 窗口内顺延到窗口结束
        assertEquals(at(15), QuietHours.adjustFireAt(config, at(14), zone))
        assertEquals(at(16), QuietHours.adjustFireAt(config, at(16), zone))
    }

    @Test
    fun overnightWindow() {
        val config = QuietHours.Config(enabled = true, startMinutes = 23 * 60, endMinutes = 7 * 60)
        assertTrue(QuietHours.inQuiet(config, at(23, 30), zone))
        assertTrue(QuietHours.inQuiet(config, at(3), zone))
        assertTrue(QuietHours.inQuiet(config, at(0), zone))
        assertFalse(QuietHours.inQuiet(config, at(7), zone))
        assertFalse(QuietHours.inQuiet(config, at(12), zone))
        // 23:30 的通知顺延到次日 07:00
        assertEquals(at(7, dayOffset = 1), QuietHours.adjustFireAt(config, at(23, 30), zone))
        // 03:00 顺延到当天 07:00
        assertEquals(at(7), QuietHours.adjustFireAt(config, at(3), zone))
    }

    @Test
    fun endAtMidnightMeansWindowEndsNextDay() {
        val config = QuietHours.Config(enabled = true, startMinutes = 23 * 60, endMinutes = 0)
        assertTrue(QuietHours.inQuiet(config, at(23, 30), zone))
        assertEquals(at(0, dayOffset = 1), QuietHours.adjustFireAt(config, at(23, 30), zone))
    }

    /**
     * 回归：窗口按本地时间解释。02:00（UTC+8）在 UTC 是前一日 18:00，
     * 旧实现按纪元分钟数取模会把 23:00–07:00 判定为"不在免扰"。
     */
    @Test
    fun quietWindowUsesLocalTimeNotUtc() {
        val config = QuietHours.Config(enabled = true, startMinutes = 23 * 60, endMinutes = 7 * 60)
        assertTrue(QuietHours.inQuiet(config, at(2), zone))
        assertEquals(at(7), QuietHours.adjustFireAt(config, at(2), zone))
    }
}
