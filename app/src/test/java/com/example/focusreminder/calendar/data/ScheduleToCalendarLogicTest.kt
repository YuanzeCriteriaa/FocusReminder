package com.example.focusreminder.calendar.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/**
 * 「安排到日历」默认起止推算单测：锚点前1小时、临近/过期收敛、窗口原样、
 * 终点兜底、明天上午兜底。
 */
class ScheduleToCalendarLogicTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2026, 11, 24)

    // 固定「现在」：2026-11-24 10:00:30（非整分，验证向上取整到分钟）
    private val now = today.atTime(10, 0, 30).atZone(zone).toInstant().toEpochMilli()

    private fun at(hour: Int, minute: Int, second: Int = 0): Long =
        today.atTime(hour, minute, second).atZone(zone).toInstant().toEpochMilli()

    @Test fun `截止正常 - 锚点前1小时到锚点`() {
        val (start, end) = ScheduleToCalendarLogic.beforeInstant(at(18, 0), now)
        assertEquals(at(17, 0), start)
        assertEquals(at(18, 0), end)
    }

    @Test fun `截止临近 - 开始收敛到当前分钟`() {
        val (start, end) = ScheduleToCalendarLogic.beforeInstant(at(10, 30, 30), now)
        assertEquals(at(10, 1), start)
        assertEquals(at(11, 1), end)
    }

    @Test fun `截止已过期 - 从当前起1小时`() {
        val (start, end) = ScheduleToCalendarLogic.beforeInstant(at(8, 0, 30), now)
        assertEquals(at(10, 1), start)
        assertEquals(at(11, 1), end)
    }

    @Test fun `窗口 - 整段原样`() {
        val (start, end) = ScheduleToCalendarLogic.fullWindow(at(14, 0), at(16, 30))
        assertEquals(at(14, 0), start)
        assertEquals(at(16, 30), end)
    }

    @Test fun `窗口 - 终点缺失或不足1小时时兜底`() {
        assertEquals(at(14, 0) to at(15, 0), ScheduleToCalendarLogic.fullWindow(at(14, 0), null))
        assertEquals(at(14, 0) to at(15, 0), ScheduleToCalendarLogic.fullWindow(at(14, 0), at(14, 30)))
    }

    @Test fun `无时刻 - 明天上午9到10点`() {
        val (start, end) = ScheduleToCalendarLogic.tomorrowMorning(today, zone)
        val tomorrow = today.plusDays(1)
        assertEquals(tomorrow.atTime(9, 0).atZone(zone).toInstant().toEpochMilli(), start)
        assertEquals(tomorrow.atTime(10, 0).atZone(zone).toInstant().toEpochMilli(), end)
    }
}
