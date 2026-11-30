package com.example.focusreminder.core.strongreminder

import android.content.Context

/**
 * 按名称的强提醒规则（v2.9.14 追加）：同名条目（课程/日程/待办/提醒）统一管理
 * 提醒文案/播报文案/提前量；开关与颜色按名批量写实体字段（数据单层，链路不变）。
 *
 * 存储用 SharedPreferences 原生键值（key = "TYPE|名称|字段"），不用 Gson 整包反序列化：
 * 早期 Gson Map 版实测间歇性读取失败（弹/撤交替，根因未深究），原生读取绝对稳定。
 */
object StrongNameRules {
    private const val PREFS = "strong_name_rules"

    /** 提醒文案/播报文案/提前量的按名覆盖（null = 用全局默认）。 */
    data class Overrides(
        val template: String? = null,
        val ttsTemplate: String? = null,
        val leadMinutes: Int? = null
    ) {
        val hasAny: Boolean get() = template != null || ttsTemplate != null || leadMinutes != null
    }

    private fun base(type: String, name: String) = "${type}|${name.trim()}"

    fun get(context: Context, type: String, name: String): Overrides? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val base = base(type, trimmed)
        if (!prefs.contains("$base|exists")) return null
        val lead = prefs.getInt("$base|lead", Int.MIN_VALUE)
        return Overrides(
            template = prefs.getString("$base|template", null),
            ttsTemplate = prefs.getString("$base|tts", null),
            leadMinutes = if (lead == Int.MIN_VALUE) null else lead
        )
    }

    fun put(context: Context, type: String, name: String, overrides: Overrides) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        val base = base(type, trimmed)
        if (overrides.hasAny) {
            prefs.putBoolean("$base|exists", true)
            overrides.template?.let { prefs.putString("$base|template", it) } ?: prefs.remove("$base|template")
            overrides.ttsTemplate?.let { prefs.putString("$base|tts", it) } ?: prefs.remove("$base|tts")
            overrides.leadMinutes?.let { prefs.putInt("$base|lead", it) } ?: prefs.remove("$base|lead")
        } else {
            // 全空 = 清除该名规则，回退全局默认
            prefs.remove("$base|exists").remove("$base|template").remove("$base|tts").remove("$base|lead")
        }
        prefs.apply()
    }

    /** 兼容迁移：旧版 Gson JSON（key="TYPE|名称"）里的 leadMinutes 迁移到原生键（一次性）。 */
    fun migrateFromGsonIfNeeded(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean("migrated_v2", false)) return
        prefs.edit().putBoolean("migrated_v2", true).apply()
        val legacyJson = prefs.getString("rules", null) ?: return
        runCatching {
            val map = com.google.gson.Gson().fromJson(
                legacyJson,
                object : com.google.gson.reflect.TypeToken<Map<String, Overrides>>() {}.type
            ) as? Map<String, Overrides> ?: return
            map.forEach { (key, overrides) ->
                val base = "$key|"
                prefs.edit().apply {
                    putBoolean("${base}exists", true)
                    overrides.template?.let { putString("${base}template", it) }
                    overrides.ttsTemplate?.let { putString("${base}tts", it) }
                    overrides.leadMinutes?.let { putInt("${base}lead", it) }
                }.apply()
            }
            prefs.edit().remove("rules").apply()
        }
    }

    /**
     * 存量课程一次性默认开的旗标（装机升级后首个启动消费一次，返回 true 表示需要刷）：
     * 把全部 ICS 课程 strongReminderEnabled 刷成 1 由调用方执行；之后用户手动关的
     * 保持关（旗标只消费一次）。调用方需在协程内。
     */
    fun consumeCoursesSeed(context: Context): Boolean {
        val prefs = context.getSharedPreferences("strong_reminder", Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_SEED_DONE, false)) return false
        prefs.edit().putBoolean(KEY_SEED_DONE, true).apply()
        return true
    }

    private const val KEY_SEED_DONE = "courses_seeded_v1"
}
