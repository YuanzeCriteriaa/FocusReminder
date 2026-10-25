package com.example.focusreminder

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/**
 * 规则的持久化存储，使用 SharedPreferences（纯 JSON，量小，刚需足够）。
 */
class RuleStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadRules(): MutableList<Rule> {
        val raw = prefs.getString(KEY_RULES, null) ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { Rule.fromJson(arr.getJSONObject(it)) }.toMutableList()
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    fun saveRules(rules: List<Rule>) {
        val arr = JSONArray()
        rules.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_RULES, arr.toString()).apply()
    }

    fun addRule(rule: Rule): List<Rule> {
        val rules = loadRules()
        rules.add(rule)
        saveRules(rules)
        return rules
    }

    fun removeRule(id: Long): List<Rule> {
        val rules = loadRules().filter { it.id != id }
        saveRules(rules)
        return rules
    }

    fun nextId(): Long = (System.currentTimeMillis())

    companion object {
        private const val PREFS_NAME = "focus_reminder_prefs"
        private const val KEY_RULES = "rules"
    }
}
