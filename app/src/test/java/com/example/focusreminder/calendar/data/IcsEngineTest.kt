package com.example.focusreminder.calendar.data

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IcsEngineTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun millis(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        ZonedDateTime.of(y, mo, d, h, mi, 0, 0, zone).toInstant().toEpochMilli()

    private val sampleIcs = """
        BEGIN:VCALENDAR
        VERSION:2.0
        BEGIN:VEVENT
        UID:weekly-1
        DTSTART;TZID=Asia/Shanghai:20261109T090000
        DTEND;TZID=Asia/Shanghai:20261109T100000
        RRULE:FREQ=WEEKLY;BYDAY=MO,WE
        SUMMARY:组会
        END:VEVENT
        BEGIN:VEVENT
        UID:single-1
        DTSTART;TZID=Asia/Shanghai:20261111T140000
        DTEND;TZID=Asia/Shanghai:20261111T150000
        SUMMARY:单次讲座
        END:VEVENT
        BEGIN:VEVENT
        UID:allday-1
        DTSTART;VALUE=DATE:20261110
        DTEND;VALUE=DATE:20261111
        SUMMARY:全天事务
        TRANSP:TRANSPARENT
        END:VEVENT
        END:VCALENDAR
    """.trimIndent().replace("\n", "\r\n")

    @Test
    fun `parse extracts events with rules and flags`() {
        val parsed = IcsEngine.parse(sampleIcs.byteInputStream(), zone)
        assertEquals(3, parsed.events.size)
        val weekly = parsed.events.first { it.uid == "weekly-1" }
        assertTrue(weekly.rrule?.startsWith("FREQ=WEEKLY") == true)
        assertTrue(weekly.rrule?.contains("BYDAY=MO,WE") == true)
        assertEquals(millis(2026, 11, 9, 9, 0), weekly.startAt)
        val allDay = parsed.events.first { it.uid == "allday-1" }
        assertTrue(allDay.allDay)
        assertTrue(allDay.transparent)
    }

    @Test
    fun `expand weekly recurrence over one week window`() {
        val parsed = IcsEngine.parse(sampleIcs.byteInputStream(), zone)
        val start = millis(2026, 11, 9, 0, 0)
        val end = millis(2026, 11, 16, 0, 0)
        val occ = IcsEngine.expand(parsed.events, start, end, zone)
        // 组会：周一 11/9 + 周三 11/11；单次讲座：11/11 14:00；全天：11/10
        assertEquals(4, occ.size)
        val weeklyStarts = occ.filter { it.uid == "weekly-1" }.map { it.startAt }
        assertEquals(
            listOf(millis(2026, 11, 9, 9, 0), millis(2026, 11, 11, 9, 0)),
            weeklyStarts
        )
    }

    @Test
    fun `parse tolerates UTF-8 BOM prefix`() {
        val withBom = "\uFEFF" + sampleIcs
        val parsed = IcsEngine.parse(withBom.byteInputStream(), zone)
        assertEquals(3, parsed.events.size)
    }

    @Test
    fun `conflict requires overlap and ignores transparent`() {
        val parsed = IcsEngine.parse(sampleIcs.byteInputStream(), zone)
        val start = millis(2026, 11, 9, 0, 0)
        val end = millis(2026, 11, 16, 0, 0)
        val occ = IcsEngine.expand(parsed.events, start, end, zone)

        // 与组会 09:00–10:00 重叠 → 1 个冲突
        val conflicts = IcsEngine.findConflicts(
            occ, millis(2026, 11, 9, 9, 30), millis(2026, 11, 9, 10, 30)
        )
        assertEquals(1, conflicts.size)
        assertEquals("组会", conflicts[0].title)

        // 全天事务是 TRANSPARENT（闲）→ 时间点落在其中不算冲突
        val instantConflicts = IcsEngine.findConflictsForInstants(
            occ, listOf(millis(2026, 11, 10, 12, 0))
        )
        assertEquals(0, instantConflicts.size)

        // 时间点落在单次讲座 14:00–15:00 内 → 冲突
        val single = IcsEngine.findConflictsForInstants(
            occ, listOf(millis(2026, 11, 11, 14, 30))
        )
        assertEquals(1, single.size)
        assertEquals("单次讲座", single[0].title)
    }
}
