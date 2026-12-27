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
    /** true = 无打扰，可进「一键验收」批跑（v2.9.19）；强提醒试弹/TTS 等感官打扰类保持 false。 */
    val oneClickSafe: Boolean = false,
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
            oneClickSafe = true,
        ),
        TriggerDef(
            id = TRIGGER_CANVAS_FULL_IMPORT,
            title = "Canvas 立即导入（全量）",
            description = "全量导入并入库。验证④用它。",
            oneClickSafe = true,
        ),
        TriggerDef(
            id = TRIGGER_TEST_NOTIFICATION,
            title = "发送测试通知",
            description = "diagnostics 渠道发一条测试通知。",
            oneClickSafe = true,
        ),
    )

    private val allTriggers = canvasTriggers + listOf(
        TriggerDef(
            id = TRIGGER_TEST_DRAFT,
            title = "生成测试草稿",
            description = "合成一条记账通知草稿并落库，验证草稿链路。",
            oneClickSafe = true,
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
            oneClickSafe = true,
        ),
        TriggerDef(
            id = TRIGGER_WIDGET_REFRESH,
            title = "刷新桌面小组件",
            description = "手动刷新全部桌面卡，验证组件渲染。",
            oneClickSafe = true,
        ),
    )

    /** 一键验收批跑清单（v2.9.19）：按声明顺序取安全项；强提醒试弹/TTS 不在其中，仍走手动。 */
    val oneClickTriggerIds: List<String> =
        allTriggers.filter { it.oneClickSafe }.map { it.id }

    val checklists: List<VersionChecklist> = listOf(
        VersionChecklist(
            versionName = "2.9.15",
            versionCode = 41,
            summary = "Canvas 作业自动导入",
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
            summary = "验收助手首版",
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
        VersionChecklist(
            versionName = "2.9.17",
            versionCode = 43,
            summary = "记账附件",
            items = listOf(
                CheckItem(
                    id = "v17_db_ok",
                    title = "数据库可打开且 user_version = 18",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v17_migrate_existing",
                    title = "覆盖安装后旧流水数据完整（v17→v18 迁移）",
                    kind = CheckKind.MANUAL,
                    hint = "42 → 43 覆盖安装后打开记账页，旧流水/预算数量不变，无崩溃。",
                ),
                CheckItem(
                    id = "v17_camera",
                    title = "记一笔：拍照添加图片并出现在附件条",
                    kind = CheckKind.MANUAL,
                    hint = "首次拍照应弹相机权限；拍完缩略图出现在备注下方（图片已按长边压缩）。",
                ),
                CheckItem(
                    id = "v17_gallery_image",
                    title = "记一笔：相册选图片添加",
                    kind = CheckKind.MANUAL,
                    hint = "保存后列表行金额前出现 🖼×N 角标。",
                ),
                CheckItem(
                    id = "v17_gallery_video",
                    title = "记一笔：相册选视频添加并保存",
                    kind = CheckKind.MANUAL,
                    hint = "缩略图带播放角标；保存后列表角标计数正确。",
                ),
                CheckItem(
                    id = "v17_limit9",
                    title = "加满 9 个后再添加被拦截提示",
                    kind = CheckKind.MANUAL,
                    hint = "第 10 个附件应提示「每笔最多 9 个附件」且不新增。",
                ),
                CheckItem(
                    id = "v17_view",
                    title = "点图片全屏查看、点视频调系统播放器",
                    kind = CheckKind.MANUAL,
                    hint = "图片点开全屏、右上角可关；视频点开拉起系统播放器。",
                ),
                CheckItem(
                    id = "v17_edit_remove",
                    title = "编辑流水：移除附件保存后不再出现",
                    kind = CheckKind.MANUAL,
                    hint = "移除一个附件保存，重进编辑弹窗应不再出现，列表角标数同步减。",
                ),
                CheckItem(
                    id = "v17_cancel_cleanup",
                    title = "加了附件但点取消：不留垃圾文件",
                    kind = CheckKind.MANUAL,
                    hint = "添加附件后直接取消弹窗，再进编辑弹窗不应出现该附件；磁盘无残留（重装可验证）。",
                ),
                CheckItem(
                    id = "v17_delete_tx_cleanup",
                    title = "删除带附件的流水：附件行与文件一并清理",
                    kind = CheckKind.MANUAL,
                    hint = "删除流水后列表角标消失；编辑同类流水的附件区正常（无空占位）。",
                ),
                CheckItem(
                    id = "v17_zip_export",
                    title = "导出 ZIP 含 attachments/ 目录",
                    kind = CheckKind.MANUAL,
                    hint = "一键导出 ZIP 解包应见 focusbook-backup.json、transactions.csv、attachments/（含附件文件）。",
                ),
                CheckItem(
                    id = "v17_zip_restore",
                    title = "用 ZIP 备份恢复：流水与附件都回来",
                    kind = CheckKind.MANUAL,
                    hint = "删一笔带附件的流水 → 设置页用该 ZIP 恢复 → 流水回来且附件可查看，恢复消息含「附件 N 个」。",
                ),
                CheckItem(
                    id = "v17_json_restore_prune",
                    title = "仅 JSON 恢复不产生空附件行",
                    kind = CheckKind.MANUAL,
                    hint = "换设备（或清应用数据）后仅 JSON 恢复：缺文件的附件行应被清理，编辑弹窗无空占位。",
                ),
            ),
        ),
        VersionChecklist(
            versionName = "2.9.18",
            versionCode = 44,
            summary = "设置页分区折叠",
            items = listOf(
                CheckItem(
                    id = "v18_db_ok",
                    title = "数据库可打开且 user_version = 18",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v18_default_collapsed",
                    title = "进入设置页 11 个分区全部默认收起",
                    kind = CheckKind.MANUAL,
                    hint = "冷启动进设置页：所有卡只剩标题行（带摘要的显示灰字摘要）+ 右侧向下箭头。",
                ),
                CheckItem(
                    id = "v18_toggle",
                    title = "点标题行展开/再点收起，箭头转向且动画流畅",
                    kind = CheckKind.MANUAL,
                    hint = "点「权限与监控」展开五项权限，箭头转 180°；再点收起。展开/收起高度过渡应平滑。",
                ),
                CheckItem(
                    id = "v18_summary_live",
                    title = "摘要实时反映开关状态",
                    kind = CheckKind.MANUAL,
                    hint = "展开「免扰时段」开开关并设时段 → 收起后摘要应为「已开启 HH:mm–HH:mm」；关掉再收起应显示「已关闭」。",
                ),
                CheckItem(
                    id = "v18_independent",
                    title = "多张卡可同时展开，互不影响",
                    kind = CheckKind.MANUAL,
                    hint = "同时展开「数据与备份」「强提醒」：滚动能各自保持展开；导出按钮/文案编辑功能正常。",
                ),
                CheckItem(
                    id = "v18_rotation",
                    title = "旋转屏幕保留展开状态；退出重进全收起",
                    kind = CheckKind.MANUAL,
                    hint = "展开几张卡后旋转手机：展开状态不丢；退出设置页再进：全部恢复收起。",
                ),
                CheckItem(
                    id = "v18_no_summary_cards",
                    title = "无状态卡只显示标题（强拦截/诊断/验收助手/隐私与关于）",
                    kind = CheckKind.MANUAL,
                    hint = "这四张收起时只有标题+箭头，无灰字摘要行。",
                ),
            ),
        ),
        VersionChecklist(
            versionName = "2.9.19",
            versionCode = 45,
            summary = "一键验收+清单折叠",
            items = listOf(
                CheckItem(
                    id = "v19_db_ok",
                    title = "数据库可打开且 user_version = 18",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v19_oneclick_batch",
                    title = "一键验收跑完 6 个安全触发器，报告自动进剪贴板",
                    kind = CheckKind.MANUAL,
                    hint = "点顶部「一键验收」：更新自检 → 测试通知/测试草稿/Canvas 单轮/Canvas 全量/健康检查/小组件刷新（各隔 1 秒）→ 完成后出汇总提示，剪贴板有完整 Markdown 报告。",
                ),
                CheckItem(
                    id = "v19_oneclick_exclude",
                    title = "一键验收不含强提醒试弹与 TTS 试播",
                    kind = CheckKind.MANUAL,
                    hint = "一键流程只跑 oneClickSafe = true 的触发器；强提醒试弹/TTS 试播不进一键，也无手动入口（见下一条）。",
                ),
                CheckItem(
                    id = "v19_triggers_removed",
                    title = "手动触发器区已整区移除（一键验收替代）",
                    kind = CheckKind.MANUAL,
                    hint = "验收助手页面不再有「手动触发器」一节；强提醒试弹/TTS 不再提供手动入口，强提醒链路由 AUTO 项与 smoke 验证。",
                ),
                CheckItem(
                    id = "v19_section_collapse",
                    title = "分区默认旧版收起、最新版展开；热区仅箭头",
                    kind = CheckKind.MANUAL,
                    hint = "打开验收助手只有 2.9.19 节展开；点分区标题文字不折叠，点右侧箭头才收起/展开，箭头转向有动画；收起态保留摘要与进度行。",
                ),
                CheckItem(
                    id = "v19_done_collapse",
                    title = "已勾项重进后收成单行紧凑，点紧凑行反勾恢复",
                    kind = CheckKind.MANUAL,
                    hint = "打勾当下条目保持完整行；退出验收助手再进入，之前勾过的项变「✓ + 标题」半透明单行；点该行反勾恢复完整行。",
                ),
                CheckItem(
                    id = "v19_tests",
                    title = "单测 testDebugUnitTest 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（含新增「安全触发器不含强提醒类」用例）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.9.20",
            versionCode = 46,
            summary = "页面文字简化",
            items = listOf(
                CheckItem(
                    id = "v20_db_ok",
                    title = "数据库可打开且 user_version = 18",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v20_text_pages",
                    title = "各页文字按清单精简，标题完整、注释变短",
                    kind = CheckKind.MANUAL,
                    hint = "对照 docs/text-audit/ 八份清单抽查：专注/日历/设置/记账/统计/通知规则；统计页副标题=「时间、金钱使用趋势」。",
                ),
                CheckItem(
                    id = "v20_deletes",
                    title = "删除项生效：无「· 上次导入」行、引导要点少 1 条、图表说明已消失",
                    kind = CheckKind.MANUAL,
                    hint = "ICS 日历页底部无上次导入行；记账引导第 4 条要点已删；统计页图表下方无说明文字。",
                ),
                CheckItem(
                    id = "v20_archived_tag",
                    title = "记账管理：内置分类归档后行尾有「· 已归档」",
                    kind = CheckKind.MANUAL,
                    hint = "归档一个内置分类（如餐饮）再看管理弹窗——字符串拼接优先级 bug 已修，自定义分类行为不变。",
                ),
                CheckItem(
                    id = "v20_spacing",
                    title = "专注页排版：文字变短后间距正常、无挤压重叠",
                    kind = CheckKind.MANUAL,
                    hint = "本版随文字改了 4 处列表间距（2~4dp）；检查专注列表与卡片在长短文案下都不重叠。",
                ),
                CheckItem(
                    id = "v20_channel_typo",
                    title = "渠道错别字已修：待办渠道名不再有「代办」",
                    kind = CheckKind.MANUAL,
                    hint = "已装机的渠道名不自动刷新（系统限制）：覆盖安装后旧渠道仍显示旧名属预期，重装或清数据后显示「待办提醒/待办强提醒」。",
                ),
                CheckItem(
                    id = "v20_date_format",
                    title = "通知与小组件日期统一为「M月d日」（无空格）",
                    kind = CheckKind.MANUAL,
                    hint = "日历提醒通知、小组件卡片里的日期不再出现「12 月 9 日」带空格写法。",
                ),
                CheckItem(
                    id = "v20_tests",
                    title = "单测 testDebugUnitTest 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（130 例，含版本清单结构用例同步到 46）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.9.21",
            versionCode = 47,
            summary = "页面三态 A 切片",
            items = listOf(
                CheckItem(
                    id = "v21_db_ok",
                    title = "数据库可打开且 user_version = 18",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v21_tabs",
                    title = "底栏六个 tab：监控 / 专注 / 记账 / 日历 / 统计 / 设置",
                    kind = CheckKind.MANUAL,
                    hint = "原专注页更名「监控」（图标为本版占位，新图标素材到位后替换）；新「专注」tab 沿用旧时钟图标。原专注功能全在监控页，数据原样。",
                ),
                CheckItem(
                    id = "v21_placeholder",
                    title = "专注空壳页：说明卡 + 「去监控」可跳转",
                    kind = CheckKind.MANUAL,
                    hint = "点底栏「专注」：标题「专注」+ 说明卡（原专注已更名监控）；点「去监控」跳到监控页。",
                ),
                CheckItem(
                    id = "v21_pagedisplay_card",
                    title = "设置「页面显示」卡：四页三态切换与恢复、徽标计数",
                    kind = CheckKind.MANUAL,
                    hint = "监控/记账/日历/统计各行 显示/隐藏/静默 三段；隐藏后底栏该 tab 消失、改回显示即回来；有静默页时卡摘要显示「n 个页面已暂停」。",
                ),
                CheckItem(
                    id = "v21_mute_bookkeeping",
                    title = "记账静默：支付草稿不弹通知但照常入库",
                    kind = CheckKind.MANUAL,
                    hint = "记账设「静默」后收一笔支付通知：通知栏无草稿弹窗；进记账页草稿列表照常有新草稿。",
                ),
                CheckItem(
                    id = "v21_mute_calendar",
                    title = "日历静默：到点日程/待办/作业/截止一律不弹，强提醒链撤卡",
                    kind = CheckKind.MANUAL,
                    hint = "日历设「静默」后到点一条日程（或待办/作业/截止）：无通知无大卡；已挂的强提醒卡被撤下；恢复显示后下一条到点照常弹。",
                ),
                CheckItem(
                    id = "v21_mute_monitor",
                    title = "监控静默：不弹遮罩/告警，计时统计照跑",
                    kind = CheckKind.MANUAL,
                    hint = "监控设「静默」后在目标应用超时停留：无强拦截遮罩、无超时告警、健康告警撤下；统计页时长数据照常累计不缺块。",
                ),
                CheckItem(
                    id = "v21_exempt_summary",
                    title = "豁免照发：每日记账汇总与作业/截止常驻 200_001 静默时照发",
                    kind = CheckKind.MANUAL,
                    hint = "任一页静默期间：记账每日汇总通知照常来；作业/截止常驻汇总仍挂在通知栏。",
                ),
                CheckItem(
                    id = "v21_widget_text",
                    title = "小组件汇总卡专注行改「监控 X小时X分 · N次」",
                    kind = CheckKind.MANUAL,
                    hint = "桌面小组件汇总卡第二行文案以「监控」开头，数据不变。",
                ),
                CheckItem(
                    id = "v21_channel_name",
                    title = "渠道显示名「课表联动监控」（装机不自动刷新属预期）",
                    kind = CheckKind.MANUAL,
                    hint = "系统限制：覆盖安装后旧渠道仍显示「课表联动专注」属预期，重装或清数据后见新名；渠道 id 不变。",
                ),
                CheckItem(
                    id = "v21_tests",
                    title = "单测 testDebugUnitTest 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（134 例，含 PageDisplayConfig 4 例与版本清单同步到 47）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.9.23",
            versionCode = 49,
            summary = "复核回改+页面显示卡增强",
            items = listOf(
                CheckItem(
                    id = "v23_db_ok",
                    title = "数据库可打开且 user_version = 18",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v23_text",
                    title = "复核回改生效：三态卡说明行精简、课表联动通知随改名",
                    kind = CheckKind.MANUAL,
                    hint = "设置页展开「页面显示」：说明行=「隐藏仅不显示入口…静默暂停该页通知提醒」；开一下课表联动（或看通知历史）：正文=「已自动开启上课监控 · 课名」。",
                ),
                CheckItem(
                    id = "v23_focus_row",
                    title = "页面显示卡五行（含专注），每行三态齐全",
                    kind = CheckKind.MANUAL,
                    hint = "卡内行序默认 监控/专注/记账/日历/统计；专注行三态可切，隐藏后底栏「专注」tab 消失、改回显示即回来。",
                ),
                CheckItem(
                    id = "v23_reorder",
                    title = "页名拖动手柄：自由跟手拖动，松手平滑落槽，底栏跟随且重启保持",
                    kind = CheckKind.MANUAL,
                    hint = "按住页名左侧 ☰ 手柄上下拖：拖拽行自由跟手、其他行不动；松手后受影响各行平滑滑到新位置；底栏顺序同步变化；杀进程重开顺序仍在；设置永远在最后。",
                ),
                CheckItem(
                    id = "v23_anim",
                    title = "验收助手分区展开/收起为平滑高度动画（设置页小卡同款）",
                    kind = CheckKind.MANUAL,
                    hint = "点任意版本节右侧箭头：条目区平滑展开/收起无跳变；热区仍只在箭头上（与设置页整卡热区是有意差异，v2.9.19 定稿）。",
                ),
                CheckItem(
                    id = "v23_tests",
                    title = "单测 testDebugUnitTest 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（136 例，含 order 默认/归一化 2 例、清单同步到 49）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.9.24",
            versionCode = 50,
            summary = "拖动实时让位",
            items = listOf(
                CheckItem(
                    id = "v50_db_ok",
                    title = "数据库可打开且 user_version = 18",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v50_toggle",
                    title = "「拖动让位」开关出现且可切换、重启保持",
                    kind = CheckKind.MANUAL,
                    hint = "设置页「页面显示」卡说明行下方有「拖动让位 换位|弹簧」分段开关；切换后杀进程重开仍保持所选。",
                ),
                CheckItem(
                    id = "v50_swap",
                    title = "换位模式：拖动中其他行实时平滑让开，松手即定格",
                    kind = CheckKind.MANUAL,
                    hint = "开关选「换位」：拖住 ☰ 手柄移动，被拖行自由跟手；越过相邻行中线时该行当场平滑滑入空槽（快甩可连跨多行）；松手已排好，无单独落槽动画；设置恒最后。",
                ),
                CheckItem(
                    id = "v50_spring",
                    title = "弹簧模式：让开行带弹性回弹地连续挤压让位",
                    kind = CheckKind.MANUAL,
                    hint = "开关选「弹簧」：拖动中被越过的行带轻微回弹滑开（spring 手感）；松手即落位；对比后告知定稿哪种。",
                ),
                CheckItem(
                    id = "v50_order_persist",
                    title = "两种模式下改序均落库：底栏跟随、重启保持",
                    kind = CheckKind.MANUAL,
                    hint = "每种模式各拖一次并松手：底栏 tab 顺序同步变化，杀进程重开保持；三态开关数据不受影响。",
                ),
                CheckItem(
                    id = "v50_tests",
                    title = "单测 testDebugUnitTest 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（136 例，清单同步到 50）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.9.25",
            versionCode = 51,
            summary = "拖动让位 bug 修复",
            items = listOf(
                CheckItem(
                    id = "v51_db_ok",
                    title = "数据库可打开且 user_version = 18",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v51_swap_fix",
                    title = "换位模式回归：换位平滑、拖拽全程跟手、页面不跟着滚",
                    kind = CheckKind.MANUAL,
                    hint = "开关选「换位」拖动：越过相邻行中线时该行平滑滑入空槽（非瞬跳）；继续拖手势不断（设置页不跟着滚动）；松手停在拖到的位置；v2.9.24 的三问题全消。",
                ),
                CheckItem(
                    id = "v51_spring_fix",
                    title = "弹簧模式回归：拖动中其他行带回弹让开",
                    kind = CheckKind.MANUAL,
                    hint = "开关选「弹簧」拖动：被越过的行带 spring 回弹让开（v2.9.24 中其他行无反应）；松手落位。",
                ),
                CheckItem(
                    id = "v51_ab_retest",
                    title = "两种手感重新对比并定稿",
                    kind = CheckKind.MANUAL,
                    hint = "v2.9.24 两模式均不符合预期，本轮为修复版——重新对比换位/弹簧，告知定稿哪种（定稿后删另一方+开关）。",
                ),
                CheckItem(
                    id = "v51_tests",
                    title = "单测 testDebugUnitTest 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（136 例，清单同步到 51）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.9.26",
            versionCode = 52,
            summary = "换位抓取漂移修复",
            items = listOf(
                CheckItem(
                    id = "v52_db_ok",
                    title = "数据库可打开且 user_version = 18",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v52_grab_sync",
                    title = "换位模式：抓手柄即跟手，手指与拖行不脱节",
                    kind = CheckKind.MANUAL,
                    hint = "拖动松手后立刻再抓同一行（动画滑回中抓）：行不应脱离手指；正常速度连拖数次，手柄始终在指下。",
                ),
                CheckItem(
                    id = "v52_regress",
                    title = "回归：换位平滑让位、弹簧回弹、页面不滚均保持",
                    kind = CheckKind.MANUAL,
                    hint = "v2.9.25 修复面不回退：换位平滑换位+手势不断；弹簧其他行回弹让开；拖动中设置页不跟随滚动。",
                ),
                CheckItem(
                    id = "v52_ab",
                    title = "两种手感对比定稿",
                    kind = CheckKind.MANUAL,
                    hint = "定稿换位或弹簧，告知后下版删输方+开关。",
                ),
                CheckItem(
                    id = "v52_tests",
                    title = "单测 testDebugUnitTest 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（136 例，清单同步到 52）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.9.27",
            versionCode = 53,
            summary = "弹簧触发点与换位统一",
            items = listOf(
                CheckItem(
                    id = "v53_db_ok",
                    title = "数据库可打开且 user_version = 18",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v53_spring_mid",
                    title = "弹簧模式：越过相邻行中线即让位（与换位同触发点）",
                    kind = CheckKind.MANUAL,
                    hint = "开关选「弹簧」拖任一行（含第一行下拖）：越过相邻行中线其他行就带回弹让开，不再要拖过对方中心才动；两模式触发时机一致。",
                ),
                CheckItem(
                    id = "v53_first_row_up",
                    title = "第一行上拖无反应属预期（上方无可让位行）",
                    kind = CheckKind.MANUAL,
                    hint = "监控在最上时向上拖：换位/弹簧都无反应（上面没有行），这是设计行为不是 bug；验证其下拖/回拖正常即可。",
                ),
                CheckItem(
                    id = "v53_regress",
                    title = "回归：抓取跟手、换位平滑、页面不滚均保持",
                    kind = CheckKind.MANUAL,
                    hint = "v2.9.25/26 修复面不回退：滑回中再抓不脱手；换位平滑换位、手势不断；拖动中设置页不跟随滚动。",
                ),
                CheckItem(
                    id = "v53_ab",
                    title = "两种手感对比定稿",
                    kind = CheckKind.MANUAL,
                    hint = "触发点已统一，纯比动画手感（一次换一位 vs 弹簧回弹）；定稿后下版删输方+开关。",
                ),
                CheckItem(
                    id = "v53_tests",
                    title = "单测 testDebugUnitTest 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（136 例，清单同步到 53）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.9.28",
            versionCode = 54,
            summary = "首展拖动竞态修复",
            items = listOf(
                CheckItem(
                    id = "v54_db_ok",
                    title = "数据库可打开且 user_version = 18",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v54_first_expand",
                    title = "冷启动首次展开小卡立刻拖：不再异常（最多第一次抓取无反应，重抓即正常）",
                    kind = CheckKind.MANUAL,
                    hint = "杀掉 App 重开→进设置→展开「页面显示」→立刻拖任一行：行不再瞬飞/让位错乱/带动页面滚动；若第一次抓取没反应，松手重抓一次即正常（测量未齐时安全拒绝）。",
                ),
                CheckItem(
                    id = "v54_regress",
                    title = "回归：换位/弹簧两模式全修复面不回退",
                    kind = CheckKind.MANUAL,
                    hint = "换位平滑让位+手势不断+抓取贴指；弹簧中线即让位带回弹；拖动中页面不滚；设置恒最后。",
                ),
                CheckItem(
                    id = "v54_ab",
                    title = "两种手感对比定稿",
                    kind = CheckKind.MANUAL,
                    hint = "定稿换位或弹簧，告知后下版删输方+开关。",
                ),
                CheckItem(
                    id = "v54_tests",
                    title = "单测 testDebugUnitTest 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（136 例，清单同步到 54）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.10.0",
            versionCode = 55,
            summary = "验收助手改版",
            items = listOf(
                CheckItem(
                    id = "v55_db_ok",
                    title = "数据库可打开且 user_version = 18",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v55_channels",
                    title = "通知渠道块默认收起，点开列全 16 条",
                    kind = CheckKind.MANUAL,
                    hint = "打开助手：渠道块默认收起，摘要行「通知渠道 · 已创建 16/16」；点开展开逐条 已创建/未创建，可再收起。",
                ),
                CheckItem(
                    id = "v55_state_block_removed",
                    title = "状态核查块已整体移除",
                    kind = CheckKind.MANUAL,
                    hint = "页面不再显示权限 5 行、版本行、周期任务、下一提醒、数据条数；版本信息见更新自检行。",
                ),
                CheckItem(
                    id = "v55_smoke_line",
                    title = "更新自检行带版本号且可重跑",
                    kind = CheckKind.MANUAL,
                    hint = "该行显示「2.10.0 (55) · 自检已通过（n 项）」；点「自检」按钮重跑，格式不变。",
                ),
                CheckItem(
                    id = "v55_hide_accepted",
                    title = "「显示已验收版本」开关默认关，已验收节隐藏",
                    kind = CheckKind.MANUAL,
                    hint = "进度满的节（勾选+AUTO 全过）默认不出现；打开开关全部显示；重开助手记住开关状态；全部隐藏时显示占位行。",
                ),
                CheckItem(
                    id = "v55_newest_first",
                    title = "列表最新在前：2.10.0 在最上",
                    kind = CheckKind.MANUAL,
                    hint = "各版本节按 versionCode 从大到小排；勾选进度、折叠状态不受影响。",
                ),
                CheckItem(
                    id = "v55_summaries",
                    title = "各节版本介绍压成一行短语",
                    kind = CheckKind.MANUAL,
                    hint = "41-54 各节标题下 summary 为一行短语，对照文字清单 v2.10.0 逐条复核。",
                ),
                CheckItem(
                    id = "v55_text_audit",
                    title = "文字清单 v2.10.0 复核通过",
                    kind = CheckKind.MANUAL,
                    hint = "docs/text-audit/v2.10.0-新增与更改文字.md 原文|新文|位置 全部过目。",
                ),
                CheckItem(
                    id = "v55_regress",
                    title = "回归：勾选进度/一键验收/导出报告不受影响",
                    kind = CheckKind.MANUAL,
                    hint = "旧版本勾选仍记住；一键验收照常出报告并进剪贴板；导出报告含各节与勾选。",
                ),
                CheckItem(
                    id = "v55_tests",
                    title = "单测 testDebugUnitTest 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（136 例，清单同步到 55）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.11.0",
            versionCode = 56,
            summary = "统计折叠＋通知规则收编",
            items = listOf(
                CheckItem(
                    id = "v56_db_ok",
                    title = "数据库可打开且 user_version = 18",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v56_button_icon",
                    title = "「管理」按钮为 Tune 图标＋文字，弹窗改名「通知管理」",
                    kind = CheckKind.MANUAL,
                    hint = "日历页标题行右侧：调节滑杆图标＋「管理」二字；点击打开的弹窗标题为「通知管理」（原「强提醒 · 按名称管理」）。",
                ),
                CheckItem(
                    id = "v56_rules_section",
                    title = "弹窗新增「通知规则 · 到点弹总开关」区，五开关默认全开",
                    kind = CheckKind.MANUAL,
                    hint = "强提醒列表下方新分区：日程提醒（含课程）/提醒/截止提醒/待办通知/作业到点提醒 五个开关默认全开，下方两行说明（常驻汇总照发、逐条提前量在编辑里）。",
                ),
                CheckItem(
                    id = "v56_rules_gate",
                    title = "关掉的类别到点不再弹普通通知，状态跨重开保持",
                    kind = CheckKind.MANUAL,
                    hint = "任选一两类关掉：重开弹窗开关仍为关；到点（可改一条 1-2 分钟后的条目验证）该类普通通知不弹；开回后恢复。",
                ),
                CheckItem(
                    id = "v56_rules_untouched",
                    title = "开关只停弹窗：常驻汇总/强提醒/数据不动",
                    kind = CheckKind.MANUAL,
                    hint = "关「待办通知」「作业到点提醒」后：作业与截止的常驻汇总照发；开强提醒的条目照弹大卡；逐条配置与数据不丢（与页面三态同原则）。",
                ),
                CheckItem(
                    id = "v56_stats_fold",
                    title = "统计页五卡默认全收起，摘要行可见",
                    kind = CheckKind.MANUAL,
                    hint = "总览/每日时长/应用排行/时段分布/停留会话 默认收起、各带一行摘要；点开收起动画正常；冷启动恢复全收起（与设置页折叠一致）。",
                ),
                CheckItem(
                    id = "v56_stats_summaries",
                    title = "摘要行与展开后数据一致",
                    kind = CheckKind.MANUAL,
                    hint = "总时长·会话次数／日均·峰值／最多应用／高峰时段／n 天·m 条，逐卡与展开后数据对得上。",
                ),
                CheckItem(
                    id = "v56_settings_regress",
                    title = "回归：设置页分区折叠照常",
                    kind = CheckKind.MANUAL,
                    hint = "折叠卡抽成共享组件 CollapsibleCard，设置页各分区展开/收起/摘要行为不变。",
                ),
                CheckItem(
                    id = "v56_text_audit",
                    title = "文字清单 v2.11.0 复核通过",
                    kind = CheckKind.MANUAL,
                    hint = "docs/text-audit/v2.11.0-新增与更改文字.md 原文|新文|位置 全部过目。",
                ),
                CheckItem(
                    id = "v56_tests",
                    title = "单测 testDebugUnitTest 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（138 例，清单同步到 56）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.12.0",
            versionCode = 57,
            summary = "AI 能力底座与贴身生活参谋",
            items = listOf(
                CheckItem(
                    id = "v57_db_ok",
                    title = "数据库可打开且 user_version = 18",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v57_ai_config_habit",
                    title = "设置页可配 OpenAI 兼容接口与 200 字个人习惯备注",
                    kind = CheckKind.MANUAL,
                    hint = "填写 Base URL / API Key / Model 与 200 字内习惯备注后保存，重启或重进设置页保持不变。",
                ),
                CheckItem(
                    id = "v57_sparkle_entry_dialog",
                    title = "记账页截图识别图标替换为 ✨，独立居中弹窗支持文本剪贴板与防误关",
                    kind = CheckKind.MANUAL,
                    hint = "记账顶栏显示 ✨；打开弹窗时若有剪贴板文本可一键填入；出现确认卡片后点外部遮罩不误关。",
                ),
                CheckItem(
                    id = "v57_proposal_confirm",
                    title = "支持新建/修改最近 15 条记录草案及建议/追问/白名单跳转，均需显式确认",
                    kind = CheckKind.MANUAL,
                    hint = "返回 create/update/建议/追问 chips/跳转时先出卡片，点确认后才实际落库或跳转。",
                ),
                CheckItem(
                    id = "v57_tests",
                    title = "单测 testDebugUnitTest 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（含 AiBaseTest 与 AcceptanceConfigTest 同步 57）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.12.1",
            versionCode = 58,
            summary = "记账页 AI 助手弹窗挂载修复",
            items = listOf(
                CheckItem(
                    id = "v58_db_ok",
                    title = "数据库可打开且 user_version = 18",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v58_bookkeeping_ai_open",
                    title = "记账页点击 ✨ 正常弹出「生活参谋 · 记账」弹窗",
                    kind = CheckKind.MANUAL,
                    hint = "进入「记账」Tab 点击顶栏 ✨ 图标：独立居中圆角弹窗正常打开，标题为「生活参谋 · 记账」；无确认卡片时点外部遮罩或右上角 × 可正常关闭。",
                ),
                CheckItem(
                    id = "v58_bookkeeping_ai_regress",
                    title = "回归：记账页其他顶栏入口与全 Tab ✨ 入口正常",
                    kind = CheckKind.MANUAL,
                    hint = "记账页「导入账单」「账户与分类管理」按钮照常可用；监控/专注/日历/统计各 Tab 顶栏 ✨ 弹窗均不受影响。",
                ),
                CheckItem(
                    id = "v58_tests",
                    title = "单测 testDebugUnitTest 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（含 AcceptanceConfigTest 同步 58）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.13.0",
            versionCode = 59,
            summary = "独立 AI 助手全屏对话页",
            items = listOf(
                CheckItem(
                    id = "v59_db_ok",
                    title = "数据库可打开且 user_version = 19",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v59_entry_and_empty",
                    title = "各 Tab 顶栏 ✨ 底部上推进入全屏页，空白页默认收起键盘且无快捷胶囊",
                    kind = CheckKind.MANUAL,
                    hint = "监控/专注/记账/日历/统计点击 ✨：全屏页从底部上推打开；顶栏左 ≡ / 中标题 / 右 + 与 ×；空态极简留白且软键盘默认收起；抽屉关闭时左边缘右滑不误拉出抽屉。",
                ),
                CheckItem(
                    id = "v59_drawer_and_sessions",
                    title = "空会话不入库，发送后进抽屉历史，未确认提案标琥珀色角标",
                    kind = CheckKind.MANUAL,
                    hint = "点 ✨ 不发消息直接 × 关闭，重进抽屉无空白记录；发消息产生 PENDING 提案卡片后，抽屉列表及顶栏 ≡ 右上角显示琥珀色圆点，支持切换与删除历史会话。",
                ),
                CheckItem(
                    id = "v59_stream_and_background",
                    title = "流式生成中途点 × 不掐断，后台跑完自动落库并弹 5 秒主页横幅",
                    kind = CheckKind.MANUAL,
                    hint = "发送消息流式输出中途点 × 回到主页：后台继续跑完并落库；主页顶部弹出提示条 5 秒自动收起（报错变红），点横幅直达对应 sessionId；发送时右侧切换停止钮，点停止保留半截正文。",
                ),
                CheckItem(
                    id = "v59_context_capsule",
                    title = "双行输入栏与上下文胶囊：1-5 行自适应、点主体切模块/日期、点 × 取消",
                    kind = CheckKind.MANUAL,
                    hint = "输入框随换行自适应 1-5 行；左下胶囊点主体弹菜单可原地切换模块与参考日期（含自定义日期选择器），点胶囊 × 取消模块绑定；旁边保留预留 OCR 图标。",
                ),
                CheckItem(
                    id = "v59_proposal_edit_commit_undo",
                    title = "提案卡片批量勾选写入、单行微调落库、4 秒撤销回滚与「去查看 ›」",
                    kind = CheckKind.MANUAL,
                    hint = "AI 正文全宽无边框 + 下方带左色条独立卡片；点单行弹窗修改参数保存即落库；点「确认写入（N 项）」后整卡锁灰并弹 4 秒「已写入 · 撤销」Snackbar；点撤销按业务 ID 回滚并解锁回待确认；锁灰卡右上角「去查看 ›」跳对应 Tab 并定位日期/月份。",
                ),
                CheckItem(
                    id = "v59_supersede_and_validate",
                    title = "同会话追改自动将旧卡标「已替代」锁灰；撞车/缺闹钟权限前置标黄",
                    kind = CheckKind.MANUAL,
                    hint = "同会话继续发消息追改提案，产出新卡后旧 PENDING 卡自动锁灰标「已替代」；提案日程与课表/已有日程时间重叠或未授精确闹钟权限时，行末前置标黄警示并展示明细。",
                ),
                CheckItem(
                    id = "v59_text_audit",
                    title = "文字清单 v2.13.0 复核通过",
                    kind = CheckKind.MANUAL,
                    hint = "docs/text-audit/v2.13.0-新增与更改文字.md 原文|新文|位置 全部过目并回填结论。",
                ),
                CheckItem(
                    id = "v59_tests",
                    title = "单测 testDebugUnitTest 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（含 AiStreamParserTest / ProposalRegistryTest / AiSessionRepositoryTest 与 AcceptanceConfigTest 同步 59）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.13.1",
            versionCode = 60,
            summary = "AI 对话排版、时间感知与屏中右滑抽屉",
            items = listOf(
                CheckItem(
                    id = "v60_db_ok",
                    title = "数据库可打开且 user_version = 19",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v60_markdown_typography",
                    title = "AI 回复支持 Markdown 渲染，排版清晰无裸露星号",
                    kind = CheckKind.MANUAL,
                    hint = "发送触发列表和加粗回复的消息：**粗体**正常加粗显示不露星号，无序/有序列表采用悬挂缩进对齐，中文字距紧凑易读，顶栏标题居中，底部输入区层次清爽。",
                ),
                CheckItem(
                    id = "v60_time_awareness",
                    title = "AI 排期感知当前真实时刻，过期时段前置标黄「已过期」",
                    kind = CheckKind.MANUAL,
                    hint = "发「我等会先睡个午觉，起来写数学作业」：排期顺延在当前时刻之后，不再倒回过去；若手动微调或模型仍给出过去时间，提案行末前置标黄「已过期」并提示原因。",
                ),
                CheckItem(
                    id = "v60_mid_swipe_drawer",
                    title = "屏幕中间向右滑拉出左侧历史抽屉，不与左边缘返回冲突",
                    kind = CheckKind.MANUAL,
                    hint = "在 AI 对话内容区中间向右滑可拉出历史会话抽屉；从最左边缘向右滑仍触发系统返回；上下滚动长对话不误触抽屉。",
                ),
                CheckItem(
                    id = "v60_text_audit",
                    title = "文字清单 v2.13.1 复核通过",
                    kind = CheckKind.MANUAL,
                    hint = "docs/text-audit/v2.13.1-新增与更改文字.md 原文|新文|位置 全部过目并回填结论。",
                ),
                CheckItem(
                    id = "v60_tests",
                    title = "单测 testDebugUnitTest 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（含 AiMarkdownParserTest、时间解析与过期校验用例及 AcceptanceConfigTest 同步 60）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.14.0",
            versionCode = 61,
            summary = "AI 对话多图识别与本地离线 OCR 双模接入",
            items = listOf(
                CheckItem(
                    id = "v61_db_ok",
                    title = "数据库可打开且 user_version = 20",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v61_picker_and_preview",
                    title = "输入栏识图入口支持相册多选与拍照，直接挂入预览条（最多 3 张）",
                    kind = CheckKind.MANUAL,
                    hint = "点输入栏左下扫描图标：弹出「从相册选择（最多 3 张）」「拍照」；选图或拍照后缩略图直接显示在输入框上方，可点 × 移除或点缩略图全屏查看；满 3 张后继续添加提示上限。",
                ),
                CheckItem(
                    id = "v61_dual_mode_send",
                    title = "双模切换与发送：支持「上传原图」与「本地文字」离线 OCR，不打字也可直接发图",
                    kind = CheckKind.MANUAL,
                    hint = "预览条右侧胶囊一键切换「上传原图 / 本地文字」（设置 → AI 助手中可设默认方式并记住偏好）；仅附图片不输文字即可点发送；切「本地文字」后先离线提取文字再提交模型，纯文本模型也可正常识别。",
                ),
                CheckItem(
                    id = "v61_history_viewer_cleanup",
                    title = "历史气泡持久化多图缩略图，点开支持左右滑动全屏查看，删会话同步清理图片",
                    kind = CheckKind.MANUAL,
                    hint = "发出 1 张或 2–3 张图片后退出重进会话：气泡内缩略图仍在，点击可全屏查看并左右翻页；在抽屉删除该会话后无崩溃且磁盘图片随会话清理。",
                ),
                CheckItem(
                    id = "v61_text_audit",
                    title = "文字清单 v2.14.0 复核通过",
                    kind = CheckKind.MANUAL,
                    hint = "docs/text-audit/v2.14.0-新增与更改文字.md 原文|新文|位置 全部过目并回填结论。",
                ),
                CheckItem(
                    id = "v61_tests",
                    title = "单测 testDebugUnitTest 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（含 AiImagePolicyTest、双模/多图/删图仓库用例及 AcceptanceConfigTest 同步 61）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.14.1",
            versionCode = 62,
            summary = "旧代码清理、Canvas 自动导入与日视图作业修复",
            items = listOf(
                CheckItem(
                    id = "v62_db_ok",
                    title = "数据库可打开且 user_version = 20",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v62_canvas_auto_refresh",
                    title = "开启 Canvas 自动导入触发补导时，「上次自动导入」即时刷新",
                    kind = CheckKind.MANUAL,
                    hint = "设置 → 课程作业导入：开启「每小时自动导入」触发补导或点「立即测试一轮」，Worker 落盘后「上次自动导入」状态行无需重启即刻更新。",
                ),
                CheckItem(
                    id = "v62_canvas_manual_preserved",
                    title = "Canvas 自动导入不覆写手动「上次导入」摘要行",
                    kind = CheckKind.MANUAL,
                    hint = "先记下当前「上次导入」摘要，再触发一次自动导入：仅「上次自动导入」更新，手动「上次导入」保持不变。",
                ),
                CheckItem(
                    id = "v62_calendar_assignments",
                    title = "日视图切日期自动回顶，空态不吞待办与已完成作业",
                    kind = CheckKind.MANUAL,
                    hint = "日历页滑到作业底部后切换日期，列表自动回顶、近期作业不再被滚在上方；当日无日程/截止/提醒时仍显示待办与作业；勾完最后一条作业后「已完成 N 个」折叠块仍可展开撤销。",
                ),
                CheckItem(
                    id = "v62_ai_strong_regress",
                    title = "回归：旧 AI 弹窗与 StrongRem 日志清理后功能正常",
                    kind = CheckKind.MANUAL,
                    hint = "点击任意 Tab 顶栏 ✨ 正常打开全屏 AI 对话；日历通知管理与强提醒功能正常，logcat 不再刷 StrongRem 诊断日志。",
                ),
                CheckItem(
                    id = "v62_tests",
                    title = "单测 testDebugUnitTest 与 assembleDebug 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（含 AcceptanceConfigTest 同步 62）且无 AiAssistantDialog deprecated 编译警告。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.15.0",
            versionCode = 63,
            summary = "专注模块正式落地（每日打卡 + 专注链 + 自动监测）",
            items = listOf(
                CheckItem(
                    id = "v63_db_ok",
                    title = "数据库可打开且 user_version = 21",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v63_shell_and_dual_track",
                    title = "底栏 6 Tab 与顶栏 ✨ 保留，底部无新增常驻栏，顶部双视图切换并记住上次停留",
                    kind = CheckKind.MANUAL,
                    hint = "点底栏「专注」：界面全部中文无英文简称，顶部支持「每日打卡」与「专注链」切换；杀进程重进记住上次视图，有进行中计时或预约时自动跳回对应视图。",
                ),
                CheckItem(
                    id = "v63_checkin_goals",
                    title = "每日打卡：默认预置「学习」（15 分钟），支持新建/编辑/删除与本周 7 天点阵",
                    kind = CheckKind.MANUAL,
                    hint = "完成专注（含手动补录）后对应打卡项进度更新、达标点亮火焰；多条打卡互不干扰，删除打卡项不删历史专注记录。",
                ),
                CheckItem(
                    id = "v63_focus_chain_and_reservation",
                    title = "专注链：主链 #N 跨天不归零，支持倒计时/正计时与 15 分钟预约链",
                    kind = CheckKind.MANUAL,
                    hint = "编辑专注链可设名称、仪式、默认模式/时长与多选计入的每日打卡（默认全不选）；点预约进入倒计时，到点前点立即开始则预约链 +1 并入链；正计时满 1 分钟点结束直接主链 +1。",
                ),
                CheckItem(
                    id = "v63_auto_monitor_and_pause",
                    title = "自动监测：白/黑名单双模可切，离开 15 秒自动暂停（回溯扣 15 秒）且不撤监控预设",
                    kind = CheckKind.MANUAL,
                    hint = "默认独立白名单且桌面/时账/锁屏放行；首次空白名单弹窗提示去选应用或仅息屏专注；切出白名单时弹出提醒，满 15 秒自动暂停；单次 3 分钟、整轮 15 分钟上限内切回自动恢复，超限触发「下必为例」裁决。",
                ),
                CheckItem(
                    id = "v63_precedent_and_checkin",
                    title = "「下必为例」裁决、判例库编辑/删除与绑定待办/作业顺手打卡",
                    kind = CheckKind.MANUAL,
                    hint = "手动暂停/放弃收进右上角更多菜单；提前结束/放弃/超时或预约超时/取消触发二选一（判违规清零 vs 写入/援引判例），判例库支持主链/预约链分栏及编辑删除；绑定待办或作业完成后弹窗提示顺手勾选完成（杀进程重进不丢）。",
                ),
                CheckItem(
                    id = "v63_notifications_and_mute",
                    title = "通知渠道 18/18（「专注计时常驻」/「专注到点提醒」），专注页静默即撤",
                    kind = CheckKind.MANUAL,
                    hint = "专注链运行中常驻通知不显示暂停/静默结束按钮；在设置 → 页面显示将「专注」设为静默，已挂计时通知立即撤除且不弹到点提醒。",
                ),
                CheckItem(
                    id = "v63_stats_and_backup",
                    title = "统计页新增「专注」3 张折叠卡，备份 ZIP 含专注数据且兼容旧备份",
                    kind = CheckKind.MANUAL,
                    hint = "统计页顶栏切「专注」：总览 / 每日专注时长 / 标签与事项分布默认收起，与「监控」完全分轨，多打卡项按记录去重；导出/恢复 ZIP 保留专注记录、专注链、判例与打卡项。",
                ),
                CheckItem(
                    id = "v63_text_audit",
                    title = "文字清单 v2.15.0 复核通过",
                    kind = CheckKind.MANUAL,
                    hint = "docs/text-audit/v2.15.0-新增与更改文字.md 原文|新文|位置 全部过目并回填结论。",
                ),
                CheckItem(
                    id = "v63_tests",
                    title = "单测 testDebugUnitTest 与 assembleDebug 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（含 FocusTimerLogicTest 与 AcceptanceConfigTest 同步 63）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.15.1",
            versionCode = 64,
            summary = "专注模块文字清单复核回改与排版核查",
            items = listOf(
                CheckItem(
                    id = "v64_db_ok",
                    title = "数据库可打开且 user_version = 21",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v64_text_audit_rework",
                    title = "二次回改生效：菜单/提示/指令/衔接/示例/统计空态均已更新",
                    kind = CheckKind.MANUAL,
                    hint = "核对「手动暂停计时」「继续专注计时」「放弃本次专注」「指令提示」「自动衔接下一阶段」及「此范围内还没有专注记录」。",
                ),
                CheckItem(
                    id = "v64_layout_check",
                    title = "专注页与统计页重排无挤压折行",
                    kind = CheckKind.MANUAL,
                    hint = "打开「专注」页溢出菜单、专注链概览卡、新建/编辑弹窗及「统计 → 专注」空态，确认无截断或错位。",
                ),
                CheckItem(
                    id = "v64_tests",
                    title = "单测 testDebugUnitTest 与 assembleDebug 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（含 AcceptanceConfigTest 同步 64）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.16.0",
            versionCode = 65,
            summary = "心流正反馈（分格进度条、就位确认、一句话回想、切科提示）与 5 分钟侦查任务",
            items = listOf(
                CheckItem(
                    id = "v65_db_ok",
                    title = "数据库可打开且 user_version = 21（未改多链表结构）",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v65_segmented_progress",
                    title = "每日打卡分格进度条按每 5 分钟一格（3–12 格）显示并随累计填充",
                    kind = CheckKind.MANUAL,
                    hint = "检查 15 分钟目标显示 3 格、30 分钟显示 6 格、超过 60 分钟上限 12 格；部分完成时当前格按比例填充。",
                ),
                CheckItem(
                    id = "v65_ready_confirm",
                    title = "就位确认：专注链默认开启、每日打卡默认关闭，可在设置切换",
                    kind = CheckKind.MANUAL,
                    hint = "点「开始专注」先弹「就位确认」显示指令提示或默认动作，点「准备好了，开始专注」后才计时；编辑专注链中字段已改为「就位提示（选填）」。",
                ),
                CheckItem(
                    id = "v65_scout_task",
                    title = "5 分钟侦查任务：不加主链、不触发裁决，到点可转正式专注或再侦查",
                    kind = CheckKind.MANUAL,
                    hint = "在设置可调 1–15 分钟；运行中切出不自动暂停、提前结束/放弃不进裁决；自然完成后弹窗支持「开始正式专注 / 再侦查一轮 / 先结束」。",
                ),
                CheckItem(
                    id = "v65_reflection_and_switch",
                    title = "一句话回想（合并待办/作业顺手勾选）与连续同主题切科提示正常",
                    kind = CheckKind.MANUAL,
                    hint = "倒计时自然完成或正计时满 1 分钟结束时弹出；绑定的待办/作业合并在同一弹窗勾选；连续完成 2 轮同主题显示切科提示；历史与今日记录显示「回想：…」。",
                ),
                CheckItem(
                    id = "v65_text_audit",
                    title = "文字清单 v2.16.0 复核通过",
                    kind = CheckKind.MANUAL,
                    hint = "docs/text-audit/v2.16.0-新增与更改文字.md 全部过目并回填结论。",
                ),
                CheckItem(
                    id = "v65_tests",
                    title = "单测 testDebugUnitTest 与 assembleDebug 全过且无 Label 弃用警告",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（含 AcceptanceConfigTest 同步 65 与 FocusTimerLogicTest 新增用例）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.16.1",
            versionCode = 66,
            summary = "专注页标题隐藏入口与用法速查弹窗",
            items = listOf(
                CheckItem(
                    id = "v66_db_ok",
                    title = "数据库可打开且 user_version = 21（未改表结构）",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v66_guide_hidden_entry",
                    title = "单击顶栏「专注」标题无水波纹打开用法速查弹窗",
                    kind = CheckKind.MANUAL,
                    hint = "在空闲、计时中与预约态分别单击左上角「专注」标题，确认无按压灰底或水波纹且正常弹出「用法速查」；点击副标题或空白处不误触。",
                ),
                CheckItem(
                    id = "v66_guide_content_clean",
                    title = "轨道卡片无新增常驻小字，速查弹窗排版清晰可滚动",
                    kind = CheckKind.MANUAL,
                    hint = "确认「专注链」与「每日打卡」卡片视觉与 v2.16.0 一致；弹窗内侦查时长随设置同步，点「知道了」可关闭。",
                ),
                CheckItem(
                    id = "v66_text_audit",
                    title = "文字清单 v2.16.1 复核通过",
                    kind = CheckKind.MANUAL,
                    hint = "docs/text-audit/v2.16.1-新增与更改文字.md 全部过目并回填结论。",
                ),
                CheckItem(
                    id = "v66_tests",
                    title = "单测 testDebugUnitTest 与 assembleDebug 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（含 AcceptanceConfigTest 同步 66）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.17.0",
            versionCode = 67,
            summary = "AI 助手专注支持与上下文切回修复",
            items = listOf(
                CheckItem(
                    id = "v67_db_ok",
                    title = "数据库可打开且 user_version = 21（未改表结构）",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v67_context_fix",
                    title = "专注页点 ✨ 进入发消息后保持「专注」，不再切回「监控」",
                    kind = CheckKind.MANUAL,
                    hint = "从专注页点右上角 ✨ 发 2 轮消息并切换一次参考日期，确认左下胶囊始终显示「专注 · …」，历史抽屉重进也保持「专注」。",
                ),
                CheckItem(
                    id = "v67_snapshot_and_log",
                    title = "AI 能读取专注状态与记录，支持补录专注记录与 4 秒撤销",
                    kind = CheckKind.MANUAL,
                    hint = "询问今日专注或补录「刚才 20 分钟背单词」，确认生成「补录」提案；未来时间应报错拦住；写入后 4 秒内点「撤销」可删除。",
                ),
                CheckItem(
                    id = "v67_goal_and_chain",
                    title = "支持打卡项增改与专注链常规设置修改，且不改动 #N/#A",
                    kind = CheckKind.MANUAL,
                    hint = "试新增/修改每日打卡项与专注链就位提示/默认时长，确认卡片可微调且可撤销；要求清零 #N/#A 时被拒绝或忽略。",
                ),
                CheckItem(
                    id = "v67_prepare_jump",
                    title = "准备专注（方案 B）仅预填跳转不自动开表，忙态正常拦截",
                    kind = CheckKind.MANUAL,
                    hint = "生成「准备专注」单卡确认按钮为「确认并前往」，点击后关闭 AI 页切回专注页并填好草稿；侦查/预约有底部引导提示；计时中/预约/待休息/待裁决态拦截。",
                ),
                CheckItem(
                    id = "v67_text_audit",
                    title = "文字清单 v2.17.0 复核通过",
                    kind = CheckKind.MANUAL,
                    hint = "docs/text-audit/v2.17.0-新增与更改文字.md 全部过目并回填结论。",
                ),
                CheckItem(
                    id = "v67_tests",
                    title = "单测 testDebugUnitTest 与 assembleDebug 全过",
                    kind = CheckKind.MANUAL,
                    hint = "gradlew :app:testDebugUnitTest 全绿（含 AcceptanceConfigTest 同步 67 与专注提案/快照/枚举映射新增用例）。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.18.0",
            versionCode = 68,
            summary = "专注链 5D 导图与叶子步骤清单重做",
            items = listOf(
                CheckItem(
                    id = "v68_db_ok",
                    title = "数据库迁移正常（v21 → v22）",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v68_empty_and_create",
                    title = "空态展示、新建与历史数据保留",
                    kind = CheckKind.MANUAL,
                    hint = "进入「专注 → 专注链」，确认为空态且未自动生成默认链；核对「专注历史」、判例库与「每日打卡」数据完整；点击「新建专注链」，确认「严格纪律」默认关闭，创建后生成同名根节点。",
                ),
                CheckItem(
                    id = "v68_mindmap_and_depth",
                    title = "导图交互与 4 层深度限制",
                    kind = CheckKind.MANUAL,
                    hint = "在首页折叠小窗内拖动导图，外层页面不跟随滚动；双击空白处归位至当前节点；单击节点调出操作条，验证新建子节点、同级、编辑、完成与删除；拆解至第 4 层（含根）后隐藏新建子节点按钮；展开全屏，验证双指缩放、「全景适应」与底部详情条。",
                ),
                CheckItem(
                    id = "v68_checklist_and_split",
                    title = "叶子步骤清单与拆分保留",
                    kind = CheckKind.MANUAL,
                    hint = "选中叶子节点，验证步骤的新增、勾选、编辑与删除；勾选最后一步后弹出「标记本节完成？」提示，不自动完结；对已有耗时或步骤的叶子新建子节点，确认提示原耗时保留于父节点汇总、原步骤转为只读；选中分支节点时「开始专注 / 预约」置灰禁用；计时中仍可直接勾选或新增当前叶子步骤。",
                ),
                CheckItem(
                    id = "v68_hide_and_archive",
                    title = "隐藏已完成与结链归档",
                    kind = CheckKind.MANUAL,
                    hint = "切换「隐藏已完成」，折叠态与全屏态保持同步；分支全部完成时整支隐藏，顶部进度与累计耗时仍按全量计算；全员完成时保留根节点并显示「显示已完成 / 结链完成」引导卡；结链后回到空态，进入「查看归档」可只读查看并删除。",
                ),
                CheckItem(
                    id = "v68_handoff_and_discipline",
                    title = "交接回显、侦查入口与严格纪律",
                    kind = CheckKind.MANUAL,
                    hint = "满 1 分钟结束专注后，回想弹窗可勾选「顺手标记…已完成」，保存后自动切至下一未完成节点；再次开始时，就位确认顶部回显「上次交接」与「下一步」；完成一轮侦查（可在设置暂调为 1 分钟），弹窗显示「+ 子节点」与「+ 步骤」；严格纪律关闭时，提前结束、放弃或取消预约不触发裁决；开启后正常触发，且不清空已完成节点。",
                ),
                CheckItem(
                    id = "v68_text_audit",
                    title = "v2.18.0 文案与排版复核",
                    kind = CheckKind.MANUAL,
                    hint = "文字清单已回改 37 处（其余 91 处保持）；在真机核对涉及页面，确认无错别字、异常折行或按钮挤压。",
                ),
                CheckItem(
                    id = "v68_tests",
                    title = "单元测试与调试包构建",
                    kind = CheckKind.MANUAL,
                    hint = "构建前已完成验证，34 套件 / 188 用例全部通过，无编译错误与警告。",
                ),
            ),
            triggers = allTriggers,
        ),
        VersionChecklist(
            versionName = "2.19.0",
            versionCode = 69,
            summary = "编辑弹窗去专注入口、截止正式绑定与工程清理",
            items = listOf(
                CheckItem(
                    id = "v69_db_ok",
                    title = "数据库可打开且版本维持 v22（未改表结构）",
                    kind = CheckKind.AUTO,
                    autoCheckerId = CHECK_DB,
                ),
                CheckItem(
                    id = "v69_go_focus_entries",
                    title = "四类编辑弹窗「去专注」入口与显示规则",
                    kind = CheckKind.MANUAL,
                    hint = "分别在新建态打开日程、截止、待办、作业弹窗，确认不显示「去专注」；打开已保存且未完成的四类条目，确认显示「去专注」；打开已完成的截止、待办、作业，确认隐藏「去专注」。",
                ),
                CheckItem(
                    id = "v69_jump_and_cold_start",
                    title = "跳转预填、保持视图与冷启动/忙态保护",
                    kind = CheckKind.MANUAL,
                    hint = "分别在专注页停留于「专注链」与「每日打卡」后冷启动应用，直接从日历点「去专注」；确认保持原视图且不自动开表，标签行仅显示「类型 · 标题」无重复；在计时、暂停、预约或待休息态下点击，确认提示拦住且不覆盖原草稿。",
                ),
                CheckItem(
                    id = "v69_task_binding_checkin",
                    title = "截止正式绑定与顺手勾选完成",
                    kind = CheckKind.MANUAL,
                    hint = "打开专注页绑定弹窗，确认新增「截止」筛选芯片且显示未完成截止与副标题；绑定一条未完成截止并完成一轮专注，确认结束后弹窗支持「顺手勾选完成截止」；勾选后返回日历与通知栏，确认该截止已标记完成且常驻汇总同步更新。",
                ),
                CheckItem(
                    id = "v69_assignment_delete_confirm",
                    title = "作业编辑弹窗防误删与滚动",
                    kind = CheckKind.MANUAL,
                    hint = "打开已保存作业的编辑弹窗，确认底部同时有红色「删除」与「取消」按钮；点「删除」弹出「删除这个作业？」二次确认，点「取消」不删除，点「删除」才删除；弹起键盘或内容较多时可正常上下滚动。",
                ),
                CheckItem(
                    id = "v69_text_audit",
                    title = "v2.19.0 文案与排版复核",
                    kind = CheckKind.MANUAL,
                    hint = "文字清单 7 条已全部保持原文；在真机核对涉及弹窗与提示，确认无错别字、异常折行或按钮挤压。",
                ),
                CheckItem(
                    id = "v69_tests",
                    title = "单元测试与调试包构建",
                    kind = CheckKind.MANUAL,
                    hint = "构建前已完成验证，单元测试全部通过，调试包构建成功，非禁区无新增编译警告。",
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
