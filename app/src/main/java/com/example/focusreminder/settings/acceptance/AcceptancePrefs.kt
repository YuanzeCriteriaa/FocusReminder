package com.example.focusreminder.settings.acceptance

import android.content.Context

/**
 * 验收助手持久化（v2.9.16）：SharedPreferences，照 CanvasImportConfig 的 object 门面模式。
 * - 清单勾选进度按 versionCode 键控（key = done_<code>_<itemId>），新版本自动从空白开始；
 * - lastSeenVersionCode 供启动自检判定「刚升级」；
 * - 更新自检（smoke）报告与各触发器上次结果文本也存这里，跨进程死亡保留。
 */
object AcceptancePrefs {

    data class SmokeReport(
        val at: Long,
        val passCount: Int,
        val failures: List<String>,
    ) {
        val passed: Boolean get() = failures.isEmpty()

        fun summaryLine(): String =
            if (passed) "PASS（$passCount 项）" else "异常 ${failures.size} 项（通过 $passCount 项）"
    }

    // —— 清单勾选进度 ——

    fun isChecked(context: Context, versionCode: Long, itemId: String): Boolean =
        prefs(context).getBoolean(doneKey(versionCode, itemId), false)

    fun setChecked(context: Context, versionCode: Long, itemId: String, checked: Boolean) {
        prefs(context).edit().putBoolean(doneKey(versionCode, itemId), checked).apply()
    }

    /** 指定版本已勾选的条目 id 集合（导出报告用）。 */
    fun checkedIds(context: Context, versionCode: Long): Set<String> =
        AcceptanceConfig.byVersionCode(versionCode)?.items
            ?.filter { isChecked(context, versionCode, it.id) }
            ?.map { it.id }
            ?.toSet()
            ?: emptySet()

    // —— 已验收节显隐开关（v2.10.0） ——

    /** 「显示已验收版本」开关，默认关（进度满的节隐藏）。 */
    fun showAccepted(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SHOW_ACCEPTED, false)

    fun setShowAccepted(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_ACCEPTED, value).apply()
    }

    // —— 版本指纹（启动自检判定用） ——

    fun lastSeenVersionCode(context: Context): Long =
        prefs(context).getLong(KEY_LAST_SEEN_VERSION, 0L)

    fun markVersionSeen(context: Context, versionCode: Long) {
        prefs(context).edit().putLong(KEY_LAST_SEEN_VERSION, versionCode).apply()
    }

    // —— 更新自检（smoke）报告 ——

    fun smokeReport(context: Context): SmokeReport? {
        val at = prefs(context).getLong(KEY_SMOKE_AT, 0L)
        if (at == 0L) return null
        val failures = prefs(context).getString(KEY_SMOKE_FAILURES, null)
            ?.split("\n")
            ?.filter { it.isNotBlank() }
            ?: emptyList()
        return SmokeReport(
            at = at,
            passCount = prefs(context).getInt(KEY_SMOKE_PASS, 0),
            failures = failures,
        )
    }

    fun saveSmokeReport(context: Context, report: SmokeReport) {
        prefs(context).edit()
            .putLong(KEY_SMOKE_AT, report.at)
            .putInt(KEY_SMOKE_PASS, report.passCount)
            .putString(KEY_SMOKE_FAILURES, report.failures.joinToString("\n"))
            .apply()
    }

    // —— 触发器上次结果（仅展示） ——

    fun triggerResult(context: Context, triggerId: String): String? {
        val at = prefs(context).getLong(triggerAtKey(triggerId), 0L)
        if (at == 0L) return null
        val text = prefs(context).getString(triggerTextKey(triggerId), null) ?: ""
        return "$text · ${AcceptanceStateChecker.clock(at)}"
    }

    fun setTriggerResult(context: Context, triggerId: String, result: String) {
        prefs(context).edit()
            .putLong(triggerAtKey(triggerId), System.currentTimeMillis())
            .putString(triggerTextKey(triggerId), result)
            .apply()
    }

    // —— 一键验收（v2.9.19，仅展示） ——

    fun oneClickResult(context: Context): String? {
        val at = prefs(context).getLong(KEY_ONECLICK_AT, 0L)
        if (at == 0L) return null
        val text = prefs(context).getString(KEY_ONECLICK_SUMMARY, null) ?: ""
        return "$text · ${AcceptanceStateChecker.clock(at)}"
    }

    fun saveOneClickResult(context: Context, summary: String) {
        prefs(context).edit()
            .putLong(KEY_ONECLICK_AT, System.currentTimeMillis())
            .putString(KEY_ONECLICK_SUMMARY, summary)
            .apply()
    }

    private fun doneKey(versionCode: Long, itemId: String) = "done_${versionCode}_$itemId"

    private fun triggerAtKey(triggerId: String) = "${KEY_TRIGGER_PREFIX}at_$triggerId"

    private fun triggerTextKey(triggerId: String) = "${KEY_TRIGGER_PREFIX}text_$triggerId"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private const val PREFS = "acceptance"
    private const val KEY_SHOW_ACCEPTED = "show_accepted"
    private const val KEY_LAST_SEEN_VERSION = "last_seen_version_code"
    private const val KEY_SMOKE_AT = "smoke_at"
    private const val KEY_SMOKE_PASS = "smoke_pass_count"
    private const val KEY_SMOKE_FAILURES = "smoke_failures"
    private const val KEY_TRIGGER_PREFIX = "trigger_"
    private const val KEY_ONECLICK_AT = "oneclick_at"
    private const val KEY_ONECLICK_SUMMARY = "oneclick_summary"
}
