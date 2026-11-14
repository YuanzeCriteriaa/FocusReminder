package com.example.focusreminder.widget

import com.example.focusreminder.calendar.data.IcsEngine.IcsOccurrence
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C 今日课表卡纯函数层单测（口径对齐 IcsEngineTest 的 Asia/Shanghai 样例）。
 */
class TimetableCardLogicTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun at(date: String, hhmm: String): Long {
        val (h, m) = hhmm.split(":").map { it.toInt() }
        return LocalDate.parse(date).atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    }

    private fun occ(
        title: String,
        start: Long,
        end: Long,
        location: String? = null,
        allDay: Boolean = false,
        transparent: Boolean = false,
    ) = IcsOccurrence(
        eventId = 1L, uid = "u", title = title, location = location,
        allDay = allDay, transparent = transparent, startAt = start, endAt = end
    )

    @Test
    fun `列表排序_进行中高亮_下一节倒计时与折叠数`() {
        val day = "2026-11-14"
        val today = listOf(
            occ("线代", at(day, "13:00"), at(day, "14:40"), location = "东2-305"),
            occ("微积分", at(day, "10:00"), at(day, "11:40"), location = "东2-201"),
            occ("英语", at(day, "15:00"), at(day, "16:40")),
        )
        val now = at(day, "10:30")
        val model = TimetableCardLogic.build(today, emptyList(), now, zone)

        assertEquals("11月14日 · 周六", model.dateText)
        assertFalse(model.empty)
        // 排序按开始时间
        assertEquals(listOf("微积分", "线代", "英语"), model.rows.map { it.title })
        // 进行中只标当前节
        assertEquals(listOf(true, false, false), model.rows.map { it.ongoing })
        assertEquals("@东2-201", model.rows[0].locationText)
        assertEquals("10:00–11:40", model.rows[0].timeText)
        assertEquals("下一节 线代 · 2小时30分后", model.nextText)
        assertEquals(0, model.hiddenCount)
    }

    @Test
    fun `超过3节折叠_明天第一节补位`() {
        val day = "2026-11-14"
        val nextDay = "2026-11-15"
        val today = (1..4).map { i ->
            occ("课$i", at(day, "${8 + i}:00".padStart(5, '0')), at(day, "${8 + i}:50".padStart(5, '0')))
        }
        val tomorrow = listOf(occ("高数", at(nextDay, "08:00"), at(nextDay, "09:40")))
        val now = at(day, "18:00") // 4 节全结束后
        val model = TimetableCardLogic.build(today, tomorrow, now, zone)

        assertEquals(3, model.rows.size)
        assertEquals(1, model.hiddenCount)
        assertEquals("明天 高数 · 08:00", model.nextText)
    }

    @Test
    fun `全天与闲事件不进课表`() {
        val day = "2026-11-14"
        val today = listOf(
            occ("全天日历", at(day, "00:00"), at(day, "23:59"), allDay = true),
            occ("闲事", at(day, "10:00"), at(day, "11:00"), transparent = true),
        )
        val model = TimetableCardLogic.build(today, emptyList(), at(day, "09:00"), zone)
        assertTrue(model.empty)
        assertNull(model.nextText)
    }

    @Test
    fun `今天没课补明天第一节_无课无下一节`() {
        val day = "2026-11-14"
        val nextDay = "2026-11-15"
        val withTomorrow = TimetableCardLogic.build(
            emptyList(),
            listOf(occ("高数", at(nextDay, "08:00"), at(nextDay, "09:40"))),
            at(day, "12:00"), zone
        )
        assertTrue(withTomorrow.empty)
        assertEquals("明天 高数 · 08:00", withTomorrow.nextText)

        val nothing = TimetableCardLogic.build(emptyList(), emptyList(), at(day, "12:00"), zone)
        assertTrue(nothing.empty)
        assertNull(nothing.nextText)
    }

    @Test
    fun `倒计时文案分档`() {
        assertEquals("马上开始", TimetableCardLogic.formatCountdown(30_000))
        assertEquals("40分钟后", TimetableCardLogic.formatCountdown(40 * 60_000))
        assertEquals("1小时后", TimetableCardLogic.formatCountdown(60 * 60_000))
        assertEquals("1小时5分后", TimetableCardLogic.formatCountdown(65 * 60_000))
    }

    @Test
    fun `下次刷新触发点取0点与课程边界的最小值`() {
        val day = "2026-11-14"
        val nextDay = "2026-11-15"
        val today = listOf(
            occ("进行中", at(day, "10:00"), at(day, "11:40")),
            occ("下一节", at(day, "13:00"), at(day, "14:40")),
        )
        val tomorrow = listOf(occ("高数", at(nextDay, "08:00"), at(nextDay, "09:40")))
        val now = at(day, "10:30")
        val dayEnd = at(nextDay, "00:00")

        // 正在上课：下次触发 = 下课边界
        assertEquals(at(day, "11:40"), TimetableCardLogic.nextTriggerAt(today, tomorrow, now, dayEnd))

        // 课间：下次触发 = 下节上课
        assertEquals(at(day, "13:00"), TimetableCardLogic.nextTriggerAt(today, tomorrow, at(day, "12:00"), dayEnd))

        // 全部结束后：下次触发 = 0 点跨天
        assertEquals(dayEnd, TimetableCardLogic.nextTriggerAt(today, tomorrow, at(day, "15:00"), dayEnd))

        // 今天无课：只剩 0 点（明天第一节的上课点不该早于 0 点）
        assertEquals(dayEnd, TimetableCardLogic.nextTriggerAt(emptyList(), tomorrow, at(day, "15:00"), dayEnd))
    }
}
