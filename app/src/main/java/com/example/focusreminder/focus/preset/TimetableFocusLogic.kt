package com.example.focusreminder.focus.preset

import com.example.focusreminder.calendar.data.IcsEngine.IcsOccurrence

/**
 * 课表联动专注（v2.9.7）纯函数层：课时窗模型与边界计算，不依赖 Android，可单测。
 *
 * 口径对齐 C 卡 TimetableCardLogic：只取 ICS 有时间的「忙」事件（非全天、非 transparent）。
 * 课时窗 = [startAt - 提前量, endAt)；相邻窗口重叠或相接（下一节提前开启时刻
 * ≤ 上一节下课）时合并为连续管控，课间空档大于提前量则各自成窗。
 */
object TimetableFocusLogic {

    data class ClassWindow(
        val title: String, // 窗内第一节课程名（轻通知文案用）
        val startAt: Long, // 第一节原始上课时刻
        val sessionStart: Long, // startAt - 提前量，本窗自动开启时刻
        val endAt: Long // 最后一节下课时刻，本窗自动结束时刻
    )

    fun isBusy(o: IcsOccurrence): Boolean = !o.allDay && !o.transparent

    /** 把忙事件按时 [sessionStart, endAt) 重叠/相接关系合并为课时窗，按开始时间排序。 */
    fun classWindows(occurrences: List<IcsOccurrence>, leadMillis: Long): List<ClassWindow> {
        val busy = occurrences.filter { isBusy(it) }.sortedBy { it.startAt }
        val windows = mutableListOf<ClassWindow>()
        for (o in busy) {
            if (o.endAt <= o.startAt) continue // 零长/倒挂事件跳过
            val sessionStart = o.startAt - leadMillis
            val last = windows.lastOrNull()
            if (last != null && sessionStart <= last.endAt) {
                if (o.endAt > last.endAt) {
                    windows[windows.size - 1] = last.copy(endAt = o.endAt)
                }
            } else {
                windows += ClassWindow(
                    title = o.title,
                    startAt = o.startAt,
                    sessionStart = sessionStart,
                    endAt = o.endAt
                )
            }
        }
        return windows
    }

    /** now 所处的课时窗（含提前开启段），无则 null。 */
    fun currentWindow(windows: List<ClassWindow>, nowMillis: Long): ClassWindow? =
        windows.firstOrNull { it.sessionStart <= nowMillis && nowMillis < it.endAt }

    /**
     * 下一个需要触发的时刻：各窗的开启/结束边界，外加 dayEndMillis（午夜）兜底——
     * 午夜触发一次重排即可让 8 天滚动窗口的边界链不断链。无任何未来边界返回 null。
     */
    fun nextTriggerAt(
        windows: List<ClassWindow>,
        nowMillis: Long,
        dayEndMillis: Long
    ): Long? {
        val candidates = buildList {
            add(dayEndMillis)
            windows.forEach {
                add(it.sessionStart)
                add(it.endAt)
            }
        }
        return candidates.filter { it > nowMillis }.minOrNull()
    }
}
