package com.example.focusreminder.core.strongreminder

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 强提醒大卡展示模型（v2.9.14）。step① 由系统富样式渲染，step② 由 RemoteViews 大窗格渲染。
 * 文案计算全部为纯函数（无 Android 依赖），可单测。
 */
data class StrongCardSpec(
    val type: String,
    val typeCode: Int,
    val itemId: Long,
    /** 同一条目的实例键：课程/日程/待办 = startAt，提醒 = scheduledAt。 */
    val occurrenceKey: Long,
    /** 第一行大字：课程/日程 =「HH:mm–HH:mm · 教室」（全天 →「全天」），待办/提醒 = 条目标题。 */
    val headline: String,
    /** 第二行：课程/日程 = 条目名称，待办/提醒 = 时间小字。 */
    val subtitle: String,
    /** 强调行：倒计时（默认红）/「正在上课」/模板文案。 */
    val statusLine: String,
    /** 右下角小字：免扰中 =「免打扰已开启」，否则时间段/时刻。 */
    val cornerText: String,
    /** 逐条底色（#RRGGBB），null = 默认深色磨砂底。 */
    val colorHex: String?,
    /** 点卡跳转（EXTRA_ROUTE）。 */
    val route: String,
    /** 课程卡「开专注」按钮。 */
    val showFocusButton: Boolean,
    /** 待办/提醒卡「✓ 完成」按钮。 */
    val showDoneButton: Boolean,
    /** 播报文本，空 = 不播。 */
    val ttsText: String,
    /** true = 静默更新（同卡换文案），不响铃不播报。 */
    val silent: Boolean
)

object StrongReminderCard {
    const val TYPE_COURSE = "COURSE"
    const val TYPE_SCHEDULE = "SCHEDULE"
    const val TYPE_TODO = "TODO"
    const val TYPE_REMINDER = "REMINDER"

    /** 免扰时右下角固定文案（Wakeup 同款）。 */
    const val CORNER_DND = "免打扰已开启"

    fun typeCode(type: String): Int = when (type) {
        TYPE_COURSE -> 1
        TYPE_SCHEDULE -> 2
        TYPE_TODO -> 3
        TYPE_REMINDER -> 4
        else -> 9
    }

    /** 模板渲染：{标题}{教室}{分钟}；分钟为 null 时 {分钟} 替换为空串。 */
    fun renderTemplate(template: String, title: String, room: String?, minutes: Long?): String =
        template
            .replace("{标题}", title)
            .replace("{教室}", room?.takeIf { it.isNotBlank() } ?: "")
            .replace("{分钟}", minutes?.let { minutesPhrase(it) } ?: "")

    /** {分钟} 占位符的渲染值：纯数字（单位由模板文案自带），如「1」「15」。 */
    fun minutesPhrase(minutes: Long): String = minutes.coerceAtLeast(0L).toString()

    /** 剩余分钟（向上取整），已到点返回 0。 */
    fun minutesUntil(startAt: Long, nowMillis: Long): Long =
        ((startAt - nowMillis + 59_999L) / 60_000L).coerceAtLeast(0L)

    private val TIME_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

    fun formatTime(epochMillis: Long, zone: ZoneId): String =
        TIME_FORMAT.format(Instant.ofEpochMilli(epochMillis).atZone(zone))

    fun formatRange(startAt: Long, endAt: Long, zone: ZoneId): String =
        "${formatTime(startAt, zone)}–${formatTime(endAt, zone)}"

    /**
     * 标题行（第一行大字），按类型映射（外观第四轮定稿）：
     * 课程/日程 =「时间段 + 教室（有则显示）」，无起止（全天）显示「全天」；待办/提醒 = 条目标题。
     */
    fun headlineFor(
        type: String,
        title: String,
        room: String?,
        startAt: Long,
        endAt: Long?,
        allDay: Boolean,
        zone: ZoneId
    ): String = when (type) {
        TYPE_COURSE, TYPE_SCHEDULE -> {
            val range = when {
                allDay -> "全天"
                endAt != null -> formatRange(startAt, endAt, zone)
                else -> formatTime(startAt, zone)
            }
            listOf(range, room?.takeIf { it.isNotBlank() })
                .filterNotNull()
                .joinToString("  ")
        }
        else -> title.ifBlank { "未命名" }
    }

    /** 第二行：课程/日程 = 条目名称；待办/提醒 = 时间。 */
    fun subtitleFor(
        type: String,
        title: String,
        timeText: String?
    ): String = when (type) {
        TYPE_COURSE, TYPE_SCHEDULE -> title.ifBlank { "未命名" }
        else -> timeText ?: ""
    }

    /**
     * 强调行：到点前 = 模板渲染（剩余 ≤0 时整体换「即将开始」）；进行中 =「正在上课 · 时间段」
     * （课程/日程，上课中换文案不变色）；提醒 = 自身模板。
     */
    fun statusLineFor(
        type: String,
        template: String,
        title: String,
        room: String?,
        startAt: Long,
        endAt: Long?,
        allDay: Boolean,
        zone: ZoneId,
        nowMillis: Long
    ): String {
        val ongoing = nowMillis >= startAt && (endAt == null || nowMillis < endAt)
        return if (ongoing) {
            when (type) {
                TYPE_COURSE, TYPE_SCHEDULE -> {
                    val range = if (allDay) "全天" else formatTime(startAt, zone) +
                        (endAt?.let { "–${formatTime(it, zone)}" } ?: "")
                    "正在上课 · $range"
                }
                TYPE_TODO -> "到待办时间"
                else -> renderTemplate(template, title, room, 0L)
            }
        } else {
            val minutes = minutesUntil(startAt, nowMillis)
            if (minutes <= 0L) "即将开始"
            else renderTemplate(template, title, room, minutes)
        }
    }
}
