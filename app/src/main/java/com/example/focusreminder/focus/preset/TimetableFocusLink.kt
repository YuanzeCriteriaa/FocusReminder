package com.example.focusreminder.focus.preset

import android.content.Context
import com.google.gson.Gson

/**
 * 课表联动专注（v2.9.7）配置：按 ICS 课表自动开启「上课模式」专注。
 * enabled = 总开关（默认关）；presetId = 从现有预设中选一个作为上课模式；
 * leadMinutes = 提前开启分钟数（0–10，默认 5）。
 * 存储/解释口径照 QuietHours：SharedPreferences + Gson，单例 object。
 */
object TimetableFocusLink {

    data class Config(
        val enabled: Boolean = false,
        val presetId: String = "",
        val leadMinutes: Int = 5
    ) {
        fun effective(): Config = copy(
            presetId = presetId.trim(),
            leadMinutes = leadMinutes.coerceIn(MIN_LEAD_MINUTES, MAX_LEAD_MINUTES)
        )

        val configured: Boolean get() = enabled && presetId.isNotBlank()
    }

    fun load(context: Context): Config {
        val prefs = prefs(context)
        val raw = prefs.getString(KEY_CONFIG, null) ?: return Config()
        return runCatching { gson.fromJson(raw, Config::class.java) }
            .getOrNull()?.effective() ?: Config()
    }

    fun save(context: Context, config: Config) {
        prefs(context).edit().putString(KEY_CONFIG, gson.toJson(config.effective())).apply()
    }

    /**
     * 课表驱动会话的进行中标记：区分「上课模式因课表自动开启」与用户手动切到
     * 同一预设。下课/关闭联动时据此决定是否切回默认预设（下课不恢复手动会话）。
     */
    fun markSessionActive(context: Context, active: Boolean) {
        prefs(context).edit().putBoolean(KEY_SESSION_ACTIVE, active).apply()
    }

    fun isSessionActive(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SESSION_ACTIVE, false)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    const val MIN_LEAD_MINUTES = 0
    const val MAX_LEAD_MINUTES = 10

    private const val PREFS = "timetable_focus_link"
    private const val KEY_CONFIG = "config"
    private const val KEY_SESSION_ACTIVE = "session_active"
    private val gson = Gson()
}
