package com.example.focusreminder.settings.acceptance

/**
 * 验收助手配置：各版本的验收清单与手动触发器（纯数据，便于单测）。
 *
 * - 每发一个版本在这里追加一节；勾选进度按 versionCode 键控（见 AcceptancePrefs），新版本自动重置。
 * - AUTO 项由 AcceptanceStateChecker 按 [CheckItem.autoCheckerId] 实时判定；MANUAL 项人工打勾。
 * - [TriggerDef] 只做声明不实现，触发分发逻辑在 AcceptanceViewModel。
 */
enum class CheckKind { AUTO, MANUAL }

data class CheckItem(
    val id: String,
    val title: String,
    val kind: CheckKind,
    /** kind == AUTO 时必填，对应 AcceptanceStateChecker 中的检查器 id。 */
    val autoCheckerId: String? = null,
    /** 判定标准 / 操作提示，展示在条目下方。 */
    val hint: String? = null,
)

data class TriggerDef(
    val id: String,
    val title: String,
    val description: String,
)

data class VersionChecklist(
    val versionName: String,
    val versionCode: Long,
    val summary: String,
    val items: List<CheckItem>,
    val triggers: List<TriggerDef> = emptyList(),
)

object AcceptanceConfig {

    /** 触发器 id 常量（AcceptanceViewModel 按 id 分发）。 */
    const val TRIGGER_TEST_NOTIFICATION = "test_notification"
    const val TRIGGER_TEST_DRAFT = "test_draft"
    const val TRIGGER_CANVAS_RUN_ONCE = "canvas_run_once"
    const val TRIGGER_CANVAS_FULL_IMPORT = "canvas_full_import"
    const val TRIGGER_STRONG_DEMO = "strong_demo"
    const val TRIGGER_STRONG_TTS = "strong_tts"
    const val TRIGGER_HEALTH_CHECK = "health_check"
    const val TRIGGER_WIDGET_REFRESH = "widget_refresh"

    /** AUTO 检查器 id 常量（与 AcceptanceStateChecker 中的分发对齐）。 */
    const val CHECK_DB = "db_ok"
    const val CHECK_WORKERS = "workers_ok"
    const val CHECK_NEXT_STRONG = "next_strong"

    private val canvasTriggers = listOf(
        TriggerDef(
            id = TRIGGER_CANVAS_RUN_ONCE,
            title = "Canvas 立即测试（单轮）",
            description = "拉取对比一轮、不落库，结果发通知。验证③⑤⑥用它。",
        ),
        TriggerDef(
            id = TRIGGER_CANVAS_FULL_IMPORT,
            title = "Canvas 立即导入（全量）",
            description = "全量导入并入库。验证④用它。",
        ),
        TriggerDef(
            id = TRIGGER_TEST_NOTIFICATION,
            title = "发送测试通知",
            description = "diagnostics 渠道发一条测试通知。",
        ),
    )

    private val allTriggers = canvasTriggers + listOf(
        TriggerDef(
            id = TRIGGER_TEST_DRAFT,
            title = "生成测试草稿",
            description = "合成一条记账通知草稿并落库，验证草稿链路。",
        ),
        TriggerDef(
            id = TRIGGER_STRONG_DEMO,
            title = "强提醒试弹",
            description = "合成一张强提醒大卡立即弹出（不写闹钟，不影响真实提醒）。",
        ),
        TriggerDef(
            id = TRIGGER_STRONG_TTS,
            title = "强提醒 TTS 试播",
            description = "朗读一条强提醒文案，验证 TTS 链路。",
        ),
        TriggerDef(
            id = TRIGGER_HEALTH_CHECK,
            title = "立即健康检查",
            description = "跑一次 HealthCheckReceiver 并发结果通知。",
        ),
        TriggerDef(
            id = TRIGGER_WIDGET_REFRESH,
            title = "刷新桌面小组件",
            description = "手动刷新全部桌面卡，验证组件渲染。",
        ),
    )

    val checklists: List<VersionChecklist> = listOf(
        VersionChecklist(
            versionName = "2.9.15",
            versionCode = 41,
            summary = "Canvas 作业自动导入——装机代验收 ①②⑧⑨⑩ 已过，剩 5 项日常验证",
            items = listOf(
                CheckItem(
                    id = "v41_note_tap",
                    title = "③ 结果通知点击进日历页，划掉后不弹回",
                    kind = CheckKind.MANUAL,
                    hint = "点 Canvas 结果通知应跳日历页；上滑划掉后不应重新弹出。",
                ),
                CheckItem(
                    id = "v41_state_preserve",
                    title = "④ 勾完成 → 下轮「新增 0 · 更新 N」状态保留",
                    kind = CheckKind.MANUAL,
                    hint = "把一条作业勾成完成后点全量导入，下轮结果里它应计入「更新」且不再重复提醒。",
                ),
                CheckItem(
                    id = "v41_flight_once",
                    title = "⑤ 飞行模式连跑 3 轮：失败通知恰一次，恢复后清零",
                    kind = CheckKind.MANUAL,
                    hint = "开飞行模式点 3 次「立即测试」，只应收到 1 条失败通知；恢复网络再跑，失败状态清零。",
                ),
                CheckItem(
                    id = "v41_night_skip",
                    title = "⑥ 23 点后点「立即测试」：夜间窗口跳过",
                    kind = CheckKind.MANUAL,
                    hint = "23:00 后点「立即测试」，logcat 过滤 CanvasAutoImport 应出现 \"night window, skip\"。",
                ),
                CheckItem(
                    id = "v41_reboot_resume",
                    title = "⑦ 手机整机重启后周期任务自动恢复",
                    kind = CheckKind.MANUAL,
                    hint = "重启手机后等下一轮自动拉取照常执行（force-stop 后 WorkManager 不调度，正常启动不受影响）。",
                ),
            ),
            triggers = canvasTriggers,
        ),
        VersionChecklist(
            versionName = "2.9.16",
            versionCode = 42,
            summary = "验收助手自身——首版装机验证",
            items = listOf(
                CheckItem(
                    id = "v16_db_ok",
                    title = "数据库可打开且 user_version = 17",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v16_workers_ok",
                    title = "两个周期任务已注册（Canvas 导入 / 记账日报）",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_WORKERS,
                ),
                CheckItem(
                    id = "v16_next_strong",
                    title = "启用中的强提醒有下次触发时间",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_NEXT_STRONG,
                ),
                CheckItem(
                    id = "v16_selfcheck_pass",
                    title = "覆盖安装后更新自检横幅 PASS",
                    kind = CheckKind.MANUAL,
                    hint = "41 → 42 覆盖安装后打开本页，顶部自检横幅应为 PASS（无标红异常）。",
                ),
                CheckItem(
                    id = "v16_state_match",
                    title = "状态核查与 adb 抽查一致",
                    kind = CheckKind.MANUAL,
                    hint = "抽查渠道列表 / 下一提醒 2~3 项，与 dumpsys notification / dumpsys alarm 对比。",
                ),
                CheckItem(
                    id = "v16_triggers_ok",
                    title = "全部触发器逐个点击，logcat 无崩溃",
                    kind = CheckKind.MANUAL,
                    hint = "触发器各点一次，logcat 过滤 AndroidRuntime 无 FATAL。",
                ),
                CheckItem(
                    id = "v16_progress_persist",
                    title = "清单勾选杀进程重进后保留",
                    kind = CheckKind.MANUAL,
                    hint = "勾 1~2 项 → force-stop → 重进本页，勾选状态应保留。",
                ),
                CheckItem(
                    id = "v16_export_clip",
                    title = "导出：复制到剪贴板内容完整",
                    kind = CheckKind.MANUAL,
                    hint = "点「复制报告」后粘贴核对：自检 / 状态核查 / 验收清单三段齐全。",
                ),
                CheckItem(
                    id = "v16_export_file",
                    title = "导出：存为文件内容完整",
                    kind = CheckKind.MANUAL,
                    hint = "点「存为文件」保存 .md 后打开核对内容一致。",
                ),
            ),
            triggers = allTriggers,
        ),
    )

    /** 当前版本的清单（列表最后一节）。 */
    val current: VersionChecklist get() = checklists.last()

    fun byVersionCode(code: Long): VersionChecklist? =
        checklists.firstOrNull { it.versionCode == code }
}
