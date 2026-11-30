package com.example.focusreminder.widget

import com.example.focusreminder.calendar.data.IcsEngine
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * C 卡「今日安排」纯函数层（v2.9.10 改版，原今日课表）：模型与文案，
 * 不依赖 Android，可单测。
 *
 * 五类事项按时间混排（用户定稿：今日为主+逾期不丢）：
 * - 日程（ICS 蓝绿区分不必，标签统一「日程」）：今日有时间段的忙事件 + 全天事件
 * - 截止：今日到期 + 已过期未完成（completedAt==null）
 * - 提醒：今天的触发点 + 待确认（PENDING occurrence）
 * - 待办：全部未完成；有今天触发时刻的按时间排，无时刻的排最前
 * - 作业：今日截止 + 已过期未完成
 *
 * 排序：无时间组（全天日程、无触发时刻待办）最前 → 其余按时刻升序（过期项
 * 时刻在过去，自然置顶可见）→ 同刻按类型稳定序。进行中（日程/窗口待办）整行高亮。
 */

enum class PlanType { ICS_EVENT, EVENT, TASK, REMINDER, TODO, ASSIGNMENT }

/** 输入：普通化后的事项（字段均为纯数据，widget 层从各仓库装配）。 */
data class PlanEvent(
    val title: String,
    val location: String?,
    val allDay: Boolean,
    val startAt: Long,
    val endAt: Long,
    val fromIcs: Boolean,
)

data class PlanTask(val title: String, val dueAt: Long?)

/** pending=待确认（已触发未确认，可能非今天）；否则 slotAt 为今天的触发时刻。 */
data class PlanReminder(val title: String, val slotAt: Long, val pending: Boolean)

/** fireAt=null 表示无今天触发时刻（ timeless 排最前）；ongoing=窗口常驻中（windowEndAt=窗口结束，供重渲染触发点）。 */
data class PlanTodo(val title: String, val fireAt: Long?, val ongoing: Boolean, val windowEndAt: Long? = null)

data class PlanAssignment(val title: String, val course: String?, val dueAt: Long)

data class PlanRow(
    val timeText: String, // "HH:mm–HH:mm" / "HH:mm" / "全天" / "已过期" / "待确认" / "—"
    val type: PlanType,
    val title: String,
    val subtitle: String?, // "@东2-201" / 课程名，无则 null
    val ongoing: Boolean,
    /** 排序键：时刻（无时间组为 Long.MIN_VALUE，全天日程在其前用 MIN+1）。 */
    val sortAt: Long,
)

data class TodayPlanCardModel(
    val dateText: String, // "11月19日 · 周三"
    val rows: List<PlanRow>, // 全量行，渲染层按卡片实际高度 take(maxRows)
    val nextText: String?, // "下一项 X · N分钟后" / "明天 X · HH:mm"；无则 null
    val empty: Boolean, // 今天没有安排（rows 为空）
) {
    /** 渲染层裁剪后的隐藏行数。 */
    fun hiddenCount(shown: Int): Int = (rows.size - shown).coerceAtLeast(0)
}

object TodayPlanCardLogic {

    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
    private val dateFmt = DateTimeFormatter.ofPattern("M月d日")
    private val weekdayNames = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    fun build(
        todayIcs: List<IcsEngine.IcsOccurrence>,
        tomorrowIcs: List<IcsEngine.IcsOccurrence>,
        events: List<PlanEvent>,
        tasks: List<PlanTask>,
        reminders: List<PlanReminder>,
        todos: List<PlanTodo>,
        assignments: List<PlanAssignment>,
        nowMillis: Long,
        zone: ZoneId,
    ): TodayPlanCardModel {
        val todayDate = LocalDate.ofInstant(Instant.ofEpochMilli(nowMillis), zone)
        val todayStart = todayDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = todayDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val rows = mutableListOf<PlanRow>()

        // —— 日程：ICS 忙事件（非全天非 transparent）+ 自建日程（含全天）
        val icsRows = todayIcs.filter { isBusy(it) && it.endAt > todayStart && it.startAt < dayEnd }
            .map { o ->
                PlanEvent(o.title, o.location, o.allDay, o.startAt, o.endAt, fromIcs = true)
            }
        (icsRows + events).forEach { e ->
            if (e.allDay) {
                rows += PlanRow(
                    timeText = "全天",
                    type = if (e.fromIcs) PlanType.ICS_EVENT else PlanType.EVENT,
                    title = e.title,
                    subtitle = null,
                    ongoing = false,
                    sortAt = Long.MIN_VALUE + 1,
                )
            } else {
                rows += PlanRow(
                    timeText = "${hhmm(e.startAt, zone)}–${hhmm(e.endAt, zone)}",
                    type = if (e.fromIcs) PlanType.ICS_EVENT else PlanType.EVENT,
                    title = e.title,
                    subtitle = e.location?.takeIf { l -> l.isNotBlank() }?.let { "@$it" },
                    ongoing = e.startAt <= nowMillis && nowMillis < e.endAt,
                    sortAt = e.startAt,
                )
            }
        }

        // —— 截止：未完成 && dueAt < 明日0点（今日到期+已过期）
        tasks.forEach { t ->
            val due = t.dueAt ?: return@forEach
            if (due >= dayEnd) return@forEach
            rows += PlanRow(
                timeText = if (due <= nowMillis) "已过期" else hhmm(due, zone),
                type = PlanType.TASK,
                title = t.title,
                subtitle = null,
                ongoing = false,
                sortAt = due,
            )
        }

        // —— 提醒：待确认（任何日期）+ 今天稍后触发
        reminders.forEach { r ->
            if (r.pending) {
                rows += PlanRow(
                    timeText = "待确认",
                    type = PlanType.REMINDER,
                    title = r.title,
                    subtitle = null,
                    ongoing = false,
                    sortAt = Long.MIN_VALUE + 2, // 无时间组：全天日程之后、待办之前
                )
            } else if (r.slotAt < dayEnd) {
                rows += PlanRow(
                    timeText = hhmm(r.slotAt, zone),
                    type = PlanType.REMINDER,
                    title = r.title,
                    subtitle = null,
                    ongoing = false,
                    sortAt = r.slotAt,
                )
            }
        }

        // —— 待办：有今天触发时刻按时间排；无时刻/时刻已过/窗口常驻 → 排最前
        todos.forEach { t ->
            rows += when {
                t.ongoing -> PlanRow(
                    timeText = "进行中",
                    type = PlanType.TODO,
                    title = t.title,
                    subtitle = null,
                    ongoing = true,
                    sortAt = nowMillis, // 视作「此刻」，排进行中日程附近
                )
                t.fireAt != null && t.fireAt < dayEnd -> PlanRow(
                    timeText = hhmm(t.fireAt, zone),
                    type = PlanType.TODO,
                    title = t.title,
                    subtitle = null,
                    ongoing = false,
                    sortAt = t.fireAt,
                )
                else -> PlanRow(
                    timeText = "—",
                    type = PlanType.TODO,
                    title = t.title,
                    subtitle = null,
                    ongoing = false,
                    sortAt = Long.MIN_VALUE + 3, // 无时间组：待确认之后
                )
            }
        }

        // —— 作业：未完成 && dueAt < 明日0点（今日截止+已过期）
        assignments.forEach { a ->
            if (a.dueAt >= dayEnd) return@forEach
            rows += PlanRow(
                timeText = if (a.dueAt <= nowMillis) "已过期" else hhmm(a.dueAt, zone),
                type = PlanType.ASSIGNMENT,
                title = a.title,
                subtitle = a.course?.takeIf { c -> c.isNotBlank() },
                ongoing = false,
                sortAt = a.dueAt,
            )
        }

        val sorted = rows.sortedWith(
            compareBy({ it.sortAt }, { it.type.ordinal }, { it.title })
        )

        // 「下一项」：今天第一个未来的定时项；没有则补明天第一节 ICS 课
        val nextToday = sorted
            .firstOrNull { it.sortAt > nowMillis && it.sortAt != Long.MIN_VALUE && it.sortAt < dayEnd }
        val nextTomorrow = tomorrowIcs.filter { isBusy(it) }.minByOrNull { it.startAt }
        val nextText = when {
            nextToday != null ->
                "下一项 ${nextToday.title} · ${TimetableCardLogic.formatCountdown(nextToday.sortAt - nowMillis)}"
            nextTomorrow != null ->
                "明天 ${nextTomorrow.title} · ${hhmm(nextTomorrow.startAt, zone)}"
            else -> null
        }

        val weekday = weekdayNames[todayDate.dayOfWeek.value - 1]
        return TodayPlanCardModel(
            dateText = "${dateFmt.format(todayDate)} · $weekday",
            rows = sorted,
            nextText = nextText,
            empty = sorted.isEmpty(),
        )
    }

    /**
     * 下一次需要重渲染的时刻（精确闹钟）：0 点跨天、五类事项今天的边界时刻
     * （日程上/下课、截止/作业到期、提醒触发、待办触发、进行中结束）。
     * 无事项时只剩 0 点。
     */
    fun nextTriggerAt(
        todayIcs: List<IcsEngine.IcsOccurrence>,
        events: List<PlanEvent>,
        tasks: List<PlanTask>,
        reminders: List<PlanReminder>,
        todos: List<PlanTodo>,
        assignments: List<PlanAssignment>,
        nowMillis: Long,
        dayEndMillis: Long,
    ): Long? {
        val candidates = mutableListOf(dayEndMillis)
        todayIcs.filter { isBusy(it) }.forEach {
            if (it.startAt > nowMillis) candidates += it.startAt
            if (it.endAt > nowMillis) candidates += it.endAt
        }
        events.forEach {
            if (it.allDay) return@forEach
            if (it.startAt > nowMillis) candidates += it.startAt
            if (it.endAt > nowMillis) candidates += it.endAt
        }
        tasks.forEach { t -> t.dueAt?.takeIf { it > nowMillis }?.let { candidates += it } }
        reminders.forEach { r -> if (r.slotAt > nowMillis) candidates += r.slotAt }
        todos.forEach { t ->
            t.fireAt?.takeIf { it > nowMillis }?.let { candidates += it }
            // 窗口常驻中：窗口结束撤「进行中」也要重渲染
            if (t.ongoing) t.windowEndAt?.takeIf { it > nowMillis }?.let { candidates += it }
        }
        assignments.forEach { a -> if (a.dueAt > nowMillis) candidates += a.dueAt }
        return candidates.filter { it > nowMillis && it <= dayEndMillis }.minOrNull()
    }

    private fun isBusy(o: IcsEngine.IcsOccurrence): Boolean = !o.allDay && !o.transparent

    private fun hhmm(millis: Long, zone: ZoneId): String =
        timeFmt.format(Instant.ofEpochMilli(millis).atZone(zone))
}
