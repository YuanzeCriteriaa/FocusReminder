package com.example.focusreminder.todo.canvas

import android.content.Context
import com.google.gson.Gson

/**
 * 课程作业导入（v2.9.8）配置：从 Canvas LMS REST API 手动导入作业为代办。
 * baseUrl = Canvas 实例地址（默认西湖大学 canvas.westlake.edu.cn）；
 * token = 用户在 Canvas 网页端「个人设置 → New Access Token」生成的访问令牌；
 * notifyStrong = 导入的作业代办是否用强提醒（常驻通知），默认强。
 * 存储/解释口径照 TimetableFocusLink / QuietHours：SharedPreferences + Gson，单例 object。
 * 仅在手动点「导入作业」时联网，无后台自动同步。
 */
object CanvasImportConfig {

    data class Config(
        val baseUrl: String = DEFAULT_BASE_URL,
        val token: String = "",
        val notifyStrong: Boolean = true
    ) {
        fun effective(): Config = copy(
            baseUrl = baseUrl.trim().trimEnd('/'),
            token = token.trim()
        )

        val configured: Boolean get() = effective().token.isNotBlank()
    }

    fun load(context: Context): Config {
        val raw = prefs(context).getString(KEY_CONFIG, null) ?: return Config()
        return runCatching { gson.fromJson(raw, Config::class.java) }
            .getOrNull()?.effective() ?: Config()
    }

    fun save(context: Context, config: Config) {
        prefs(context).edit().putString(KEY_CONFIG, gson.toJson(config.effective())).apply()
    }

    /** 上次导入时间/结果摘要：仅用于设置卡展示。 */
    fun lastImportLabel(context: Context): String? {
        val at = prefs(context).getLong(KEY_LAST_IMPORT_AT, 0L)
        if (at == 0L) return null
        val summary = prefs(context).getString(KEY_LAST_IMPORT_SUMMARY, null) ?: ""
        return summary
    }

    fun markImported(context: Context, summary: String) {
        prefs(context).edit()
            .putLong(KEY_LAST_IMPORT_AT, System.currentTimeMillis())
            .putString(KEY_LAST_IMPORT_SUMMARY, summary)
            .apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    const val DEFAULT_BASE_URL = "https://canvas.westlake.edu.cn"

    private const val PREFS = "canvas_import"
    private const val KEY_CONFIG = "config"
    private const val KEY_LAST_IMPORT_AT = "last_import_at"
    private const val KEY_LAST_IMPORT_SUMMARY = "last_import_summary"
    private val gson = Gson()
}
