package com.example.focusreminder.widget

import com.example.focusreminder.calendar.data.IcsEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 今日安排卡（v2.9.10 C 卡改版）纯函数层单测：五类混排、逾期纳入、无时间组、
 * 折叠、下一项、触发点。
 */
class TodayPlanCardLogicTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun millis(date: String, time: String = "00:00"): Long =
        LocalDateTime.parse("${date}T$time").atZone(zone).toInstant().toEpochMilli()

    private fun ics(
        title: String,
        start: Long,
        end: Long,
        allDay: Boolean = false,
        transparent: Boolean = false,
    ): IcsEngine.IcsOccurrence = IcsEngine.IcsOccurrence(
        eventId = 1, uid = "u", title = title, location = null,
        allDay = allDay, transparent = transparent, startAt = start, endAt = end
    )

    // 固定「现在」= 2026-11-19 12:00
    private val now = millis("2026-11-19", "12:00")

    @Test
    fun `五类事项按时间混排`() {
        val model = TodayPlanCardLogic.build(
            todayIcs = listOf(ics("高数", millis("2026-11-19", "08:00"), millis("2026-11-19", "09:35"))),
            tomorrowIcs = emptyList(),
            events = listOf(PlanEvent("组会", null, false, millis("2026-11-19", "10:00"), millis("2026-11-19", "11:00"), false)),
            tasks = listOf(PlanTask("交报告", millis("2026-11-19", "09:00"))),
            reminders = listOf(PlanReminder("吃药", millis("2026-11-19", "18:00"), pending = false)),
            todos = listOf(PlanTodo("拿快递", millis("2026-11-19", "07:00"), ongoing = false)),
            assignments = listOf(PlanAssignment("作业一", "化学", millis("2026-11-19", "23:00"))),
            nowMillis = now,
            zone = zone,
        )
        val titles = model.rows.map { it.title }
        assertEquals(listOf("拿快递", "高数", "交报告", "组会", "吃药", "作业一"), titles)
        assertEquals("07:00", model.rows[0].timeText)
        assertEquals("08:00–09:35", model.rows[1].timeText)
        assertEquals("已过期", model.rows[2].timeText) // 截止 09:00 早于 now 12:00
        assertEquals("10:00–11:00", model.rows[3].timeText)
        assertEquals("18:00", model.rows[4].timeText)
        assertEquals("23:00", model.rows[5].timeText)
        assertEquals(PlanType.TODO, model.rows[0].type)
        assertEquals(PlanType.ICS_EVENT, model.rows[1].type)
        assertEquals(PlanType.TASK, model.rows[2].type)
        assertEquals(PlanType.REMINDER, model.rows[4].type)
        assertEquals(PlanType.ASSIGNMENT, model.rows[5].type)
        assertFalse(model.empty)
    }

    @Test
    fun `过期截止与作业显示已过期且置顶`() {
        val model = TodayPlanCardLogic.build(
            todayIcs = listOf(ics("晚课", millis("2026-11-19", "19:00"), millis("2026-11-19", "20:30"))),
            tomorrowIcs = emptyList(),
            events = emptyList(),
            tasks = listOf(PlanTask("昨日截止", millis("2026-11-18", "09:00"))),
            reminders = emptyList(),
            todos = emptyList(),
            assignments = listOf(PlanAssignment("过期作业", "物理", millis("2026-11-18", "23:59"))),
            nowMillis = now,
            zone = zone,
        )
        // 过期项按时间排：作业(18日23:59)在截止(18日09:00)之后，都在晚课(19:00 今日)前
        assertEquals(listOf("昨日截止", "过期作业", "晚课"), model.rows.map { it.title })
        assertEquals("已过期", model.rows[0].timeText)
        assertEquals("已过期", model.rows[1].timeText)
    }

    @Test
    fun `无时间组置顶_全天日程_待确认_无时刻代办`() {
        val model = TodayPlanCardLogic.build(
            todayIcs = emptyList(),
            tomorrowIcs = emptyList(),
            events = listOf(PlanEvent("全天活动", null, true, millis("2026-11-19"), millis("2026-11-19", "23:59"), false)),
            tasks = emptyList(),
            reminders = listOf(PlanReminder("未确认提醒", millis("2026-11-19", "09:00"), pending = true)),
            todos = listOf(PlanTodo("随时做的事", null, ongoing = false)),
            assignments = emptyList(),
            nowMillis = now,
            zone = zone,
        )
        assertEquals(listOf("全天活动", "未确认提醒", "随时做的事"), model.rows.map { it.title })
        assertEquals("全天", model.rows[0].timeText)
        assertEquals("待确认", model.rows[1].timeText)
        assertEquals("—", model.rows[2].timeText)
    }

    @Test
    fun `进行中日程与窗口代办高亮`() {
        val model = TodayPlanCardLogic.build(
            todayIcs = listOf(ics("进行中的课", millis("2026-11-19", "11:00"), millis("2026-11-19", "12:30"))),
            tomorrowIcs = emptyList(),
            events = emptyList(),
            tasks = emptyList(),
            reminders = emptyList(),
            todos = listOf(PlanTodo("窗口代办", null, ongoing = true, windowEndAt = millis("2026-11-19", "18:00"))),
            assignments = emptyList(),
            nowMillis = now,
            zone = zone,
        )
        assertTrue(model.rows.first { it.title == "进行中的课" }.ongoing)
        val todoRow = model.rows.first { it.title == "窗口代办" }
        assertTrue(todoRow.ongoing)
        assertEquals("进行中", todoRow.timeText)
    }

    @Test
    fun `折叠与hiddenCount`() {
        val rows = (1..8).map {
            PlanTask("任务$it", millis("2026-11-19", "%02d:00".format(it)))
        }
        val model = TodayPlanCardLogic.build(
            todayIcs = emptyList(), tomorrowIcs = emptyList(), events = emptyList(),
            tasks = rows, reminders = emptyList(), todos = emptyList(),
            assignments = emptyList(), nowMillis = now, zone = zone,
        )
        assertEquals(8, model.rows.size)
        val shown = model.rows.take(6)
        assertEquals(2, model.hiddenCount(shown.size))
        assertEquals(0, model.hiddenCount(model.rows.size))
    }

    @Test
    fun `下一项取今天最近的未来事项_否则补明天第一节`() {
        val withNext = TodayPlanCardLogic.build(
            todayIcs = listOf(ics("下午课", millis("2026-11-19", "14:00"), millis("2026-11-19", "15:00"))),
            tomorrowIcs = emptyList(),
            events = emptyList(), tasks = emptyList(),
            reminders = emptyList(), todos = emptyList(), assignments = emptyList(),
            nowMillis = now, zone = zone,
        )
        assertEquals("下一项 下午课 · 2小时后", withNext.nextText)

        val tomorrowOnly = TodayPlanCardLogic.build(
            todayIcs = emptyList(),
            tomorrowIcs = listOf(ics("明天高数", millis("2026-11-20", "08:00"), millis("2026-11-20", "09:35"))),
            events = emptyList(), tasks = emptyList(),
            reminders = emptyList(), todos = emptyList(), assignments = emptyList(),
            nowMillis = now, zone = zone,
        )
        assertEquals("明天 明天高数 · 08:00", tomorrowOnly.nextText)

        val nothing = TodayPlanCardLogic.build(
            todayIcs = emptyList(), tomorrowIcs = emptyList(), events = emptyList(),
            tasks = emptyList(), reminders = emptyList(), todos = emptyList(),
            assignments = emptyList(), nowMillis = now, zone = zone,
        )
        assertNull(nothing.nextText)
        assertTrue(nothing.empty)
    }

    @Test
    fun `今天未到的提醒纳入_明天及以后的剔除`() {
        val model = TodayPlanCardLogic.build(
            todayIcs = emptyList(), tomorrowIcs = emptyList(), events = emptyList(),
            tasks = emptyList(),
            reminders = listOf(
                PlanReminder("今天稍后", millis("2026-11-19", "20:00"), pending = false),
                PlanReminder("明天的", millis("2026-11-20", "08:00"), pending = false),
            ),
            todos = emptyList(), assignments = emptyList(),
            nowMillis = now, zone = zone,
        )
        assertEquals(listOf("今天稍后"), model.rows.map { it.title })
    }

    @Test
    fun `nextTriggerAt取五类边界与0点的最小值`() {
        val trigger = TodayPlanCardLogic.nextTriggerAt(
            todayIcs = listOf(ics("课", millis("2026-11-19", "08:00"), millis("2026-11-19", "09:35"))),
            events = listOf(PlanEvent("会", null, false, millis("2026-11-19", "10:00"), millis("2026-11-19", "11:00"), false)),
            tasks = listOf(PlanTask("截止", millis("2026-11-19", "13:00"))),
            reminders = listOf(PlanReminder("提醒", millis("2026-11-19", "18:00"), pending = false)),
            todos = listOf(PlanTodo("代办", millis("2026-11-19", "15:00"), ongoing = false)),
            assignments = listOf(PlanAssignment("作业", "课", millis("2026-11-19", "23:00"))),
            nowMillis = now,
            dayEndMillis = millis("2026-11-20"),
        )
        // 现在是 12:00 → 最近的未来边界是 13:00 截止
        assertEquals(millis("2026-11-19", "13:00"), trigger)

        val onlyMidnight = TodayPlanCardLogic.nextTriggerAt(
            todayIcs = emptyList(), events = emptyList(), tasks = emptyList(),
            reminders = emptyList(), todos = emptyList(), assignments = emptyList(),
            nowMillis = now,
            dayEndMillis = millis("2026-11-20"),
        )
        assertEquals(millis("2026-11-20"), onlyMidnight)
    }

    @Test
    fun `日期头文案`() {
        val model = TodayPlanCardLogic.build(
            todayIcs = emptyList(), tomorrowIcs = emptyList(), events = emptyList(),
            tasks = emptyList(), reminders = emptyList(), todos = emptyList(),
            assignments = emptyList(), nowMillis = now, zone = zone,
        )
        assertEquals("11月19日 · 周四", model.dateText)
        assertTrue(model.empty)
    }
}
