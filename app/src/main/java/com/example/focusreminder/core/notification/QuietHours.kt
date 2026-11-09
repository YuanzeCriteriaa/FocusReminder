package com.example.focusreminder.core.notification

import android.content.Context
import com.google.gson.Gson
import java.time.Instant
import java.time.ZoneId

/**
 * 全局免扰时段：时段内到点的提醒类通知顺延到时段结束再发。
 * startMinutes/endMinutes 为当日分钟数（0–1440）；start == end 视为未配置。
 * 跨夜窗口（如 23:00–07:00，start > end）按"到次日 end"计算。
 * 分钟数按设备本地时区解释，不受纪元分钟数（UTC）影响。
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

    /** 纯计算：atMillis 是否落在免扰窗口内（按 zone 的本地时间）。 */
    fun inQuiet(
        config: Config,
        atMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (!config.enabled) return false
        val c = config.effective()
        if (c.startMinutes == c.endMinutes) return false
        val local = Instant.ofEpochMilli(atMillis).atZone(zone).toLocalTime()
        val minuteOfDay = local.hour * 60 + local.minute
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
    fun adjustFireAt(
        config: Config,
        atMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long {
        if (!inQuiet(config, atMillis, zone)) return atMillis
        val c = config.effective()
        val current = Instant.ofEpochMilli(atMillis).atZone(zone)
        val end = if (c.endMinutes == 0 || c.endMinutes == 1440) {
            // 窗口在午夜结束：取次日 00:00（含 24:00 写法）。
            current.toLocalDate().plusDays(1).atStartOfDay(zone)
        } else {
            val sameDay = current.toLocalDate()
                .atTime(c.endMinutes / 60, c.endMinutes % 60)
                .atZone(zone)
            if (sameDay.isAfter(current)) sameDay else sameDay.plusDays(1)
        }
        return end.toInstant().toEpochMilli()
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
