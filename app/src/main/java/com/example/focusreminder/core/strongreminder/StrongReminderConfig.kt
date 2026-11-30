package com.example.focusreminder.core.strongreminder

import android.content.Context
import com.google.gson.Gson

/**
 * 强提醒（v2.9.14）全局设置：SharedPreferences + Gson 单例模式（同 TimetableFocusLink）。
 * 总开关一键全停（通知+TTS），条目上的开关/颜色保留不动，重开即恢复。
 */
object StrongReminderConfig {
    private const val PREFS = "strong_reminder"
    private const val KEY_CONFIG = "config"
    private val gson = Gson()

    data class Config(
        /** 强提醒总开关：false 时四类条目的强提醒全部不弹不播。 */
        val masterEnabled: Boolean = true,
        /** 提前量（分钟）：无自身提醒时刻的条目（ICS 课程、未设提醒的日程/待办）用，默认 1 分钟。 */
        val leadMinutes: Int = 1,
        val templateCourse: String = DEFAULT_COURSE,
        val templateSchedule: String = DEFAULT_SCHEDULE,
        val templateTodo: String = DEFAULT_TODO,
        val templateReminder: String = DEFAULT_REMINDER,
        /** 语音播报总开关，默认开。 */
        val ttsEnabled: Boolean = true,
        /** 免打扰时段播报，默认关（免扰里只弹不播，想听再开）。 */
        val ttsWhenDnd: Boolean = false,
        /** 播报内容模板，空 = 读当次卡片文案。占位符同文案模板。 */
        val ttsTemplate: String = ""
    ) {
        companion object {
            const val DEFAULT_COURSE = "{分钟}分钟后上课"
            const val DEFAULT_SCHEDULE = "{分钟}分钟后日程开始"
            const val DEFAULT_TODO = "{分钟}分钟后到待办时间"
            const val DEFAULT_REMINDER = "提醒时间到"
        }

        fun templateFor(type: String): String = when (type) {
            StrongReminderCard.TYPE_COURSE -> templateCourse
            StrongReminderCard.TYPE_SCHEDULE -> templateSchedule
            StrongReminderCard.TYPE_TODO -> templateTodo
            else -> templateReminder
        }
    }

    /** 预设色板（逐条卡片底色可选）；硬编码 hex——主题是 dynamicColor，取 MaterialTheme 会随壁纸漂移。 */
    val PALETTE: List<String> = listOf(
        "#E5484D", // 红
        "#F76B15", // 橙
        "#FFB224", // 黄
        "#46A758", // 绿
        "#00B4C8", // 青
        "#3E63DD", // 蓝
        "#8E4EC6", // 紫
        "#E93D82"  // 粉
    )

    fun load(context: Context): Config {
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_CONFIG, null) ?: return Config()
        return runCatching { gson.fromJson(json, Config::class.java) }.getOrNull() ?: Config()
    }

    fun save(context: Context, config: Config) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_CONFIG, gson.toJson(config))
            .apply()
    }
}
