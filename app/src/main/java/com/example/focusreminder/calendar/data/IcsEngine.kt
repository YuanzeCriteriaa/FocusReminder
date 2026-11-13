package com.example.focusreminder.calendar.data

import biweekly.Biweekly
import biweekly.ICalendar
import biweekly.component.VEvent
import biweekly.util.Duration
import biweekly.util.Recurrence
import biweekly.util.com.google.ical.compat.javautil.DateIterator
import com.example.focusreminder.core.database.IcsEventEntity
import java.io.InputStream
import java.time.ZoneId
import java.util.UUID
import kotlin.math.min

/**
 * .ics 解析与重复事件展开的纯函数层（不依赖 Android，可单测）。
 * 存储语义：重复事件按原始 RRULE 保存，查询时实时展开；
 * EXDATE 与 RECURRENCE-ID 修改的实例在展开时剔除/替换。
 */
object IcsEngine {

    /** 单事件展开上限，防止病态规则（如无 UNTIL 且间隔极短）撑爆内存。 */
    private const val MAX_OCCURRENCES_PER_EVENT = 2000

    data class IcsOccurrence(
        val eventId: Long,
        val uid: String,
        val title: String,
        val location: String?,
        val allDay: Boolean,
        val transparent: Boolean,
        val startAt: Long,
        val endAt: Long
    )

    data class ParsedCalendar(
        val events: List<IcsEventEntity>,
        val totalCount: Int
    )

    fun parse(stream: InputStream, zone: ZoneId): ParsedCalendar {
        // 剥掉 UTF-8 BOM：部分导出工具（如 KejianToIcs）带 BOM，
        // biweekly 会把 "\uFEFFBEGIN:VCALENDAR" 当非法标记导致解析为空。
        val text = stream.readBytes().toString(Charsets.UTF_8).trimStart('\uFEFF')
        val icals = Biweekly.parse(text).all()
        return ParsedCalendar(
            events = parseEntities(icals, zone),
            totalCount = icals.sumOf { it.events.size }
        )
    }

    fun parseEntities(icals: List<ICalendar>, zone: ZoneId): List<IcsEventEntity> {
        val result = ArrayList<IcsEventEntity>()
        for (ical in icals) {
            for (e in ical.events) {
                toEntity(e, zone)?.let { result += it }
            }
        }
        return result
    }

    private fun toEntity(e: VEvent, zone: ZoneId): IcsEventEntity? {
        // CANCELLED 事件不入库
        if (e.status?.value?.contains("CANCEL", ignoreCase = true) == true) return null
        val start = e.dateStart?.value ?: return null
        val allDay = !start.hasTime()
        val startMillis = start.time
        val endMillis = when {
            e.dateEnd?.value != null -> e.dateEnd.value.time
            e.duration?.value != null -> startMillis + durationMillis(e.duration.value)
            allDay -> startMillis + 24L * 60 * 60 * 1000
            else -> startMillis + 60L * 60 * 1000
        }
        val exDates = ArrayList<Long>()
        e.exceptionDates?.forEach { prop ->
            prop.values?.forEach { d -> if (d != null) exDates += d.time }
        }
        val uid = e.uid?.value?.takeIf { it.isNotBlank() }
            ?: ("generated-" + UUID.randomUUID())
        return IcsEventEntity(
            uid = uid,
            recurrenceIdAt = e.recurrenceId?.value?.time,
            sequence = e.sequence?.value?.toInt() ?: 0,
            lastModified = null,
            title = e.summary?.value?.takeIf { it.isNotBlank() } ?: "(无标题)",
            location = e.location?.value?.takeIf { it.isNotBlank() },
            description = e.description?.value?.takeIf { it.isNotBlank() },
            allDay = allDay,
            startAt = startMillis,
            endAt = endMillis,
            timeZoneId = zone.id,
            rrule = e.recurrenceRule?.value?.let { rruleToString(it) }?.takeIf { it.isNotBlank() },
            exDates = exDates.joinToString(",").takeIf { it.isNotEmpty() },
            transparent = e.transparency?.value?.equals("TRANSPARENT", ignoreCase = true) == true
        )
    }

    private fun durationMillis(d: Duration): Long {
        val weeks = d.weeks ?: 0
        val days = weeks * 7L + (d.days ?: 0)
        val hours = days * 24L + (d.hours ?: 0)
        val minutes = hours * 60L + (d.minutes ?: 0)
        return minutes * 60L * 1000L + (d.seconds ?: 0) * 1000L
    }

    /**
     * 把 RRULE 值字符串还原为 Recurrence 对象。biweekly 没有直接的
     * Recurrence.parse，借一段最小 ICS 文本让库自己的 scribe 解析。
     */
    private fun parseRule(ruleStr: String): Recurrence? = runCatching {
        val dummy = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\n" +
            "DTSTART:19700101T000000Z\r\nRRULE:$ruleStr\r\n" +
            "END:VEVENT\r\nEND:VCALENDAR"
        Biweekly.parse(dummy).first()?.events?.firstOrNull()?.recurrenceRule?.value
    }.getOrNull()

    /**
     * 把 Recurrence 序列化回 RRULE 值文本。注意库的 Recurrence.toString()
     * 不是 RFC 文本（返回类名@hash），必须自己拼。
     */
    private fun rruleToString(r: Recurrence): String? {
        val freq = r.frequency ?: return null
        val parts = ArrayList<String>()
        parts += "FREQ=" + freq.name
        r.until?.let { until ->
            val fmt = java.text.SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", java.util.Locale.US)
            fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
            parts += "UNTIL=" + fmt.format(until)
        }
        r.count?.let { parts += "COUNT=$it" }
        r.interval?.let { parts += "INTERVAL=$it" }
        r.workweekStarts?.let { parts += "WKST=" + it.abbr }
        r.byDay?.takeIf { it.isNotEmpty() }?.let { list ->
            parts += "BYDAY=" + list.joinToString(",") { d ->
                (d.num?.toString() ?: "") + (d.day?.abbr ?: "")
            }
        }
        r.byMonthDay?.takeIf { it.isNotEmpty() }?.let { parts += "BYMONTHDAY=" + it.joinToString(",") }
        r.byYearDay?.takeIf { it.isNotEmpty() }?.let { parts += "BYYEARDAY=" + it.joinToString(",") }
        r.byWeekNo?.takeIf { it.isNotEmpty() }?.let { parts += "BYWEEKNO=" + it.joinToString(",") }
        r.byMonth?.takeIf { it.isNotEmpty() }?.let { parts += "BYMONTH=" + it.joinToString(",") }
        r.bySetPos?.takeIf { it.isNotEmpty() }?.let { parts += "BYSETPOS=" + it.joinToString(",") }
        r.byHour?.takeIf { it.isNotEmpty() }?.let { parts += "BYHOUR=" + it.joinToString(",") }
        r.byMinute?.takeIf { it.isNotEmpty() }?.let { parts += "BYMINUTE=" + it.joinToString(",") }
        r.bySecond?.takeIf { it.isNotEmpty() }?.let { parts += "BYSECOND=" + it.joinToString(",") }
        return parts.joinToString(";")
    }

    /**
     * 把 [events] 展开成 [windowStart, windowEnd) 内的实际实例。
     * 非重复事件直接判断区间重叠；重复事件按 RRULE 展开（含 EXDATE、RECURRENCE-ID 剔除）。
     */
    fun expand(
        events: List<IcsEventEntity>,
        windowStart: Long,
        windowEnd: Long,
        zone: ZoneId
    ): List<IcsOccurrence> {
        if (windowEnd <= windowStart) return emptyList()
        val out = ArrayList<IcsOccurrence>()
        // RECURRENCE-ID 索引：这些时间点的主事件实例被单次修改替换，展开主事件时跳过。
        val recurrenceIdsByUid = HashMap<String, HashSet<Long>>()
        for (e in events) {
            e.recurrenceIdAt?.let { rid ->
                recurrenceIdsByUid.getOrPut(e.uid) { HashSet() }.add(rid)
            }
        }
        val tz = java.util.TimeZone.getTimeZone(zone)
        for (e in events) {
            val ruleStr = e.rrule
            if (ruleStr == null) {
                if (e.startAt < windowEnd && e.endAt > windowStart) {
                    out += e.toOccurrence(e.startAt, e.endAt)
                }
                continue
            }
            val rule = parseRule(ruleStr) ?: continue
            val exSet = e.exDates
                ?.split(",")?.mapNotNull { it.trim().toLongOrNull() }?.toHashSet()
                ?: emptySet()
            val overridden = recurrenceIdsByUid[e.uid]
            val singleDuration = (e.endAt - e.startAt).coerceAtLeast(0L)
            runCatching {
                val it: DateIterator = rule.getDateIterator(java.util.Date(e.startAt), tz)
                it.advanceTo(java.util.Date(windowStart))
                var count = 0
                while (it.hasNext() && count < MAX_OCCURRENCES_PER_EVENT) {
                    val start = it.next().time
                    if (start >= windowEnd) break
                    count++
                    val end = start + singleDuration
                    if (end <= windowStart) continue
                    if (start in exSet) continue
                    if (overridden != null && start in overridden) continue
                    out += e.toOccurrence(start, end)
                }
            }
        }
        out.sortBy { it.startAt }
        return out
    }

    /** 与 [startAt, endAt) 区间重叠的忙实例（不含"闲"事件），用于冲突检测。 */
    fun findConflicts(
        occurrences: List<IcsOccurrence>,
        startAt: Long,
        endAt: Long
    ): List<IcsOccurrence> = occurrences.filter {
        !it.transparent && it.startAt < endAt && it.endAt > startAt
    }

    /** 时间点落在忙事件内部才算冲突（用户选定的严格口径）。 */
    fun findConflictsForInstants(
        occurrences: List<IcsOccurrence>,
        instants: List<Long>
    ): List<IcsOccurrence> {
        if (instants.isEmpty()) return emptyList()
        return occurrences.filter { occ ->
            !occ.transparent && instants.any { it >= occ.startAt && it < occ.endAt }
        }
    }

    private fun IcsEventEntity.toOccurrence(start: Long, end: Long) = IcsOccurrence(
        eventId = id,
        uid = uid,
        title = title,
        location = location,
        allDay = allDay,
        transparent = transparent,
        startAt = start,
        endAt = end
    )

    /** 窗口安全性：把按月缓存的请求窗口收窄，避免重复展开同样的超大区间。 */
    fun clampWindow(start: Long, end: Long, maxSpanMillis: Long): Pair<Long, Long> =
        start to min(end, start + maxSpanMillis)
}
