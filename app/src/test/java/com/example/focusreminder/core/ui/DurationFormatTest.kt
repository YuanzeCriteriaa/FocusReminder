package com.example.focusreminder.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DurationFormatTest {

    @Test
    fun formatsSecondsMinutesAndHours() {
        assertEquals("0秒", formatDurationLabel(0L))
        assertEquals("45秒", formatDurationLabel(45_000L))
        assertEquals("1分钟", formatDurationLabel(60_000L))
        assertEquals("2分钟", formatDurationLabel(120_000L))
        assertEquals("1分30秒", formatDurationLabel(90_000L))
        assertEquals("1小时", formatDurationLabel(3_600_000L))
        assertEquals("1小时30分", formatDurationLabel(5_400_000L))
    }
}
