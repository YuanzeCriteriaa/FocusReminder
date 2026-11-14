package com.example.focusreminder.focus.preset

import com.example.focusreminder.calendar.data.IcsEngine.IcsOccurrence
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 课表联动专注纯函数层单测（口径对齐 TimetableCardLogicTest 的 Asia/Shanghai 样例）。
 */
class TimetableFocusLogicTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun at(date: String, hhmm: String): Long {
        val (h, m) = hhmm.split(":").map { it.toInt() }
        return LocalDate.parse(date).atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    }

    private val lead = 5 * 60_000L

    private fun occ(
        title: String,
        start: Long,
        end: Long,
        allDay: Boolean = false,
        transparent: Boolean = false,
    ) = IcsOccurrence(
        eventId = 1L, uid = "u", title = title, location = null,
        allDay = allDay, transparent = transparent, startAt = start, endAt = end
    )

    @Test
    fun `课时窗_提前量与busy过滤`() {
        val day = "2026-11-16"
        val windows = TimetableFocusLogic.classWindows(
            listOf(
                occ("体育", at(day, "16:00"), at(day, "17:00")),
                occ("全天事项", at(day, "08:00"), at(day, "18:00"), allDay = true),
                occ("闲事件", at(day, "09:00"), at(day, "10:00"), transparent = true)
            ),
            lead
        )
        assertEquals(1, windows.size)
        val w = windows.single()
        assertEquals("体育", w.title)
        assertEquals(at(day, "15:55"), w.sessionStart)
        assertEquals(at(day, "17:00"), w.endAt)
    }

    @Test
    fun `连堂衔接_下一节提前开启时刻不晚于上一节下课则合并`() {
        val day = "2026-11-16"
        // 英语 11:45 上课，提前 5 分钟 = 11:40 开启，恰好接上高数 11:40 下课 → 连续管控
        val windows = TimetableFocusLogic.classWindows(
            listOf(
                occ("高数", at(day, "10:00"), at(day, "11:40")),
                occ("英语", at(day, "11:45"), at(day, "13:30"))
            ),
            lead
        )
        assertEquals(1, windows.size)
        assertEquals(at(day, "09:55"), windows.single().sessionStart)
        assertEquals(at(day, "13:30"), windows.single().endAt)
    }

    @Test
    fun `课间空档大于提前量_各自成窗`() {
        val day = "2026-11-16"
        val windows = TimetableFocusLogic.classWindows(
            listOf(
                occ("高数", at(day, "10:00"), at(day, "11:40")),
                occ("英语", at(day, "13:00"), at(day, "14:40"))
            ),
            lead
        )
        assertEquals(2, windows.size)
        assertEquals(at(day, "09:55"), windows[0].sessionStart)
        assertEquals(at(day, "12:55"), windows[1].sessionStart)
    }

    @Test
    fun `currentWindow_开启段内也算进行中_结束时刻不算`() {
        val day = "2026-11-16"
        val windows = TimetableFocusLogic.classWindows(
            listOf(occ("高数", at(day, "10:00"), at(day, "11:40"))),
            lead
        )
        assertEquals("高数", TimetableFocusLogic.currentWindow(windows, at(day, "09:55"))?.title)
        assertEquals("高数", TimetableFocusLogic.currentWindow(windows, at(day, "10:00"))?.title)
        assertNull(TimetableFocusLogic.currentWindow(windows, at(day, "09:54")))
        assertNull(TimetableFocusLogic.currentWindow(windows, at(day, "11:40")))
    }

    @Test
    fun `nextTriggerAt_取最近未来边界并含午夜兜底`() {
        val day = "2026-11-16"
        val windows = TimetableFocusLogic.classWindows(
            listOf(occ("高数", at(day, "10:00"), at(day, "11:40"))),
            lead
        )
        val midnight = at("2026-11-17", "00:00")
        assertEquals(at(day, "09:55"), TimetableFocusLogic.nextTriggerAt(windows, at(day, "08:00"), midnight))
        assertEquals(at(day, "11:40"), TimetableFocusLogic.nextTriggerAt(windows, at(day, "10:00"), midnight))
        assertEquals(midnight, TimetableFocusLogic.nextTriggerAt(windows, at(day, "12:00"), midnight))
        assertNull(TimetableFocusLogic.nextTriggerAt(windows, at(day, "12:00"), at(day, "11:00")))
    }

    @Test
    fun `零长事件与乱序输入`() {
        val day = "2026-11-16"
        val windows = TimetableFocusLogic.classWindows(
            listOf(
                occ("英语", at(day, "13:00"), at(day, "14:40")),
                occ("空", at(day, "12:00"), at(day, "12:00")),
                occ("高数", at(day, "10:00"), at(day, "11:40"))
            ),
            lead
        )
        assertEquals(2, windows.size)
        assertEquals("高数", windows[0].title)
        assertFalse(TimetableFocusLogic.isBusy(occ("全天", 0L, 1L, allDay = true)))
    }
}
