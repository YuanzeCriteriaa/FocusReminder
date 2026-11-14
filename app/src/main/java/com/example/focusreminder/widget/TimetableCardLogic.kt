package com.example.focusreminder.widget

import com.example.focusreminder.calendar.data.IcsEngine
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * C 今日课表卡（4×2）纯函数层：模型与文案，不依赖 Android，可单测。
 *
 * 数据口径（对齐 v2.9.4 课表）：只取 ICS 有时间的"忙"事件（非全天、非 transparent）；
 * 进行中 = startAt <= now < endAt；「下一节」今天没有时补明天第一节（用户定稿）。
 */

data class TimetableRow(
    val timeText: String, // "HH:mm–HH:mm"
    val title: String,
    val locationText: String?, // "@东2-201"，无地点为 null
    val ongoing: Boolean,
)

data class TimetableCardModel(
    val dateText: String, // "11月14日 · 周六"
    val rows: List<TimetableRow>,
    val hiddenCount: Int, // 超出 maxRows 折叠的节数
    val nextText: String?, // "下一节 X · N分钟后" / "明天 X · HH:mm"；无则 null
    val empty: Boolean, // 今天没有课（rows 为空）
)

object TimetableCardLogic {

    /** 4×2 高度直显上限（用户定稿：B/C/D 同页，C 折叠超出部分）。 */
    const val MAX_ROWS = 3

    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
    private val dateFmt = DateTimeFormatter.ofPattern("M月d日")
    private val weekdayNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    fun build(
        today: List<IcsEngine.IcsOccurrence>,
        tomorrow: List<IcsEngine.IcsOccurrence>,
        nowMillis: Long,
        zone: ZoneId,
        maxRows: Int = MAX_ROWS,
    ): TimetableCardModel {
        val todayDate = LocalDate.ofInstant(Instant.ofEpochMilli(nowMillis), zone)
        val todayStart = todayDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val todayEnd = todayDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val tomorrowEnd = todayDate.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()

        val busyToday = today.filter { isBusy(it) && it.endAt > todayStart && it.startAt < todayEnd }
            .sortedBy { it.startAt }
        val busyTomorrow = tomorrow.filter { isBusy(it) && it.endAt > todayEnd && it.startAt < tomorrowEnd }
            .sortedBy { it.startAt }

        fun timeText(o: IcsEngine.IcsOccurrence): String {
            val start = timeFmt.format(Instant.ofEpochMilli(o.startAt).atZone(zone))
            val end = timeFmt.format(Instant.ofEpochMilli(o.endAt).atZone(zone))
            return "$start–$end"
        }

        val allRows = busyToday.map {
            TimetableRow(
                timeText = timeText(it),
                title = it.title,
                locationText = it.location?.takeIf { l -> l.isNotBlank() }?.let { l -> "@$l" },
                ongoing = it.startAt <= nowMillis && nowMillis < it.endAt,
            )
        }
        val rows = allRows.take(maxRows)
        val hiddenCount = (allRows.size - rows.size).coerceAtLeast(0)

        val nextToday = busyToday.firstOrNull { it.startAt > nowMillis }
        val nextTomorrow = busyTomorrow.firstOrNull()
        val nextText = when {
            nextToday != null ->
                "下一节 ${nextToday.title} · ${formatCountdown(nextToday.startAt - nowMillis)}"
            nextTomorrow != null ->
                "明天 ${nextTomorrow.title} · ${timeFmt.format(Instant.ofEpochMilli(nextTomorrow.startAt).atZone(zone))}"
            else -> null
        }

        val weekday = weekdayNames[todayDate.dayOfWeek.value - 1]
        return TimetableCardModel(
            dateText = "${dateFmt.format(todayDate)} · $weekday",
            rows = rows,
            hiddenCount = hiddenCount,
            nextText = nextText,
            empty = allRows.isEmpty(),
        )
    }

    /** 倒计时文案：40分钟后 / 1小时5分后 / 1小时后 / 马上开始。 */
    fun formatCountdown(millis: Long): String {
        val totalMin = (millis / 60_000).coerceAtLeast(0)
        if (totalMin < 1) return "马上开始"
        val h = totalMin / 60
        val m = totalMin % 60
        return when {
            h == 0L -> "${m}分钟后"
            m == 0L -> "${h}小时后"
            else -> "${h}小时${m}分后"
        }
    }

    /**
     * 下一次需要重渲染的时刻（精确闹钟）：0 点跨天、每节课上下课边界、
     * 明天第一节上课（footer 倒计时切「马上开始」前兜底）。无课程时只剩 0 点。
     */
    fun nextTriggerAt(
        today: List<IcsEngine.IcsOccurrence>,
        tomorrow: List<IcsEngine.IcsOccurrence>,
        nowMillis: Long,
        dayEndMillis: Long,
    ): Long? {
        val busyToday = today.filter { isBusy(it) }
        val candidates = buildList {
            add(dayEndMillis)
            busyToday.forEach {
                if (it.startAt > nowMillis) add(it.startAt)
                if (it.endAt > nowMillis) add(it.endAt)
            }
            tomorrow.filter { isBusy(it) }.minByOrNull { it.startAt }?.let { add(it.startAt) }
        }
        return candidates.filter { it > nowMillis }.minOrNull()
    }

    private fun isBusy(o: IcsEngine.IcsOccurrence): Boolean = !o.allDay && !o.transparent
}
