package com.example.focusreminder.core.strongreminder

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * 按名称的强提醒规则（v2.9.14 追加）：同名条目（课程/日程/待办/提醒）统一管理
 * 提醒文案/播报文案/提前量；开关与颜色按名批量写实体字段（数据单层，链路不变）。
 * key = "TYPE|名称"；值只存与全局默认不同的覆盖项（null = 用全局默认）。
 */
object StrongNameRules {
    private const val PREFS = "strong_name_rules"
    private const val KEY_RULES = "rules"
    private val gson = Gson()

    /** 提醒文案/播报文案/提前量的按名覆盖。 */
    data class Overrides(
        /** 提醒文案模板（{标题}{教室}{分钟}），null = 用全局该类型模板。 */
        val template: String? = null,
        /** 播报内容模板，null = 读当次卡片文案。 */
        val ttsTemplate: String? = null,
        /** 提前量（分钟），仅课程/日程生效（无提醒时刻的条目用），null = 用全局提前量。 */
        val leadMinutes: Int? = null
    ) {
        val hasAny: Boolean get() = template != null || ttsTemplate != null || leadMinutes != null
    }

    private fun key(type: String, name: String) = "$type|${name.trim()}"

    fun get(context: Context, type: String, name: String): Overrides? {
        val name = name.trim()
        if (name.isEmpty()) return null
        return all(context)[key(type, name)]
    }

    fun put(context: Context, type: String, name: String, overrides: Overrides) {
        val rules = all(context).toMutableMap()
        val k = key(type, name)
        if (overrides.hasAny) rules[k] = overrides else rules.remove(k)
        save(context, rules)
    }

    fun all(context: Context): Map<String, Overrides> {
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_RULES, null) ?: return emptyMap()
        return runCatching {
            val type = object : TypeToken<Map<String, Overrides>>() {}.type
            gson.fromJson<Map<String, Overrides>>(json, type) ?: emptyMap()
        }.getOrDefault(emptyMap())
    }

    private fun save(context: Context, rules: Map<String, Overrides>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_RULES, gson.toJson(rules))
            .apply()
    }

    private fun <T> Result<T>.getOrDefault(default: T): T =
        fold({ it }, { default })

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
