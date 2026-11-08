package com.example.focusreminder.core.notification

import android.content.Context
import com.google.gson.Gson

/**
 * 全局免扰时段：时段内到点的提醒类通知顺延到时段结束再发。
 * startMinutes/endMinutes 为当日分钟数（0–1440）；start == end 视为未配置。
 * 跨夜窗口（如 23:00–07:00，start > end）按"到次日 end"计算。
 */
object QuietHours {

    data class Config(
        val enabled: Boolean = false,
        val startMinutes: Int = 23 * 60,
        val endMinutes: Int = 7 * 60
    ) {
        fun effective(): Config = copy(
            startMinutes = startMinutes.coerceIn(0, 1440),
            endMinutes = endMinutes.coerceIn(0, 1440)
        )
    }

    /** 纯计算：atMillis 是否落在免扰窗口内。 */
    fun inQuiet(config: Config, atMillis: Long): Boolean {
        if (!config.enabled) return false
        val c = config.effective()
        if (c.startMinutes == c.endMinutes) return false
        val minuteOfDay = (atMillis / 60_000L).mod(1440L).toInt()
        return if (c.startMinutes < c.endMinutes) {
            minuteOfDay in c.startMinutes until c.endMinutes
        } else {
            minuteOfDay >= c.startMinutes || minuteOfDay < c.endMinutes
        }
    }

    /**
     * 纯计算：若 atMillis 在免扰窗口内，返回窗口结束时刻（顺延目标）；
     * 不在窗口内则原样返回。
     */
    fun adjustFireAt(config: Config, atMillis: Long): Long {
        if (!inQuiet(config, atMillis)) return atMillis
        val c = config.effective()
        val dayStart = atMillis - (atMillis / 60_000L).mod(1440L) * 60_000L
        val endOffset = if (c.endMinutes == 0) 1440L else c.endMinutes.toLong()
        var end = dayStart + endOffset * 60_000L
        // 跨夜窗口且当前在"次日早段"时，窗口结束在今天（dayStart + end）之前已过，应取今天。
        if (end <= atMillis) end += 24 * 60 * 60_000L
        return end
    }

    fun load(context: Context): Config {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY, null) ?: return Config()
        return runCatching { gson.fromJson(raw, Config::class.java) }
            .getOrNull()?.effective() ?: Config()
    }

    fun save(context: Context, config: Config) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY, gson.toJson(config.effective())).apply()
    }

    private const val PREFS = "quiet_hours"
    private const val KEY = "config"
    private val gson = Gson()
}
