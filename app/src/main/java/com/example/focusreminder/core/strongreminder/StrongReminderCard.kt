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

    /**
     * 大卡配色（外观定稿）：未选色 = 默认深色磨砂底 + 白字 + 红倒计时（Wakeup 同款）；
     * **课程**未选色 = 天蓝色底（按名管理追加的默认色）；
     * 选色 = 卡底用该色，文字按底色亮度自动黑/白对比保证可读（亮度阈值 0.6）。
     */
    data class CardColors(
        val background: Int,
        val headline: Int,
        val subtitle: Int,
        val status: Int,
        val corner: Int,
        /** 点线文字色。 */
        val dots: Int,
        /** true = 浅色底（分隔线/胶囊切深色变体）。 */
        val light: Boolean
    )

    fun colorsFor(colorHex: String?, type: String = TYPE_SCHEDULE): CardColors {
        if (colorHex.isNullOrBlank()) {
            if (type == TYPE_COURSE) {
                // 天蓝色默认底：亮度 >0.6 → 黑字系保证可读
                return CardColors(
                    background = 0xFF4FC3F7.toInt(),
                    headline = 0xEE000000.toInt(),
                    subtitle = 0x99000000.toInt(),
                    status = 0xFFB71C1C.toInt(),
                    corner = 0x66000000.toInt(),
                    dots = 0x66000000.toInt(),
                    light = true
                )
            }
            return CardColors(
                background = 0xE6202124.toInt(),
                headline = 0xFFFFFFFF.toInt(),
                subtitle = 0xCCFFFFFF.toInt(),
                status = 0xFFFF6B6B.toInt(),
                corner = 0x99FFFFFF.toInt(),
                dots = 0x66FFFFFF.toInt(),
                light = false
            )
        }
        val bg = runCatching {
            android.graphics.Color.parseColor(colorHex)
        }.getOrDefault(0xFF202124.toInt())
        val luminance = luminanceOf(bg)
        return if (luminance > 0.6) {
            CardColors(
                background = bg,
                headline = 0xEE000000.toInt(),
                subtitle = 0x99000000.toInt(),
                status = 0xFFC62828.toInt(),
                corner = 0x66000000.toInt(),
                dots = 0x66000000.toInt(),
                light = true
            )
        } else {
            CardColors(
                background = bg,
                headline = 0xFFFFFFFF.toInt(),
                subtitle = 0xCCFFFFFF.toInt(),
                status = 0xFFFF8A80.toInt(),
                corner = 0x99FFFFFF.toInt(),
                dots = 0x66FFFFFF.toInt(),
                light = false
            )
        }
    }

    /** 相对亮度（WCAG 近似）：0=黑 1=白。 */
    fun luminanceOf(color: Int): Double {
        val r = (color shr 16 and 0xFF) / 255.0
        val g = (color shr 8 and 0xFF) / 255.0
        val b = (color and 0xFF) / 255.0
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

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
