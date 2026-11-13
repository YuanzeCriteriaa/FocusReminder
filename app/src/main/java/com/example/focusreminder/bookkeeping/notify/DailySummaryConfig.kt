package com.example.focusreminder.bookkeeping.notify

import android.content.Context
import com.google.gson.Gson

/**
 * 每日记账汇总提醒的配置：开关 + 每日触发时间（当日分钟数）。
 * 存 SharedPreferences，由 DailySummaryScheduler 按此调度。
 */
object DailySummaryConfig {

    data class Config(
        val enabled: Boolean = true,
        val minuteOfDay: Int = 21 * 60 + 30
    ) {
        fun effective(): Config = copy(minuteOfDay = minuteOfDay.coerceIn(0, 24 * 60 - 1))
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

    private const val PREFS = "daily_summary_config"
    private const val KEY = "config"
    private val gson = Gson()
}
