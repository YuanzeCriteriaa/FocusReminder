package com.example.focusreminder.todo.canvas

import android.content.Context
import com.google.gson.Gson

/**
 * 课程作业导入（v2.9.8）配置：从 Canvas LMS REST API 导入作业为独立「作业」模块。
 * baseUrl = Canvas 实例地址（默认西湖大学 canvas.westlake.edu.cn）；
 * token = 用户在 Canvas 网页端「个人设置 → New Access Token」生成的访问令牌。
 * 存储/解释口径照 TimetableFocusLink / QuietHours：SharedPreferences + Gson，单例 object。
 * 手动导入之外，v2.9.15 起支持可选的昼间每小时自动导入（autoEnabled，调度见 CanvasAutoImportScheduler）。
 */
object CanvasImportConfig {

    data class Config(
        val baseUrl: String = DEFAULT_BASE_URL,
        val token: String = "",
        // 旧 JSON 缺该字段时 Gson 反序列化为基本类型默认值 false，存量配置天然兼容
        val autoEnabled: Boolean = false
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

    /** 上次自动导入结果摘要（成功与失败都记）：仅用于设置卡展示。 */
    fun lastAutoSummary(context: Context): String? {
        val at = prefs(context).getLong(KEY_LAST_AUTO_AT, 0L)
        if (at == 0L) return null
        return prefs(context).getString(KEY_LAST_AUTO_SUMMARY, null)
    }

    /** 上次自动导入成功时间：早晨补导判定用（失败不动它）。 */
    fun lastAutoSuccessAt(context: Context): Long =
        prefs(context).getLong(KEY_LAST_AUTO_SUCCESS_AT, 0L)

    /** 自动导入成功：记摘要与成功时间，失败计数清零。 */
    fun markAutoSuccess(context: Context, summary: String) {
        val now = System.currentTimeMillis()
        prefs(context).edit()
            .putLong(KEY_LAST_AUTO_AT, now)
            .putLong(KEY_LAST_AUTO_SUCCESS_AT, now)
            .putString(KEY_LAST_AUTO_SUMMARY, summary)
            .putInt(KEY_AUTO_FAIL_COUNT, 0)
            .apply()
    }

    /** 自动导入失败：累加连续失败计数并记摘要，返回当前计数。成功后由 markAutoSuccess 清零。 */
    fun markAutoFailure(context: Context, reason: String): Int {
        val count = prefs(context).getInt(KEY_AUTO_FAIL_COUNT, 0) + 1
        prefs(context).edit()
            .putLong(KEY_LAST_AUTO_AT, System.currentTimeMillis())
            .putString(KEY_LAST_AUTO_SUMMARY, "失败（连续 $count 次）：$reason")
            .putInt(KEY_AUTO_FAIL_COUNT, count)
            .apply()
        return count
    }

    /** 监听手动/自动导入状态写入，供设置页即时刷新（调用方需持有返回引用并在销毁时注销）。 */
    fun registerStatusListener(
        context: Context,
        onStatusChanged: () -> Unit
    ): android.content.SharedPreferences.OnSharedPreferenceChangeListener {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_LAST_IMPORT_AT || key == KEY_LAST_IMPORT_SUMMARY ||
                key == KEY_LAST_AUTO_AT || key == KEY_LAST_AUTO_SUMMARY
            ) {
                onStatusChanged()
            }
        }
        prefs(context).registerOnSharedPreferenceChangeListener(listener)
        return listener
    }

    fun unregisterStatusListener(
        context: Context,
        listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener
    ) {
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener)
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    const val DEFAULT_BASE_URL = "https://canvas.westlake.edu.cn"

    private const val PREFS = "canvas_import"
    private const val KEY_CONFIG = "config"
    private const val KEY_LAST_IMPORT_AT = "last_import_at"
    private const val KEY_LAST_IMPORT_SUMMARY = "last_import_summary"
    private const val KEY_LAST_AUTO_AT = "last_auto_at"
    private const val KEY_LAST_AUTO_SUCCESS_AT = "last_auto_success_at"
    private const val KEY_LAST_AUTO_SUMMARY = "last_auto_summary"
    private const val KEY_AUTO_FAIL_COUNT = "auto_fail_count"
    private val gson = Gson()
}
