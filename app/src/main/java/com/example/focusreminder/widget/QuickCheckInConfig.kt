package com.example.focusreminder.widget

import android.content.Context
import android.content.SharedPreferences

/**
 * B 快捷打卡卡配置（设置页「桌面小组件」卡编辑）。
 * 存 SharedPreferences（与 DailySummaryConfig 同模式，不进 DB/备份）：
 * - 专注预设 id：空串 = 跟随当前激活预设，不主动切换
 * - 快捷分类 id 列表：按配置顺序展示，最多 4 个（点击直达记一笔弹窗预填分类）
 */
object QuickCheckInConfig {

    const val MAX_CATEGORIES = 4

    private const val PREFS_NAME = "widget_quick_check_in"
    private const val KEY_PRESET_ID = "focus_preset_id"
    private const val KEY_CATEGORY_IDS = "category_ids"

    data class Config(
        val presetId: String,
        val categoryIds: List<Long>
    )

    fun load(context: Context): Config {
        val prefs = prefs(context)
        val ids = prefs.getString(KEY_CATEGORY_IDS, "").orEmpty()
            .split(',')
            .mapNotNull { it.trim().toLongOrNull() }
        return Config(
            presetId = prefs.getString(KEY_PRESET_ID, "").orEmpty(),
            categoryIds = ids.take(MAX_CATEGORIES)
        )
    }

    fun savePresetId(context: Context, presetId: String) {
        prefs(context).edit().putString(KEY_PRESET_ID, presetId).apply()
    }

    fun saveCategoryIds(context: Context, ids: List<Long>) {
        prefs(context).edit()
            .putString(KEY_CATEGORY_IDS, ids.take(MAX_CATEGORIES).joinToString(","))
            .apply()
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
