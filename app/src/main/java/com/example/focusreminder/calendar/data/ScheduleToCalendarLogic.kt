package com.example.focusreminder.calendar.data

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * 「安排到日历」纯函数层（v2.9.12）：由代办/截止的现有时间信息推算新日程的
 * 默认起止。生成的日程是独立快照，与原条目不联动。
 */
object ScheduleToCalendarLogic {

    private const val HOUR_MS = 60L * 60L * 1000L
    private const val MINUTE_MS = 60L * 1000L

    /**
     * 锚点时刻前 1 小时 ~ 锚点（截止非全天、时间点代办）。
     * 锚点距今不足 1 小时或已过期时，开始收敛到当前时间（向上取整到分钟），
     * 结束至少为开始后 1 小时，锚点更晚时取锚点。
     */
    fun beforeInstant(anchor: Long, now: Long): Pair<Long, Long> {
        var start = anchor - HOUR_MS
        if (start < now) {
            start = (now + MINUTE_MS - 1) / MINUTE_MS * MINUTE_MS
        }
        val end = maxOf(anchor, start + HOUR_MS)
        return start to end
    }

    /** 窗口整体（时间段代办）：起点 ~ 终点，终点缺失或不晚于起点 +1 小时时兜底 1 小时。 */
    fun fullWindow(startAt: Long, endAt: Long?): Pair<Long, Long> =
        startAt to maxOf(endAt ?: 0L, startAt + HOUR_MS)

    /** 无固定时刻（间隔代办 / 全天截止）：明天上午 9:00–10:00。 */
    fun tomorrowMorning(today: LocalDate, zone: ZoneId): Pair<Long, Long> {
        val start = today.plusDays(1)
            .atTime(LocalTime.of(9, 0))
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
        return start to start + HOUR_MS
    }
}
