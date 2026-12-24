package com.example.focusreminder.settings.acceptance

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 验收助手状态核查（v2.9.16）：
 * - 数据类描述装机状态快照；[AcceptanceViewModel] 负责 Android 侧采集（PackageManager/
 *   NotificationManager/WorkManager/Room），本文件只做纯判定与纯格式化，便于 JUnit 单测。
 * - AUTO 检查器按 id 分发（[runAutoCheck]）；id 常量在 AcceptanceConfig。
 */
object AcceptanceStateChecker {

    // ===== 状态模型（采集结果快照） =====

    data class PermissionSnapshot(
        val exactAlarm: Boolean,
        val accessibility: Boolean,
        val postNotification: Boolean,
        val listenerEnabled: Boolean,
        val batteryIgnored: Boolean,
    )

    data class ChannelStatus(
        val channelId: String,
        val label: String,
        /** false = 尚未创建：渠道惰性创建，对应功能触发一次后自然出现，不算异常。 */
        val exists: Boolean,
    )

    data class WorkerStatus(
        val name: String,
        /** ENQUEUED/RUNNING/... ；null = 未注册。注意 ColorOS force-stop 后 enqueued ≠ 会执行。 */
        val state: String?,
    )

    data class NextReminderLine(
        val module: String,
        val title: String?,
        val at: Long?,
    )

    data class AcceptanceState(
        val versionName: String,
        val versionCode: Long,
        val dbOpenOk: Boolean,
        val dbVersion: Int?,
        val permissions: PermissionSnapshot,
        val channels: List<ChannelStatus>,
        val workers: List<WorkerStatus>,
        val nextReminders: List<NextReminderLine>,
        /** 启用中的强提醒条数（0 = 未启用，CHECK_NEXT_STRONG 视为通过）。 */
        val strongEnabledCount: Int,
        val nextStrongTriggerAt: Long?,
        /** 数据条数概览（模块名 → 条数）。 */
        val daoCounts: List<Pair<String, Int>>,
    )

    // ===== 渠道期望静态表（16 个，id 抓自各创建点常量） =====

    /** id → 展示名。ViewModel 采集实际渠道后逐条比对，公开供单测核对完整性。 */
    val channelExpectations: List<Pair<String, String>> = listOf(
        "focus_alert" to "时账监控提醒",
        "assignment_persistent" to "作业常驻汇总",
        "assignment_due" to "作业截止",
        "daily_summary" to "记账日报",
        "calendar_reminder" to "日程提醒",
        "reminder_alert" to "定时提醒",
        "task_due" to "截止提醒",
        "canvas_auto_import" to "Canvas 导入结果",
        "timetable_focus" to "课表联动监控",
        "strong_reminder" to "强提醒大卡",
        "strong_tts" to "强提醒播报",
        "monitor_health" to "监控健康检查",
        "book_draft" to "记账草稿",
        "todo_normal" to "待办普通",
        "todo_strong" to "待办强提醒",
        "diagnostics" to "诊断与测试",
        "focus_timer_ongoing" to "专注计时常驻",
        "focus_timer_done" to "专注到点提醒",
    )

    /** 期望 DB user_version（FocusBookDatabase 当前 schema 版本）。 */
    const val EXPECTED_DB_VERSION = 22

    // ===== AUTO 检查器 =====

    enum class AutoResult { PASS, FAIL, UNKNOWN }

    data class AutoCheckResult(
        val id: String,
        val result: AutoResult,
        val detail: String,
    )

    fun runAutoCheck(checkerId: String?, state: AcceptanceState): AutoCheckResult {
        if (checkerId == null) {
            return AutoCheckResult("", AutoResult.UNKNOWN, "未指定检查器")
        }
        return when (checkerId) {
            AcceptanceConfig.CHECK_DB -> when {
                !state.dbOpenOk || state.dbVersion == null ->
                    AutoCheckResult(checkerId, AutoResult.FAIL, "数据库打不开")
                state.dbVersion == EXPECTED_DB_VERSION ->
                    AutoCheckResult(checkerId, AutoResult.PASS, "user_version=$EXPECTED_DB_VERSION")
                else -> AutoCheckResult(
                    checkerId, AutoResult.FAIL,
                    "user_version=${state.dbVersion}，期望 $EXPECTED_DB_VERSION"
                )
            }

            AcceptanceConfig.CHECK_WORKERS -> {
                val missing = state.workers.filter { it.state == null }.map { it.name }
                if (state.workers.isEmpty()) {
                    AutoCheckResult(checkerId, AutoResult.FAIL, "未查询到周期任务")
                } else if (missing.isEmpty()) {
                    AutoCheckResult(
                        checkerId, AutoResult.PASS,
                        state.workers.joinToString(" / ") { "${it.name}·${it.state}" }
                    )
                } else {
                    AutoCheckResult(checkerId, AutoResult.FAIL, "未注册：${missing.joinToString()}")
                }
            }

            AcceptanceConfig.CHECK_NEXT_STRONG -> when {
                state.strongEnabledCount == 0 ->
                    AutoCheckResult(checkerId, AutoResult.PASS, "未启用强提醒，跳过")
                state.nextStrongTriggerAt != null ->
                    AutoCheckResult(checkerId, AutoResult.PASS, "下次触发 ${clock(state.nextStrongTriggerAt)}")
                else ->
                    AutoCheckResult(checkerId, AutoResult.FAIL, "有 ${state.strongEnabledCount} 条启用但无下次触发时间")
            }

            else -> AutoCheckResult(checkerId, AutoResult.UNKNOWN, "未知检查器 id")
        }
    }

    // ===== 更新自检（smoke）结果合并 =====

    /**
     * checks：每项 = (检查名, 失败原因或 null)。null 即通过。
     * 合并为 SmokeReport 存 AcceptancePrefs，页面横幅与导出报告共用。
     */
    fun mergeSmokeResults(checks: List<Pair<String, String?>>, now: Long): AcceptancePrefs.SmokeReport {
        val failures = checks.mapNotNull { (name, err) -> err?.let { "$name：$it" } }
        return AcceptancePrefs.SmokeReport(
            at = now,
            passCount = checks.size - failures.size,
            failures = failures,
        )
    }

    /** lastSeenVersionCode 与当前不同即视为「需要跑自检」（首装 lastSeen=0 也覆盖）。 */
    fun needsSelfCheck(lastSeenVersionCode: Long, currentVersionCode: Long): Boolean =
        lastSeenVersionCode != currentVersionCode

    // ===== Markdown 报告（纯函数） =====

    private val timeFmt = DateTimeFormatter.ofPattern("MM-dd HH:mm")
    private val fullFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun clock(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(millis).atZone(zone).format(timeFmt)

    fun full(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(millis).atZone(zone).format(fullFmt)

    /**
     * 生成整份验收报告（复制/存文件共用）。
     * checkedByCode：versionCode → 已勾选条目 id 集；triggerResults：triggerId → 上次结果行。
     */
    fun buildReport(
        state: AcceptanceState,
        smoke: AcceptancePrefs.SmokeReport?,
        checkedByCode: Map<Long, Set<String>>,
        triggerResults: Map<String, String>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = buildString {
        appendLine("# 时账验收报告")
        appendLine()
        appendLine("- 生成时间：${full(now, zone)}")
        appendLine("- 版本：${state.versionName} (${state.versionCode})")
        val dbLine = when {
            !state.dbOpenOk -> "打不开 ❌"
            state.dbVersion == EXPECTED_DB_VERSION -> "v$EXPECTED_DB_VERSION ✅"
            else -> "v${state.dbVersion}（期望 $EXPECTED_DB_VERSION）❌"
        }
        appendLine("- 数据库：$dbLine")
        appendLine()
        appendLine("## 更新自检")
        if (smoke == null) {
            appendLine("未运行")
        } else {
            appendLine("${smoke.summaryLine()} · ${clock(smoke.at, zone)}")
            smoke.failures.forEach { appendLine("- ❌ $it") }
        }
        appendLine()
        appendLine("## 状态核查")
        appendLine("### 权限")
        with(state.permissions) {
            appendLine("- 精确闹钟：${mark(exactAlarm)}")
            appendLine("- 无障碍监控：${mark(accessibility)}")
            appendLine("- 通知权限：${mark(postNotification)}")
            appendLine("- 通知使用权：${mark(listenerEnabled)}")
            appendLine("- 电池优化豁免：${mark(batteryIgnored)}")
        }
        appendLine()
        val created = state.channels.count { it.exists }
        appendLine("### 渠道（已创建 $created/${state.channels.size}）")
        state.channels.forEach {
            appendLine("- ${it.channelId}（${it.label}）：${if (it.exists) "✅" else "⏳ 未创建（触发后出现）"}")
        }
        appendLine()
        appendLine("### 周期任务")
        state.workers.forEach {
            appendLine("- ${it.name}：${it.state ?: "未注册"}")
        }
        appendLine()
        appendLine("### 下一个提醒（查库近似；OPPO 闹钟对齐约 ±40 分钟）")
        if (state.nextReminders.isEmpty()) {
            appendLine("- 无")
        } else {
            state.nextReminders.forEach { line ->
                val whenText = line.at?.let { clock(it, zone) + " · " } ?: ""
                val titleText = line.title?.let { "$it · " } ?: ""
                appendLine("- ${line.module}：$titleText$whenText")
            }
        }
        appendLine()
        appendLine("### 数据条数")
        appendLine(state.daoCounts.joinToString(" / ") { "${it.first} ${it.second}" })
        appendLine()
        appendLine("## 触发器上次结果")
        if (triggerResults.isEmpty()) {
            appendLine("无")
        } else {
            triggerResults.forEach { (id, line) ->
                val title = AcceptanceConfig.current.triggers.firstOrNull { it.id == id }?.title ?: id
                appendLine("- $title：$line")
            }
        }
        appendLine()
        appendLine("## 验收清单")
        AcceptanceConfig.checklists.forEach { checklist ->
            val checked = checkedByCode[checklist.versionCode] ?: emptySet()
            val autoDone = checklist.items.count { it.kind == CheckKind.AUTO }
            appendLine()
            appendLine("### ${checklist.versionName}（${checklist.versionCode}）${checklist.summary}")
            appendLine("进度 ${checked.size + autoDone}/${checklist.items.size}（AUTO 项按当前状态计）")
            checklist.items.forEach { item ->
                when (item.kind) {
                    CheckKind.MANUAL -> {
                        val box = if (item.id in checked) "x" else " "
                        appendLine("- [$box] ${item.title}")
                    }
                    CheckKind.AUTO -> {
                        val r = runAutoCheck(item.autoCheckerId, state)
                        val mark = when (r.result) {
                            AutoResult.PASS -> "x"
                            AutoResult.FAIL -> " "
                            AutoResult.UNKNOWN -> " "
                        }
                        appendLine("- [$mark] ${item.title}（${r.detail}）")
                    }
                }
            }
        }
    }.trimEnd() + "\n"

    private fun mark(ok: Boolean) = if (ok) "✅" else "❌"
}
