# HANDOFF — v2.8.3 优化（2026-11-13）

## v2.19.0：编辑弹窗「去专注」入口、截止正式绑定与工程清理（2026-12-27，**真机验收通过**，code 69）

> 聚焦低摩擦启动与轻量工程清理；**不改数据库表结构（维持 DB v22）**，备份协议维持 `SCHEMA_VERSION = 2`（无需改动），未触碰 `BillParser.kt`、`CampusCardOcrParser.kt`、`DetectionHelper.kt`、监控遮罩 `FocusOverlayController.kt` 及 18 条固化通知渠道。按「一包一号」升至 **v2.19.0（versionCode 69）**，已覆盖安装 OPPO 真机（`3B163300JX500000` / PLJ110，`lastUpdateTime=2026-12-27 17:00:27`），完成两轮 ADB 端到端验收与用户确认，并已清理全部测试数据、恢复基线与无障碍服务绑定。

- **四类编辑弹窗「去专注」入口与跳转保护**：
  - `calendar/ui/CalendarEditorDialogs.kt`（`CalendarEventEditorDialog` 备注框下方、`CalendarTaskEditorDialog`「安排到日历」下方）、`calendar/ui/TodoEditorDialog.kt`（「安排到日历」下方）与 `assignment/ui/AssignmentEditorDialog.kt`（「安排到日历」下方）均新增可选回调 `onStartFocus: ((FocusLinkedItem) -> Unit)? = null` 及全宽 `OutlinedButton("去专注")`。
  - **显隐与取值规则**：仅编辑态（已保存实体 `!= null`）显示，新建态不显示；已完成的截止/待办/作业（`completedAt != null`）隐藏；已停用但未完成的待办保留。点击时使用已保存实体的 `id` 与 `title`（未保存修改随关闭丢弃，不自动保存）。
  - **跳转与防重复标题**：`calendar/ui/CalendarScreen.kt` 统一通过 `startFocusFromItem` 接入 4 处编辑器调用，复用 `FocusTimerNavigation.requestPrefill(FocusTimerPrefillRequest(linkedItem = linked))` → `activeDialog = null` → `ShellNavigation.request("focusPlaceholder")`。刻意传 `track = null`（保持上次视图，不强切轨道）与 `label = null`（避免 `FocusTimerScreen` 与 `FocusSessionRow` 同时拼接 `label` 与 `linkedTitle` 造成标题重复）；仅预填草稿，不自动开表、不覆写默认配置。
  - **冷启动竞态修复**：`focustimer/ui/FocusTimerViewModel.kt` 中 `applyPrefill` 改读同步初始化的 `controller.runtime.value` 与 `controller.config.value.effective()`（不再依赖异步 `combine` 首次发射前的 `_ui.value`），避免冷启动后未打开过专注页即跳转时误切 `lastTrack` 或漏判忙态；无配置变化时跳过 `updateConfig`；`checkinGoalId` 与 `activeChain` 在冷启动未就绪时回查 `repository.loadAllCheckinGoals()` / `repository.loadActiveChain()`，并补齐 `request.checkinGoalId?.takeIf` 空安全。计时/暂停/预约/待休息/待裁决等忙态沿用既有拦截提示。
- **截止正式绑定（`LINK_TASK`）全链路补齐**：
  - `core/database/FocusTimerSessionEntity.kt` 新增 `LINK_TASK = "TASK"` 并同步 KDoc（复用既有字符串列，零迁移）。
  - `focustimer/data/FocusTimerModels.kt`：`FocusLinkedItem` 抽出 `companion fun typeLabelFor(type: String?)`（含 `LINK_TASK → "截止"`）；`supportsCheckIn` 与 `FocusTimerRuntimeState.hasCheckInTarget()` 均纳入 `LINK_TASK`。
  - `focustimer/data/FocusTimerController.kt` 与 `core/di/AppContainer.kt`：构造新增 `calendarRepository: CalendarRepository` 并注入（无循环依赖）；`completeCheckInLocked` 补充 `LINK_TASK → calendarRepository.setTaskCompleted(prompt.linkedId, true)`（自动撤提醒、撤到点闹钟并刷新常驻汇总）；`resolveOpenCheckInLocked` 校验 `enabled && completedAt == null`。
  - `focustimer/ui/FocusTimerViewModel.kt`：`FocusLinkableOptions` 新增 `tasks`；`refreshLinkableOptions()` 拉取 `calendarRepository.allTasks()`（过滤 `enabled && completedAt == null`，按 `dueAt ?: Long.MAX_VALUE` 升序取前 30 条，全天副标题 `{M/d} · 全天`，非全天 `截止 {M/d HH:mm}`，`dueAt` 为空不显示）并传入 `FocusLinkableOptions`。
  - `focustimer/ui/FocusTimerDialogs.kt` 与 `focustimer/ui/FocusTimerScreen.kt`：`FocusBindDialog` 新增 `截止（N）` 筛选芯片（顺序：日程 / 截止 / 待办 / 作业）并同步 `defaultTab` 与 `currentList`；`FocusReflectionDialog` 与独立顺手打卡弹窗改用 `FocusLinkedItem.typeLabelFor(...)`。
  - `ai/FocusProposalHandlers.kt` 与 `ai/AiChatPromptBuilder.kt`：`ALLOWED_LINK_TYPES` 纳入 `LINK_TASK`，`focus_prepare` Prompt 字段说明同步补充 `"TASK"`。
  - **备份兼容**：`BackupRepository` 维持 `SCHEMA_VERSION = 2`，`focusTimerSessions` 直接走实体 Gson 序列化，无 `linkedType` 白名单过滤，无需改动。
- **工程清理与防误删**：
  - **作业编辑器防误删**：`assignment/ui/AssignmentEditorDialog.kt` 内容 `Column` 补 `verticalScroll(rememberScrollState())` 防小屏/键盘裁切；`dismissButton` 改为 `Row`，编辑态同时展示红色「删除」与「取消」（新建态仅「取消」）；新增 `showDeleteConfirm` 二次确认 `AlertDialog`（`删除这个作业？` / `删除后无法恢复。`，与日程/截止口径一致）。
  - **旧临时注释同步**：`settings/SettingsScreen.kt` 更新 4 处拖动让位注释（`DragYieldMode`、`PageDisplayCard` 注释及开关注释），改为「换位与弹簧双模式及切换开关均已正式保留」；零逻辑与界面文案改动。
  - **非禁区弃用警告清理（共清 6 条）**：基线全量重编 `:app:compileDebugKotlin --rerun`（日志 `%TEMP%\fr-warn-v2190.log`）共检出 9 条弃用警告，本版清理 6 条：
    - `CalendarScreen.kt`、`SettingsScreen.kt`：`ui.platform.LocalLifecycleOwner` → `lifecycle.compose.LocalLifecycleOwner`（2 条）。
    - `focus/ui/RuleEditorDialog.kt`：`Icons.Outlined.ArrowBack` → `Icons.AutoMirrored.Outlined.ArrowBack`（1 条）。
    - `bookkeeping/notify/DailySummaryWorker.kt`：`addAction(0, ...)` → `Notification.Action.Builder(null as android.graphics.drawable.Icon?, ...).build()`（2 条，未改通知渠道）。
    - `focus/ui/FocusViewModel.kt`：`hasUsageAccess()` 在 `Build.VERSION_CODES.BAKLAVA`（API 36+）改调 4 参 `checkOpNoThrow(..., context.attributionTag)`，其余版本调 3 参 `checkOpNoThrow` 并移除 `@Suppress("DEPRECATION")`（1 条）。
    - **按约定保留 3 条**：禁区 `DetectionHelper.kt`（2 条：`MOVE_TO_FOREGROUND` / `MOVE_TO_BACKGROUND`）与严格未动的 `FocusOverlayController.kt`（1 条：`VIBRATOR_SERVICE`）。
- **文字清单与复核**：
  - 新增 `docs/text-audit/v2.19.0-新增与更改文字.md`（共 7 条：`去专注`、`截止`、`截止（{n}）`、`{date} · 全天`、`截止 {time}`、`删除这个作业？`、`删除后无法恢复。`）；开工前已复核全部保持并完成真机验收，标头已回填 `已复核（2026-12-27）：7 条全部保持，真机验收通过`。既有「安排到日历」等耦合文案未动。
- **版本、单测与构建（日志 `%TEMP%\fr-gradle-v2190.log`）**：
  - `app/build.gradle.kts` 升至 `versionCode = 69`、`versionName = "2.19.0"`；`settings/acceptance/AcceptanceConfig.kt` 追加 `v69`（`2.19.0`）节（1 AUTO `CHECK_DB` + 6 MANUAL）；`AcceptanceConfigTest.kt` 同步 `69L` 与 `byVersionCode(69)`；`FocusTimerLogicTest.kt` 新增 `LINK_TASK` 标签与到期顺手打卡独立用例（+1）；`ProposalRegistryTest.kt` 补充 `focus_prepare` 接受 `linkedType = "TASK"` 断言。
  - 串行 `:app:testDebugUnitTest :app:assembleDebug`（`BUILD SUCCESSFUL in 3m 10s`，48 tasks：16 executed / 32 up-to-date）：**34 套件 / 189 例全绿**（0 失败 / 0 错误 / 0 跳过），**0 Kotlin 编译警告 / 0 编译错误**（仅既有 AGP 实验选项、JDK 25 回退 Kotlin JVM 24 目标及 Gradle 10 提示）；APK **`75,074,837 B`**（`2026-12-27 16:27:24`）。
- **演示、真机验收与踩坑记录（OPPO `3B163300JX500000` / PLJ110）**：
  - **离线演示**：已生成单文件离线交互演示 `.tmp-demo-v2190/v2190-demo.html`（已过 `node --check`，已被 `.gitignore` 忽略）。
  - **覆装与自检**：`2.18.0（code 68）→ 2.19.0（code 69）` 覆盖安装成功（`lastUpdateTime=2026-12-27 17:00:27`），升级自检 **4/4 通过**（`last_seen_version_code = 69`，`smoke_failures` 为空），`FocusViewModel.hasUsageAccess()` 适配 API 36+ 后监控页正常显示「权限已就绪」。
  - **ADB 端到端验收（`%TEMP%\fr_qa_v2190\`，2026-12-28 凌晨，共 22 张截图，文本重叠 **0** 处）**：
    - 首轮（`run_v2190_qa.mjs`，`16/18`）：验证日历新建 FAB 定位（`[730,1870,1032,2038]`）、四类新建弹窗隐藏「去专注」、四类编辑弹窗（含已停用未完成待办）显示「去专注」、作业编辑器底部「删除 / 取消 / 保存」共存与二次确认取消/不删；2 项失败分别为 `assign_dialog_scrollable`（`1080×2374` 高屏弹软键盘后仍一屏放下，Compose 未暴露 `scrollable`）与跨午夜导致的 `cold_start_chain_jump`。
    - 续跑（`run_v2190_qa_resume.mjs`，`14/15`）：验证 `lastTrack = CHAIN` / `FREE` 两次 `force-stop` 冷启动直达日历点「去专注」（保持原视图、不自动开表、标签精确为 `日程 · QA_Event_1` / `截止 · QA_Task_1` 无重复且弹提示条）、`FocusBindDialog` 自动切 `截止` 芯片与 `截止 12/27 18:00` / `12/27 · 全天` 副标题、计时中与手动暂停中忙态拦截、正计时满 1 分钟结束回想弹窗「顺手勾选完成截止」与已完成截止/作业隐藏「去专注」、作业二次确认删除、测试专注记录清理及验收助手 `v69` 节可见。
  - **清理与收尾状态**：续跑漏删的 3 条（`QA_Event_1`、`QA_Task_AllDay`、`QA_Todo_1`）已通过 `cleanup_v2190.mjs` 经日历搜索全部删除；日历总览恢复基线 `日程 1 条 · 待办 1 条 · 作业 5 条`、`历史 32` 且保持展开；`focus_timer_prefs` 恢复 `lastTrack = CHAIN`、`status = IDLE`；`stay_on_while_plugged_in` 恢复 `0`；两次 `force-stop` 后掉线的 `MonitorAccessibilityService` 已由用户手动重开并确认恢复绑定（`PID 10424`、`crash` 缓冲区为空）。用户已确认验收通过（App 内 `acceptance.xml` 的 `v69` 人工勾选与 `v65` 剩余 3 项可在「设置 → 验收助手」日常顺手补勾）。PC 端 `%TEMP%\fr_qa_v2190\` 与 `.tmp-demo-v2190\` 均为仓库外/忽略临时文件，按需删除即可。
  - **踩坑记录**：① `FocusTimerViewModel.refreshLinkableOptions()` 构造 `FocusLinkableOptions` 时一度漏传 `tasks = tasks`，已在 Diff 复核中补齐；② `FocusTimerScreen` 与 `FocusSessionRow` 在 `label` 与 `linkedTitle` 同时非空时会拼接展示，外部「去专注」跳转须保持 `label = null`；③ 本机 Android 37 SDK 平台目录为 `D:\Sdk\platforms\android-37.0\`，`AppOpsManager.unsafeCheckOpNoThrow` 于 API 36 弃用；④ 排查顺带确认 `TodoEditorDialog.kt` 删除按钮目前同样无二次确认，本版按约定暂未改动；⑤ ADB 自动化跨午夜后 `force-stop` 会让日历默认落回当天，且展开已完成块后向上回滚不足易漏删顶部条目，续跑脚本需显式切回目标日期、切轨前显式切回「专注」Tab，清理测试数据优先走日历搜索；多次 `force-stop` 后 ColorOS 会关闭无障碍服务，收尾需核查并重开。
- **下一步**：
  - **推送远端（若尚未执行）**：`git push origin master --follow-tags`（推送 `v2.19.0` 标签将触发 `.github` Release 自动发布工作流）。
  - **新开会话规划 `v2.20.0+` 候选**：
    - **专注链叶子节点永久绑定（日程/截止/待办/作业，`DB v22 → v23`）**：在 `focus_chain_node` 新增 `linkedType` / `linkedId` / `linkedTitle` 3 个可空列（不建额外索引，备份维持 `SCHEMA_VERSION = 2`）；在当前节点卡与 `NodeEditorDialog` 复用 `FocusBindDialog` 绑定/解绑，计时默认继承叶子绑定，拆子后原绑定保留只读，完成态独立不静默联动；可选评估「叶子直接安排到日历」与「日历点去专注反向定位对应叶子」；提醒（`ReminderItemEntity`）因支持循环且完成态落 `reminder_occurrence`，暂缓或仅作只读挂接。
    - **既有待办延续**：全站 UI v3 设计系统 Token 落地（参考 `.tmp-ui-v3/theme-compare.html`）；AI 助手接入专注链完整树快照与节点/步骤级提案；AI 聊天记录（双表 + `filesDir/ai_images/`）纳入备份 ZIP；`TodoEditorDialog` 补齐删除二次确认；监控遮罩「去专注」入口（需评估 `DetectionHelper.kt` 状态机耦合与后台拉起限制）。

## v2.18.0：专注链 5D 导图、叶子步骤清单与验收助手改版（2026-12-24，**真机验收通过**，code 68）

> 承接 `v2.16.1` 定稿并细化的专注链结构重做（5D 导图与叶子步骤清单），**数据库迁移 `v21 → v22`**（3C 策略）；未触碰 `BillParser.kt`、`CampusCardOcrParser.kt`、`DetectionHelper.kt` 及两条固化通知渠道，暂未合并 UI v3 Token。按「一包一号」升至 **v2.18.0（versionCode 68）**，已覆盖安装 OPPO 真机（`3B163300JX500000`，`lastUpdateTime=2026-12-24 10:45:23`）并完成 ADB 端到端验收与人工手势/排版终审（`v68` `8/8` 全部通过）。

- **专注链 5D 导图与叶子步骤清单（核心重做）**：
  - **单活跃链与空态开局**：同时只允许 1 条活跃链，移除自动建默认链种子；支持结链完成或放弃后归档，并在 `ArchivedChainsDialog` 中只读查看缩进树结构与步骤或删除归档。
  - **导图画布（最多 4 层，含根）**：新增 `focustimer/data/FocusChainTreeLogic.kt`、`focustimer/ui/FocusChainMindmap.kt`、`focustimer/ui/FocusChainDialogs.kt`。折叠态固定 `208dp` 小窗，框内消费单指 2D 平移（不带动外层 `LazyColumn` 滚动），双击空白归位聚焦当前节点，单击节点浮出极简操作条（`+ 子节点` / `+ 同级` / `编辑` / `完成` / `删除`）；展开态全屏画布支持双指质心缩放（`0.55x–1.8x`）、「全景适应」与底部可折叠详情条。耗时与叶子完成数向上汇总；第 4 层隐藏「子节点」按钮；选中分支节点时禁用「开始专注 / 预约」并附「选下一节」快捷跳转。
  - **叶子内嵌步骤清单**：新增 `focustimer/ui/FocusChainChecklistCard.kt`。支持增改勾删；全部步骤勾选且节点未完成时提示「全部步骤已完成，标记本节完成？」（不静默完结）；计时、暂停或预约期间下方仍可直接勾选与新增当前叶子步骤；对已有耗时或步骤的叶子首次拆子时提示原耗时保留于父节点汇总、原步骤转为只读。
  - **隐藏已完成与交接推进**：折叠态与全屏态「隐藏已完成」开关同步（跨链记住偏好）；分支全完成时整支隐去，顶部进度与累计耗时仍按全量计算；全员完成时保留根节点并叠加柔和引导卡（「显示已完成 / 结链完成」）。就位确认弹窗置顶回显「上次交接」与「下一步」；回想弹窗支持勾选「顺手标记…已完成」（步骤全勾时默认勾选），保存后自动顺位切至下一未完成节点；侦查完成弹窗新增 `+ 子节点` 与 `+ 步骤` 快捷按钮。
  - **严格纪律可选且解耦**：「下必为例」改为可选开关（**默认关闭**，新建/编辑专注链可切换）。关闭时暂停超时、提前结束倒计时、放弃或取消预约不触发裁决，`FocusTimerNotification` 同步在非严格模式下恢复暂停/结束操作；开启后裁决仅约束单节，**不清空已完成节点**。
- **数据库迁移与备份兼容（`DB v21 → v22`）**：
  - `FocusBookDatabase.kt` 新增 `MIGRATION_21_22` 与 `FocusChainNodeEntity`：`focus_chain` 新增 `status`、`archivedAt`、`selectedNodeId`、`strictDisciplineEnabled` 4 列；新建 `focus_chain_node` 表并仅声明 `index_focus_chain_node_chainId (chainId)` 索引；`focus_timer_session` 新增可空 `nodeId` 列。
  - 按 **3C 策略**清空旧 `focus_chain` 表确保空态开局，**完整保留** `focus_timer_session`、`focus_chain_precedent` 与 `focus_checkin_goal`。
  - `BackupRepository.kt` 维持 `SCHEMA_VERSION = 2`，新增可空 `focusChainNodes` 字段，并归一化兼容旧备份缺失 `status` 或多条活跃链冲突。
- **AI 助手兼容（4B 方案）**：
  - `ai/FocusProposalHandlers.kt` 专注上下文快照仅展示进行中的活跃链（无活跃链时注明 `专注链：暂无进行中的专注链`，不喂入归档链）；`focus_chain` 修改提案在无活跃链或目标为归档链时直接拦截报错，不再自动创建默认链。完整树快照与节点级提案延后至后续版本。
- **验收助手排版改造与长期规范**：
  - `settings/acceptance/AcceptanceDialog.kt` 按**方案 B** 改造：三类行包裹为圆角 `12dp`、`surfaceContainerLow` 小卡容器，间距 `8dp`；标题 `FontWeight.Medium`，说明与 AUTO 详情采用 `onSurfaceVariant` / `18sp` 行高；三类行统一 `Alignment.Top` 与左侧 `36dp × 22dp` 锚定槽（`Checkbox` 传 `onCheckedChange = null` 消除错位与重复播报）；当次打勾降透明 `alpha(0.55f)` 不跳动；新增 `AcceptanceHintText` 按 `；`/`;` 自动拆为悬挂缩进短点；保留箭头专属折叠热区与退出重进收起定稿。
  - `settings/acceptance/AcceptanceConfig.kt` 的 `v68`（8 项）改写为简洁、中性的 QA 口径（动作 + 预期结果，`；` 分隔，保留「叶子」等界面既定术语，不写字段名/像素值/测试类名），条目 `id` 不变；同步写入 `AGENTS.md` 长期纪律。
- **文字清单与复核回改**：
  - 新增 `docs/text-audit/v2.18.0-新增与更改文字.md`（共 128 条），已按复核意见回改 **37 处**（其余 91 处保持）；保留「叶子」称呼，空态去掉重复「推进」，「可执行节点」改为「待完成」；标头已回填 `已复核（2026-12-24）：已回改 37 处，其余 91 处保持`。
- **版本、单测与构建（日志 `%TEMP%\fr-gradle-v2180-r3.log`）**：
  - `app/build.gradle.kts` 升至 `versionCode = 68`、`versionName = "2.18.0"`；`AcceptanceStateChecker.kt` 同步 `EXPECTED_DB_VERSION = 22`；新增 `FocusChainTreeLogicTest.kt` 并同步 `FocusTimerLogicTest.kt`、`ProposalRegistryTest.kt`、`AcceptanceConfigTest.kt`、`AcceptanceStateCheckerTest.kt`。
  - 串行 `:app:testDebugUnitTest :app:assembleDebug`（`BUILD SUCCESSFUL in 49s`）：**34 套件 / 188 例全绿**（0 失败 / 0 错误 / 0 跳过），**0 编译错误 / 0 编译警告**（仅 1 行既有 AGP 实验选项提示）；APK `75,932,071 B`（`2026-12-24 01:48:12`）。
- **真机装机、验收与踩坑记录（2026-12-24，OPPO `3B163300JX500000` / PLJ110）**：
  - `01:36:46` 首次覆装；因尚未提交打标，改完验收助手方案 B 排版与 QA 文案后采用同号覆装（`lastUpdateTime=2026-12-24 10:45:23`），全程 `PID = 11431` 存活未重启、`crash` 缓冲区为空、`MonitorAccessibilityService` 保持绑定运行。
  - ADB 端到端脚本（`%TEMP%\fr_qa_v2180\`）依次验证 DB 迁移与索引、空态/建链、清单 CRUD 与计时中增步骤、拆子保留只读、分支禁计、导图 4 层限制与小窗防误滚、1 分钟正计时回想与交接回显、隐藏已完成整支联动与全员完成引导卡、严格纪律预约裁决（不清空已完成节点且不新增判例）、1 分钟侦查快捷加步骤（`+ 子节点` / `+ 步骤` 同行对齐 `dy=0`）、结链归档只读查看与删除，全部通过且截图文字重叠检测为 **0**。测完已通过 UI 清理全部测试链、归档与 2 条测试专注记录，恢复 `scoutMinutes=5`、`hideCompletedNodes=false`、`stay_on_while_plugged_in=0` 与 `/sdcard/qa_*`（DB 与基线一致：`chains=0, nodes=0, sessions=0, precedents=1, goals=1`）。用户已人工补测全屏双指缩放、双击空白归位与排版观感，验收助手 `v68` `8/8` 全部通过。
  - **踩坑记录（UI 自动化）**：ADB `input text` 弹软键盘会顶高弹窗、勾选全部步骤弹出提示条会顶低输入框、折叠导图 `208dp` 小窗会拦截起点落在窗内的上下滑动；后续编写脚本需在状态变化后重新 `dumpUi()`，并将 `LazyColumn` 回顶滑动起点压在导图小窗下方。
  - **收尾备注**：PC 端 `%TEMP%\fr_qa_v2180\` 保留了验收基线备份与截图（不在 Git 仓库内，按需删除即可）。
- **下一步**：另开新会话推进全站 UI v3 设计系统 Token 落地（参考 `.tmp-ui-v3/theme-compare.html`），或扩展 AI 助手对专注链完整树快照与节点级提案的支持。

## v2.17.0：AI 助手专注支持与上下文切回修复（2026-12-23，**真机验收通过**，code 67）

> 承接 `v2.16.1` 定稿的 AI 助手专注支持方案；**不改数据库表结构（维持 DB v21）**，未触碰 `BillParser.kt`、`CampusCardOcrParser.kt`、`DetectionHelper.kt` 及两条固化通知渠道，不动 `v2.18.0` 专注链结构重做。按「一包一号」升至 **v2.17.0（versionCode 67）**，已从 `v2.16.0（code 65）` 直接跳升覆装 OPPO 真机（`3B163300JX500000`，`lastUpdateTime=2026-12-23 13:44:18`）并完成真机验收（`v67` `7/7`、`v66` `5/5`；顺手补验 `v65` 至 `4/7`）。

- **根因修复：专注页发消息后切回「监控」与全局快照偏差**：
  - **根因**：`AiSessionRepository` 入库 `contextModule?.name` 为 `"FOCUS"`，但 `AiChatViewModel.parseContextTab` 此前在同一 `firstOrNull` 中忽略大小写同时比对 `name` 与 `route`；因 `MONITOR("focus", "监控")` 排在 `FOCUS("focusPlaceholder", "专注")` 之前，回读 `"FOCUS"` 误命中 `MONITOR.route` 并在第 2 轮起把 `"MONITOR"` 回写覆盖 DB。
  - **修复**：`ai/AiModels.kt` 新增 `AiContextTab.fromRaw(raw)`（先精确匹配枚举名，再精确匹配路由，最后才忽略大小写兜底），`AiChatViewModel.parseContextTab` 切至 `fromRaw`。仅发过 1 轮的历史会话自动恢复为「专注」；已发 2 轮及以上被覆写为 `"MONITOR"` 的旧会话手动点胶囊切回即可（不改库）。
  - **关联隐患修复**：`AiContextSnapshot.activeTab` 与 `ContextSnapshotBuilder.build` 改为可空，`AppContainer.kt` 移除 `contextModule ?: AiContextTab.MONITOR` 回退，全局对话快照正确标注「当前页面: 全局」。
- **专注数据快照与 `<user_data>` 防注入隔离**：
  - `ai/FocusProposalHandlers.kt` 新增 `FocusContextSnapshotBuilder`（限长 `1500` 字、单条回想截断 `60` 字）：包含实时状态（含空闲/计时/暂停/预约/待休息/待裁决）、今日有效专注总时长与次数、专注链（`#N`/`#A` 只读展示、就位提示、默认模式/时长、计入打卡）、每日打卡项（进度与连胜）、最近 `8` 条已完成记录（含一句话回想）。
  - `core/di/AppContainer.kt` **仅在选中 `AiContextTab.FOCUS` 上下文时**拉取近 90 天记录构建快照；`ai/AiPromptBuilder.kt` 抽出 `escapeUserDataTags`，`ai/AiChatPromptBuilder.kt` 将 `focusContextBlock` 单独包裹 `<user_data>` 并转义嵌套标签（避免被用户输入 2000 字截断影响）。
- **4 项专注提案（`ProposalRegistry`）与微调弹窗**：
  - 新增 `ai/FocusProposalHandlers.kt` 并在 `AppContainer.kt` 注册，同步扩展 `ai/AiProtocolModels.kt`（4 个 `TYPE_FOCUS_*` 常量 + `CODE_TIMER_BUSY`）、`ai/AiChatPromptBuilder.kt`、`ai/AiProposalCard.kt`（徽标/摘要/4 个 `AlertDialog` 微调弹窗）与 `ai/AiFullScreenChat.kt` / `ai/AiChatViewModel.kt`（透传 `checkinGoals`）：
    1. **补录专注记录（`focus_session`）**：仅支持新增，校验时长 `1–1440` 分钟且开始时间不晚于当前时间，支持 4 秒撤销删除，不加主链 `#N`。
    2. **每日打卡项（`focus_checkin_goal`）**：支持新增与修改（名称非空、门槛 `1–720` 分钟），禁止删除；4 秒撤销支持删新建或还原修改前快照。
    3. **专注链常规设置（`focus_chain`）**：仅支持 `update`，仅改名称/就位提示/默认模式/默认时长/计入打卡项 5 项；忽略并提示禁用计数键；**回滚时先重读数据库最新行**，仅还原 5 个字段，绝不覆盖窗口期内可能变化的 `#N`/`#A` 计数。
    4. **准备专注（`focus_prepare`，方案 B 预填跳转）**：新增 `focustimer/ui/FocusTimerNavigation.kt`，复用 `AiAssistantNavigation` + `ShellNavigation` 跳回专注页；`FocusTimerViewModel.applyPrefill` 仅预填视图/自由计时参数/草稿标签与绑定事项，**不自动开表、不覆写专注链默认配置**；侦查/预约跳转后弹底部提示条引导点击对应按钮；进行中/预约/待裁决/**待休息**态均拦截提示。卡片仅含该项时确认按钮显示「确认并前往 / 准备中…」，确认后直接关闭 AI 页跳转且不弹 4 秒撤销条；混选 ①②③ 时先落库再跳转并提示已写入数量，回滚仅清空未消费预填。
  - **硬红线**：Prompt 与 Handler 双重约束禁止修改或清零 `#N`/`#A`、禁止代选或绕过「下必为例」裁决、禁止直接删除历史记录/打卡项/判例。
  - `focustimer/data/FocusTimerRepository.kt` 补充 `loadAllChains`、`loadAllCheckinGoals`、`findCheckinGoal`（复用既有 DAO）。
- **文字清单与复核回改**：
  - 新增 `docs/text-audit/v2.17.0-新增与更改文字.md`（共 96 条），预填 19 处精简/口径统一建议稿并经用户全部采纳（其余 77 处保持），已原位回改 `AiProposalCard.kt`（5 处）、`FocusProposalHandlers.kt`（10 处，并顺手修正清单 1 处原文列）与 `FocusTimerViewModel.kt`（4 处），标头回填 `已复核（2026-12-23）：已回改 19 处，其余 77 处保持`。全仓 `app/src` 检索 19 处旧文案命中 **0** 处。
- **版本、验收与单测**：
  - `app/build.gradle.kts` 升至 `versionCode = 67`、`versionName = "2.17.0"`。
  - `settings/acceptance/AcceptanceConfig.kt` 追加 `v67`（`2.17.0`）节（1 AUTO `CHECK_DB` + 6 MANUAL）；`AcceptanceConfigTest.kt` 同步 `current.versionCode = 67L` 与 `byVersionCode(67)`。
  - `AiBaseTest.kt` 新增 `fromRaw` 防碰撞与全局/专注快照 `<user_data>` 隔离用例（+2）；`ProposalRegistryTest.kt` 新增 4 项专注提案校验/撤销/计数保护/忙态拦截与快照构建用例（+1）。
- **构建与单测（日志 `%TEMP%\fr-gradle-v2170.log`）**：
  - 串行 `:app:testDebugUnitTest :app:assembleDebug`（`BUILD SUCCESSFUL in 4m 21s`，48 tasks：18 executed / 30 up-to-date）：单测 33 套件 / **184 例全绿**（0 失败 / 0 错误 / 0 跳过）；APK `74,812,689 B`（`2026-12-23 11:40:53`）；**Kotlin 编译警告与错误为 0**（仅 3 行 Gradle/AGP 既有选项提示）。
  - **踩坑记录**：经 Desktop Commander Remote MCP 对大文件 `AiProposalCard.kt` 执行单次超大 `edit_block`（~680 行）可能在中继排队超时失败；改用多次串行 `write_file(mode="append")` 分块追加并校验定义唯一性后稳定落盘。
  - **真机装机与验收（2026-12-23，OPPO `3B163300JX500000` / PLJ110）**：
    - 直接由 `v2.16.0（65）` 跳升覆装 `v2.17.0（67）`（`Success`，`lastUpdateTime=2026-12-23 13:44:18`），无崩溃日志，更新自检 PASS（4 项）、通知渠道 `18/18`、`MonitorAccessibilityService` 已启用。
    - **`v2.17.0（67）` 验收助手 `7/7`**：`v67_db_ok`（AUTO，`user_version=21`）、`v67_context_fix`（2 轮对话、切换参考日期至明天、历史抽屉重进均保持「专注」，新建重置为「专注 · 今天」）、`v67_snapshot_and_log`（快照读取准确；补录卡片、微调弹窗与 4 秒撤销均通过；`23:50` 未来时间由 AI 模型层拒答，客户端表单红字由单测覆盖）、`v67_goal_and_chain`（新建打卡项与改专注链提示/时长合并卡、微调弹窗与 4 秒撤销均通过；清零 `#N/#A` 被拒）、`v67_prepare_jump`（专注 `45:00` + `物理作业` 与 5 分钟侦查意图「确认并前往」预填跳转、底部引导条及不自动开表均通过；侦查运行态下忙态 `忙` 标签与 `计时中，请先结束当前专注` / `确认写入（0 项）` 拦截通过；预约/待休息/待裁决忙态及预约引导由 `ProposalRegistryTest` 单测兜底）、`v67_text_audit`、`v67_tests`。
    - **`v2.16.1（66）` 验收助手 `5/5`**：空闲态与侦查运行态点击顶栏「专注」正常弹出「用法速查」、副标题/空白不误触、轨道卡片无新增常驻小字，全部条目已勾选。
    - **`v2.16.0（65）` 验收助手 `4/7`**：本轮顺手补验 `v65_ready_confirm`（默认开关 `chain=true / free=false`、编辑弹窗字段「就位提示（选填）」、就位确认弹窗与取消保持 `IDLE`、设置开关可见；触发一次性空白名单提示并点选「仅息屏专注」，`emptyWhitelistPrompted` 变为 `true`）。剩余 3 项（`v65_segmented_progress`、`v65_scout_task`、`v65_reflection_and_switch`）因需肉眼查看或真实等待，留待日常使用顺手验收。
    - **观察记录**：输入包裹 `<user_data>` 后，偏机械的英文协议指令句式（如 `Generate 3 proposals: ...`）可能被 `deepseek-flash` 误判为注入并拒答；改用自然第一人称口语正常生成提案。后续若日常中文对话出现误拒再调优 `AiChatPromptBuilder`。
    - **收尾状态**：已删除测试 AI 会话（保留原有真实会话）、还原专注配置为 `FREE / STOPWATCH / 25 分 / 不计入` 并清空草稿标签；确认 `stay_on_while_plugged_in = 0`、`TIMER_STATUS = IDLE`、无障碍服务保持启用，并清理 `.tmp-accept-v2170` 及手机 `/sdcard` 临时文件。
- **UI 改版前期调研与原型（2026-12-23，仅只读排查 + 临时原型，未改 Kotlin 代码）**：
  - **现状摸底**：全仓 78 处弹窗（`AlertDialog` 43 / 自定义 `Dialog` 31 / `DatePickerDialog` 4，`ModalBottomSheet` 0）；`TopAppBar` 0、`OutlinedCard` 0、`FilterChip` 99、硬编码 `Color(0x...)` 103 处；`core/ui/` 仅 4 文件，`Theme.kt`（64 行）缺少 `Shapes` 与 `Typography`；圆角散落十余种尺寸；底栏 6 Tab 偏挤，顶栏滚动行为与 `✨` 位置不统一（记账/日历副标题仍为静态说明）；`AssignmentEditorDialog` 编辑态无「取消」且 `dismissButton` 为无确认直接删除。
  - **3 合 1 离线对比原型**：已生成 `.tmp-ui-v3/theme-compare.html`（已过 `node --check`，未提交，双击离线打开），支持 A/B/C 三列并排与单机精看、亮/暗色、`390px/360px` 宽度、方案 B 动态色模拟（绿/莫兰迪蓝/暖陶土）、专注/记账/AI 对话/组件总览与 6 Tab 底栏联动，以及 `BottomSheet` vs 居中 `AlertDialog` 对比：
    - **A · 温润纸墨（Paper & Ink，推荐）**：暖纸底 `#F7F6F2` / 暖炭黑 `#151412` + 鼠尾草深绿 `#2F5D46`（暗 `#8CC0A3`），默认关 `dynamicColor`，`1dp` 细描边零阴影，圆角 `8/14/20/999dp`，底栏顶部 `2×16dp` 短指示条。
    - **B · 清透色调（Soft Tonal）**：保留原生 `dynamicColor`，零描边靠 `Lowest/Low/High` 底色差区分，圆角 `10/18/24/999dp`，底栏窄胶囊指示器（改造最小、风险最低）。
    - **C · 冷冽网格（Mono Grid）**：黑白灰高对比 + 单一冷松绿强调 `#0F766E`（暗 `#2DD4BF`），去列表卡片外壳，圆角 `6/10/16/999dp`，`56–60dp` 零胶囊薄底栏（需真机多轮像素微调）。
  - **红线与顺序建议（待新会话拍板）**：**勿碰**强提醒大卡（`RemoteViews` XML，防 ColorOS 撤卡）、4 张桌面小组件（Glance）、已验证手势/动画（拖动让位双模式、AI 避开左边缘 `36dp` 右滑抽屉、日视图切日回顶、`CollapsibleCard` 整卡热区与默认波纹、专注顶栏无水波纹隐藏入口）及既有业务/文案禁区。建议顺序：拿到数据线先覆装 `v2.17.0` 补勾 `v66/v67` 并截全页亮暗基准图 → 新会话拍板风格并落地 `core/ui/theme/` 共用 Token（`Shapes` / `Typography` / `LocalFocusSemanticColors`）、统一 `PageHeader`（`✨` 恒最右）与高危弹窗修复 → 配合 `v2.18.0` 专注链导图重做落地新视觉，其余模块按切片翻新；版本号待定（纯视觉顺延 `v2.19.0+`，若合体为全站视觉 + 导图 + 信息架构换代再启用 `v3.0.0` 并同步更新 `AGENTS.md`）。
- **下一步**：另开新会话推进 `v2.18.0（code 68）` 专注链结构重做（详见下方 `v2.16.1` 节已定稿方案），或先新开会话基于 `.tmp-ui-v3/theme-compare.html` 拍板 UI 设计系统 Token。

## v2.16.1：专注页标题隐藏入口与用法速查弹窗（2026-12-22，**已随 v2.17.0 跳升验收通过**，code 66）

> 承接 `v2.16.0` 留待后续的轻交互；**不改数据库表结构（维持 DB v21）**，未触碰 `BillParser.kt`、`CampusCardOcrParser.kt`、`DetectionHelper.kt` 及两条固化通知渠道，轨道卡片无新增常驻小字。按「一包一号」升至 **v2.16.1（versionCode 66）**，因未带数据线暂未覆装真机（OPPO `3B163300JX500000` 仍停留在 `v2.16.0 / code 65`），先行提交打标收尾；后续拿到数据线后可直接跳升覆装 `v2.17.0（code 67）`（两版均维持 `DB v21`），并在验收助手中一并补勾 `v66` 节。

- **无水波纹隐藏入口与速查弹窗**：
  - `focustimer/ui/FocusTimerScreen.kt`：新增 `showGuideDialog` 状态；仅给顶栏 `Text("专注")` 挂 `Modifier.clickable(interactionSource = ..., indication = null)`（无按压灰底或水波纹，点副标题或空白处不误触）；挂载 `FocusGuideDialog`，并加 `!runtime.status.isPendingVerdict` 保护，避免与强制裁决弹窗叠层。
  - `focustimer/ui/FocusTimerDialogs.kt`：新增 `FocusGuideDialog(scoutMinutes, onDismiss)`，沿用 `AlertDialog` + `verticalScroll` 风格，分「怎么选 / 按钮区别 / 顺手提示」三组，侦查分钟数随设置动态同步，底部单按钮「知道了」。
- **文字清单与复核回改**：
  - 新增 `docs/text-audit/v2.16.1-新增与更改文字.md`（共 13 条），按简化原则预填 7 处建议稿并经用户全部采纳（其余 6 条保持），已原位回改 `FocusTimerDialogs.kt` 并回填标头 `已复核（2026-12-22）：已回改 7 处，其余 6 处保持`。
  - 全仓检索 `app/src` 旧文案命中 **0** 处，无受影响单测断言；弹窗排版核查无挤压、截断或空容器风险。
- **版本、验收与单测**：
  - `app/build.gradle.kts` 升至 `versionCode = 66`、`versionName = "2.16.1"`。
  - `settings/acceptance/AcceptanceConfig.kt` 追加 `v66`（`2.16.1`）节（1 AUTO `CHECK_DB` + 4 MANUAL），同步 `v66_guide_hidden_entry` 提示中的弹窗标题为「用法速查」。
  - `settings/acceptance/AcceptanceConfigTest.kt` 同步 `current.versionCode` 为 `66L` 并补齐 `byVersionCode(66)` 断言。
- **构建与单测（日志 `fr-gradle-v2161.log`）**：
  - 串行 `:app:testDebugUnitTest`（33 套件 / **181 例全绿**，0 失败 / 0 错误 / 0 跳过，2m 16s）与 `:app:assembleDebug`（21s，APK `74,714,385 B`，`2026-12-22 09:16:01`）均 `BUILD SUCCESSFUL`，**编译警告与错误为 0**。
  - **装机与验收**：已于 `2026-12-23` 随 `v2.17.0（code 67）` 直接跳升覆装真机完成验收，`v66` 节 `5/5` 全部勾选（详见上方 `v2.17.0` 节）。
- **留待后续（已定稿，另开新会话按顺序实现）**：
  - **`v2.17.0（code 67）` AI 助手专注支持**（保持 `DB v21`）：
    - **问题排查与修复**：修复「从专注页点 `✨` 进入显示正确，发完消息变成监控，且生成的提案也是日历」的问题（优先排查 `AiSessionEntity` / `AiSessionRepository` / `AiChatViewModel` / `AiModels` 空会话首次入库与回读时的枚举映射或回退）。
    - **专注数据快照**：选中专注上下文时注入轻量快照（沿用 `<user_data>` 防注入隔离），包含实时状态（空闲/专注中/预约中/待裁决）、今日有效专注总时长与次数、每日打卡项（名称/累计与目标分钟数/是否达标/连胜天数）、专注链（主链 `#N`、预约链 `#A`、就位提示、默认模式与时长）、最近 5–10 条已完成记录（含一句话回想）。
    - **4 项提案（`ProposalRegistry`）**：① 补录专注记录（新增，校验时长 ≥1 分钟且开始时间不晚于现在，支持 4 秒撤销）；② 每日打卡项（新增/修改，名称非空、门槛 1–720 分钟，修改保留旧快照支持撤销）；③ 专注链常规设置（修改，仅改名称/就位提示/默认模式与时长/计入打卡项，支持撤销）；④ 准备专注/侦查/预约（**方案 B：预填跳转，不自动开表**，仅把建议视图/模式/标签/绑定事项带回专注页，进行中/预约/待裁决态拦截提示，与后续专注页改版解耦）。
    - **硬红线与文案**：禁止通过 AI 提案修改或清零 `#N`/`#A` 计数、禁止代选或绕过「下必为例」裁决、禁止直接删除历史记录/打卡项/判例；本版需新建 `docs/text-audit/v2.17.0-新增与更改文字.md`，先复核文案再统一构建。
  - **`v2.18.0（code 68）` 专注链结构重做**（需 DB 迁移，新增含 `parentId` 的节点表；交互原型见 `v2.16.1` 会话生成的 `mindmap-demo-1-final.html`）：
    - **单条活跃链**：同时只允许存在一条活跃任务（由早先的多链并行改定为单链），结链完成或放弃后再开下一条（支持查看归档）；与「每日打卡」明确分工。
    - **树状结构与混合生成**：限 3 层，既可预拆也可边做边追加（5 分钟侦查结束可顺手挂出初始子节点）；计时落到末端叶子节点，耗时与进度向上汇总（已计时节点再拆子节点时原耗时保留在父节点汇总中）。
    - **交互形态（搭配 1）**：只拖动视角、不手动拖节点位置（算法自动平滑重排）。**折叠态**为固定高度（约 180–220dp）的可自由拖动导图小窗（与主计时区同处首屏，框内 2D 平移避免与外层 `LazyColumn` 冲突，双击空白归位，单击节点浮出极简工具条新建）；**展开态**为支持双指缩放、全景适应与底部悬浮详情条的全屏导图画布。
    - **可隐藏已完成节点**：折叠态与全屏态开关同步；整支联动隐藏（分支下全完成时整支隐去）；隐藏时自动取消选中已完成节点，进度与耗时始终保持全量真实数据；全员完成时保留根节点并显示柔和引导卡片防空屏（附「显示已完成」与「结链完成」）。
    - **交接与推进**：解耦「节点完成」与「单次计时结束」（1 对多关系）；上一节「一句话回想」置顶回显到「就位确认」作为交接棒；回想弹窗支持勾选「本节已完成」并默认顺位推进至同分支下一未完成节点。
    - **纪律可选且解耦**：「下必为例」严格约束改为可选开关（默认关），仅约束单节纪律，不清空已完成节点的真实进度。
  - **历史待办与观察项**：储君继承制、RSIP 国策树继续延后，视新版专注链实际体验再定留砍；低摩擦触发入口（日历/待办/作业直达、监控遮罩跳转等）后续按需评估。

## v2.16.0：心流正反馈与 5 分钟侦查任务（2026-12-20，**已装机并确认提交收尾**，code 65）

> 聚焦「专注」模块低门槛启动与心流正反馈；**不改数据库表结构（维持 DB v21）**，未触碰 `BillParser.kt`、`CampusCardOcrParser.kt`、`DetectionHelper.kt` 及两条固化通知渠道。按「一包一号」升至 **v2.16.0（versionCode 65）**，已覆盖安装 OPPO 真机（`3B163300JX500000`），用户确认暂不叠加新入口、先行提交打标收尾并继续在真机上试用（验收助手 `v65` 节可在日常使用中补勾）。

- **5 分钟侦查任务（默认 5 分钟，设置可调 1–15 分钟）**：
  - 在「专注链」与「每日打卡」空闲态各增 `{n} 分钟侦查` 入口，跳过就位确认与空白名单提示，不接管监控预设；运行中跳过无障碍自动暂停、不设暂停超时、不显示番茄轮次，通知栏支持暂停与结束。
  - **结算口径**：不加主链 `#N`，提前结束或放弃不触发「下必为例」裁决（满 1 分钟按普通记录保存；仅在「每日打卡」视图开启时计入当前打卡项）；自然完成后弹出 `FocusScoutDoneDialog`（`开始正式专注` / `再侦查一轮` / `先结束`）。
- **就位确认**：
  - 点击「开始专注」后弹出 `FocusReadyConfirmDialog`（专注链先过空白名单提示；展示专注链指令提示或默认动作，确认按钮 `准备好了，开始专注`）；专注链**默认开启**、每日打卡**默认关闭**，可在「计时与监测设置」中分别开关。
  - 同步将专注链编辑弹窗的 `启动仪式提示（选填）` 改为 `就位提示（选填）`（主卡片 `指令提示：` 保持不变）。
- **一句话回想 + 交替学习切科提示**：
  - `FocusTimerSessionDao` 新增 `updateReflection` 与 `loadRecentCompleted`，复用现有 `focus_timer_session.reflection` 字段。
  - 仅在倒计时自然完成或正计时满 1 分钟正常结束时弹出 `FocusReflectionDialog`（支持 `跳过`）；若本次绑定了未完成待办/作业，「顺手勾选完成」勾选框**合并进同一张弹窗**，避免连弹两层。
  - 连续完成 2 轮及以上同一主题/事项（忽略 `未分类`）时，在弹窗顶部展示轻量切科提示；今日记录与历史记录行下方自动显示 `回想：{reflection}`。
- **每日打卡分格进度条**：
  - 将「每日打卡」卡片原平滑 `LinearProgressIndicator` 改为按**每 5 分钟一格**动态拆分的分格进度条，限制 **3–12 格**（15 分 = 3 格、30 分 = 6 格、超过 60 分上限 12 格），当前格按比例填充。
- **兼容性、工程清理与文案清单**：
  - **旧配置兼容**：旧版 JSON 缺少新字段时，`scoutMinutes` 从 `0` 安全回退为 `5`，`chainReadyConfirmEnabled` 采用可空布尔 `Boolean? = true` 避免 Gson 静默反序列化为 `false`；回想弹窗与侦查完成弹窗状态均已持久化到 `FocusTimerStore`。
  - **弃用警告清零**：`FocusTimerScreen.kt` 与 `FocusTimerDialogs.kt` 两处 `Icons.Outlined.Label` 替换为 `Icons.AutoMirrored.Outlined.Label`。
  - **版本、验收与单测**：`app/build.gradle.kts` 升至 `65 / 2.16.0`；`AcceptanceConfig.kt` 追加 `v65` 节（1 AUTO + 6 MANUAL）；`AcceptanceConfigTest.kt` 同步 `65L` 并补齐 `byVersionCode(64/65)`；`FocusTimerLogicTest.kt` 新增 4 组纯逻辑用例（分格进度、切科提示、侦查结算、旧配置回退）。
  - **文字清单**：新增 `docs/text-audit/v2.16.0-新增与更改文字.md`（共 32 条），已按用户复核回改 2 处（`准备好了，开始专注`、`例：刚搞懂了什么、哪里不会、下次从哪继续`）并同步 `AcceptanceConfig.kt` 提示及已复核标头。
- **构建与装机**：
  - 串行 `:app:testDebugUnitTest`（33 套件 / **181 例全绿**，0 失败 / 0 错误 / 0 跳过）与 `:app:assembleDebug`（APK 74,698,005 B）均 `BUILD SUCCESSFUL`，**编译警告与错误为 0**；`adb -s 3B163300JX500000 install -r` 覆装成功（`lastUpdateTime=2026-12-20 20:41:33`）。
- **留待后续**：
  - 用户已定稿的下一项轻交互：**单击顶栏「专注」标题（无水波纹）打开用法速查弹窗，不在轨道卡片加常驻小字**（本版未写入，后续另开 `v2.16.1 / code 66` 落地）。
  - 试用期重点观察「想不到用」与「界面复杂度」痛点，后续优先评估低摩擦触发入口（日历/待办/作业直达、每日轻量提醒、监控遮罩跳转）与首页减法；多条专注链管理/储君继承制、RSIP 国策树继续延后。

## v2.15.1：专注模块文字清单复核回改与排版核查（2026-12-20，**真机验收通过**，code 64）

> 承接 `v2.15.0`（code 63，同轮合入提交）的文案复核与排版打磨；按「一包一号」升至 **v2.15.1（versionCode 64，DB v21）**，已覆盖安装 OPPO 真机（`3B163300JX500000`），用户已确认真机验收通过。严格遵守红线，未触碰 `BillParser.kt`、`CampusCardOcrParser.kt`、`DetectionHelper.kt` 及拖动让位双模式代码。

- **v2.15.0 核心落地（code 63，同轮合入提交）**：
  - **双系统并行**：底栏保持 6 Tab 与 `focusPlaceholder` 路由不变（顶部保留 `✨`、底部无新增常驻栏）；「专注」Tab 落地为 **「专注链」**（主链 `#N` 跨天不归零、15 分钟预约链 `#A`、略宽松「下必为例」判例库支持编辑/删除）与 **「每日打卡」**（多邻国式连胜火焰 + 本周 7 天点阵 + 多打卡项 CRUD，默认预置「学习」15 分；专注链默认不计入打卡，可多选），记住上次停留视图并在有进行中计时/预约时自动跳回。
  - **无障碍自动监测**：不碰 `DetectionHelper.kt`，在 `MonitorAccessibilityService` 独立追踪含本应用包名的 `lastForegroundPkgForTimer` 并监听 `ACTION_SCREEN_OFF` / `ACTION_USER_PRESENT`；支持白/黑名单双模切换、桌面/时账/锁屏默认放行、首次空白名单弹窗提示、15 秒宽限回溯扣除、每次切出提醒、自动暂停不撤监控预设、单次 3 分 / 整轮 15 分双上限与超时裁决；修复初稿 6 处 Bug（含顺手打卡持久化、暂停刷新预设 `activeUntil`、恢复归属校验、轮次显示、弹窗滚动与补录时间校验、待休息继续兜底与时长截断）。
  - **通知与数据库（DB v20→v21）**：复用固化渠道 `focus_timer_ongoing`（**「专注计时常驻」**，`92_001`）与 `focus_timer_done`（**「专注到点提醒」**，`92_002` + 切出提醒 `92_003`），渠道数 `16 → 18`，精确闹钟 `45001`，接 `PageDisplayConfig.Page.FOCUS` 静默闸门且不进 `isStrongReminderId`；新增 `focus_timer_session`、`focus_chain`、`focus_chain_precedent`、`focus_checkin_goal` 与 `MIGRATION_20_21`（索引严格对齐实体）；`BackupRepository` 维持 `SCHEMA_VERSION = 2` 以可空字段兼容旧备份。
  - **统计与绑定**：新增绑定日程/待办/作业与完成后顺手打卡弹窗、手动补录与历史弹窗；统计页新增「专注」芯片及 3 张折叠卡（查询起点放宽规避每月 1 号缺昨日与连胜截断，多打卡按记录去重）。
- **v2.15.1 文案复核与升号（code 64）**：
  - 按 `docs/text-audit/v2.15.0-新增与更改文字.md` 完成首批 54 条（56 处字面量）回改与二次 10 处回改（`手动暂停计时`、`继续专注计时`、`放弃本次专注`、`指令提示`、`自动衔接下一阶段`、3 处示例与统计空态），两条固化渠道名保持、渠道描述 276 行按用户确认暂不改，清单已重新生成并回填已复核标头。
  - `app/build.gradle.kts` 升至 `64 / 2.15.1`；`AcceptanceConfig.kt` 追加 `v63` / `v64` 节；`AcceptanceStateChecker.kt` 同步 `EXPECTED_DB_VERSION = 21` 与 18 渠道；`AcceptanceConfigTest.kt` 同步 `64L`；新增 `FocusTimerLogicTest.kt`。
- **构建与验收**：
  - 全量 `:app:testDebugUnitTest`（33 套件 / **177 例全绿**）与 `:app:assembleDebug`（APK 74,665,237 B）均 `BUILD SUCCESSFUL`；`adb -s 3B163300JX500000 install -r` 覆装成功，真机验收通过（装机后需重开无障碍服务）。
- **留待后续**：v2.16.0 规划多条专注链管理/储君继承制、5 分钟侦查任务、每日目标分格进度条、启动前准备仪式、一句话回想与交替学习提示；v2.17.0+ 评估 RSIP 国策树；其余既有非禁区弃用警告（含 `Icons.Outlined.Label` 两处）顺手清理。

> **版本改名（2026-11-14，用户定稿）**：桌面小组件系列并入 2.9.6 一个版本号，
> 按卡分字母——原 v2.9.6→**v2.9.6(A)**（A 今日总览卡）、v2.9.7→**v2.9.6(B)**
> （B 快捷打卡卡）、v2.9.8→**v2.9.6(C)**（C 今日课表卡）、v2.9.9→**v2.9.6(D)**
> （D 今日摘要卡）。versionCode 不变（29/30/31/32），历史提交不改。

> **验收流程定稿（2026-12-07，用户拍板）**：之后**每次版本验收都调用 App 内「验收助手」**
> （设置 → 验收助手）。发版时在 `AcceptanceConfig.checklists` 追加本版本清单节
> （MANUAL 项 + 该版本所需触发器），装机后用页面状态核查 / 手动触发器 / 打勾导出
> 替代连电脑逐项手查；logcat/dumpsys 技术抽查只在助手读数存疑时做补充。

> **装机后提醒（2026-12-13，用户定稿）**：**每次装机完成，主动提醒用户复核本版本
> 文字清单**（docs/text-audit/vX.Y.Z-新增与更改文字.md：「原文|新文|位置」，
> 空=保持 / ~ =删 / 填=换 / **=换行），复核结论回填清单标头（「已复核：…」）；
> 涉及页面改完文字后重新排版。装机即提醒，不等用户问。

> **版本号规则（2026-12-13，用户定稿）**：X.Y.Z 三段——X=代（重写才动）、Y=里程碑
> （模块级新特性 +1 且 Z 归 0）、Z=修订（修复/文字）；一包一号不变，版本名恒纯三段数字。
> 详见 AGENTS.md「版本号规则」。据此已定稿的验收助手改版由 v2.9.28 更名
> **v2.10.0**（code 顺延至 55，见下节）。

## v2.14.1：旧代码清理与 Canvas/日视图小瑕疵修复（2026-12-19，**真机验收通过**，code 62）

> 纯修复与清理轮，**不涉及 DB 迁移**（维持 DB `v20`）且**无用户可见业务文案增改**（免建文字清单）；
> 按「一包一号」升至 **v2.14.1（versionCode 62）**，已覆盖安装 OPPO 真机（`3B163300JX500000`），
> 用户已确认真机验收全部通过。严格遵守红线，未触碰 `BillParser.kt`、`CampusCardOcrParser.kt`、
> `DetectionHelper.kt` 及拖动让位相关代码。

- **① 旧代码与临时残留清理**：
  - 删除页面与单测均已零引用的旧版 `ai/AiAssistantDialog.kt` 及仅由其引用的 `ai/AiProposalExecutor.kt`（保留仍被新链路与 `AiBaseTest` 引用的 `AiPromptBuilder.kt`、`ContextSnapshotBuilder.kt`、`AiProposalParser.kt`），连带消除 `AiAssistantDialog.kt` 的 2 条 deprecated 编译警告（`LocalClipboardManager`、`Icons.Outlined.Send`）。
  - 删除 `CalendarScreen.kt` 外层被 `CalendarMainPage` 遮蔽的 `calendarExpanded` 死代码。
  - 清理 `StrongReminderNotification.kt`（1 处）与 `StrongReminderScheduler.kt`（9 处 + 仅日志用的局部变量 `id`）的全部 `StrongRem` 诊断日志。
  - 删除根目录未跟踪的临时脚本 `.tmp-run-tests.cmd`。
- **② Canvas 自动导入两处小瑕疵修复（v2.9.15 遗留）**：
  - **状态行即时刷新**：`CanvasImportConfig` 新增 `registerStatusListener` / `unregisterStatusListener` 监听 `canvas_import` SharedPreferences 状态键变更；`SettingsViewModel` 强引用持有监听并在 `onCleared()` 注销、`refresh()` 同步刷新 Canvas 状态；`SettingsScreen` 移除原有的 `testTick` + `6s/8s` 延迟轮询。无论通过开启开关补导、点「立即测试一轮」还是周期 Worker 完成，设置页「上次自动导入」均即刻刷新。
  - **不覆写手动摘要**：`CanvasImportManager.import(recordManualImport: Boolean = true)` 仅在 `recordManualImport = true` 时写 `last_import_*`；`CanvasAutoImportWorker` 改为传 `recordManualImport = false`；同步统一 `SettingsViewModel` 手动导入成功后的 `lastImportLabel` 与 prefs 落盘口径一致。
- **③ 日视图作业区块显示口径核查与修复（v2.9.13 遗留，方案 A 定稿）**：
  - **根因查明**：日视图作业区块数据源与总览卡完全同源（均为全部未完成作业按 `dueAt` 升序，无截断或远期过滤）；历史观察到的“漏显近期作业/只见远期作业与已完成块”源于 `CalendarMainPage` 的 `LazyColumn` 切日期未回顶，视口停留在列表底部。
  - **修复落地**：为 `CalendarMainPage` 绑定 `rememberLazyListState()` 并在 `LaunchedEffect(selectedDate)` 中 `scrollToItem(0)`；顺带修复两处真 Bug——空态判定补齐 `activeTodos` / `completedAssignments` / `disabledTodos`（不再吞掉待办或已完成作业），作业区块显示条件改为 `assignments.isNotEmpty() || completedAssignments.isNotEmpty()`（勾完最后一条作业后「已完成」折叠块仍保留可展开撤销）。
- **单测、编译警告与验收**：
  - `app/build.gradle.kts` 升至 `62 / 2.14.1`；`AcceptanceConfig.kt` 追加 `v62` 节（1 AUTO `CHECK_DB` + 5 MANUAL）；`AcceptanceConfigTest.kt` 同步 `62L`。
  - 全量 `:app:testDebugUnitTest`（32 套件 / **167 例全绿**）与 `:app:assembleDebug`（APK 74,222,833 B，较 v2.14.0 瘦身约 577 KB）均 `BUILD SUCCESSFUL`；额外重跑 `:app:compileDebugKotlin --rerun` 核对 `ai/`、`StrongReminder*`、`todo/canvas/*` 均零警告，`AiAssistantDialog` 2 条 deprecated 警告彻底清零（其余 9 条为未触碰文件的既有 Android/Compose 弃用提示）。
- **踩坑记录**：
  - 并发触发两次 Gradle 构建时，旧的 BUSY Daemon 会锁死 `app/build/intermediates/built_in_kotlinc/.../classes` 导致第二次编译 IOException 失败；需先 `.\gradlew.bat --stop` 清理残留 Daemon 再单链串行执行单测、打包与 `adb install -r`。
- **留待后续**：AI 会话双表及 `filesDir/ai_images/` 暂未进备份 ZIP（同 `ics_event` 口径）；底栏「专注」空壳页规划；其余非禁区既有弃用警告（7 处，含 `LocalLifecycleOwner` 旧包路径等）留待后续顺手清理。**已定稿（移除待办）**：拖动让位的换位与弹簧双模式及切换开关均正式保留，不再删代码（`SettingsScreen.kt` 中的旧临时注释留待下次顺手修改时同步）。

## v2.14.0：AI 对话多图识别与本地离线 OCR 双模接入（2026-12-18，**真机验收与文案复核通过**，code 61）

> 承接 `v2.13.1`（code 60）留待后续的 5A 图片 OCR 入口预留位，按「X.Y.Z 模块级新特性」升至
> **v2.14.0（versionCode 61，DB v20）**，已覆盖安装 OPPO 真机（`3B163300JX500000`），
> 用户已确认真机验收与文字清单复核全部通过。

- **定稿设计决策（4 项用户拍板）**：
  - **双模识图**：`AiImageSendMode` 支持 `VISION`（上传原图，OpenAI Vision 多模态直传）与 `LOCAL_OCR`（本地文字，内置 ML Kit 中文离线 OCR 转文字后发给模型，兼容纯文本模型）；默认视觉模型直传，设置页与对话预览条均可随时切换并持久化偏好。
  - **多张支持（上限 3 张）**：点击输入栏左下扫描图标弹出「从相册选择（最多 3 张）」（`PickMultipleVisualMedia(3)`）与「拍照」（`TakePicture` + 运行时 `CAMERA` 权限）。
  - **持久化落盘（DB v19→v20）**：`ai_messages` 新增可空列 `image_file_names_json`（`MIGRATION_19_20`）；图片经 EXIF 方向矫正 + 长边 1280px JPEG q80 压缩后存 `filesDir/ai_images/`，历史气泡可回看与全屏滑动预览，删除会话时同步清理对应磁盘文件。
  - **直接附在预览条**：选图/拍照后直接挂在输入框上方横向预览条（支持单张 `×` 移除、点击全屏查看、右侧胶囊切换 `上传原图` / `本地文字`），不打字也可仅发图，切换会话或退出对话页自动清理未发送的草稿图片。
- **核心代码改动**：
  - **图像策略与存储/OCR 引擎**：新增 `ai/AiImagePolicy.kt`（纯策略层：3 张上限、`sampleSizeFor` 降采样、文件名 JSON 编解码、`<ocr_text>` 防提示词注入隔离与多图 `【图 N】` 编号）与 `ai/AiImageStore.kt`（`filesDir/ai_images/` 持久压缩落盘、`cacheDir/ai_camera/` 临时拍照转存与清理、Base64 Data URI 编码、ML Kit `ChineseTextRecognizerOptions` 离线 OCR、按目标长边解码缩略图/全屏大图）；`res/xml/file_paths.xml` 增配独立 `ai_camera` `cache-path`。
  - **多模态协议与仓库闭环**：`AiChatTurn` 与 `OpenAiCompatibleClient.streamChat` 扩展为 `imageBase64DataUris: List<String>` 多图发送；`AiChatPromptBuilder` 增强图片与 `<ocr_text>` 账单/课表/清单拆解引导；`AiSessionRepository` 落地多图落库、`VISION` / `LOCAL_OCR` 双模分流（`LOCAL_OCR` 阶段显示「正在本地离线识别图片文字…」，`VISION` 遇 HTTP 400/422 等纯文本模型报错自动追加切换「本地文字」引导）及 `deleteSession` 同步删图；`AiModels` / `AiSettingsSection` 新增默认识图方式配置。
  - **全屏对话 UI 与看图器**：新增 `ai/AiImageViewerDialog.kt`（`AiImageThumbnail` 共用缩略图 + 基于 `HorizontalPager` 的多图全屏查看弹窗）；`AiChatViewModel` 与 `AiFullScreenChat` 替换原预留 Snackbar 为选图/拍照菜单、输入栏多图预览条与双模切换胶囊、用户气泡 1 张大缩略图 / 2–3 张横排网格展示。
  - **数据库与迁移**：`FocusBookDatabase` 升至 `v20`、`MIGRATION_19_20` 接入 `AppContainer`、`AcceptanceStateChecker.EXPECTED_DB_VERSION = 20`。全程严格遵守红线，未触碰 `CampusCardOcrParser.kt`、`BillParser.kt`、`DetectionHelper.kt`。
- **单测、文字清单与验收**：
  - 新增 `AiImagePolicyTest`（5 例），扩充 `AiSessionRepositoryTest`（2 例：视觉多图直传+删会话清图、本地离线 OCR+无字友好报错+视觉 400 切换引导），同步 `AcceptanceConfig`（追加 `v61` 节：1 AUTO + 5 MANUAL）、`AcceptanceConfigTest`（`61`）与 `AcceptanceStateCheckerTest`（`v20`）；全量 `:app:testDebugUnitTest`（32 套件 / **167 例全绿**）与 `:app:assembleDebug` 均 `BUILD SUCCESSFUL`。
  - 文字清单 `docs/text-audit/v2.14.0-新增与更改文字.md` 已复核并回改 6 处（「传原图」统一改为「上传原图」、相机权限/拉起失败/读取失败/设置页说明精简），已同步单测与验收文案并重新打包装机复验通过。
- **踩坑记录**：
  - 并发多次 `edit_block` 编辑同一文件可能出现覆盖漏段（本轮一度导致 `AiSessionRepository.kt` 签名未落盘），大文件多处修改宜串行或读后核对。
  - PowerShell 5.1 默认 `[xml](Get-Content ...)` 遇到 UTF-8 中文测试名可能因编码识别异常报错，解析 JUnit XML 统计时需加 `-Raw -Encoding UTF8`。
- **留待后续**：AI 会话双表及 `filesDir/ai_images/` 暂未进备份 ZIP（同 `ics_event` 口径）；旧版 `AiAssistantDialog.kt` 仍暂留仓库未删（页面已零引用）；其余历史待办见前节（底栏「专注」空壳页规划、拖动让位 A/B 定稿、Canvas 自动导入两处小瑕疵）。

## v2.13.1：AI 对话排版、时间感知与屏中右滑抽屉（2026-12-18，**真机验收与文案复核通过**，code 60）

> 承接 `v2.13.0`（code 59，独立 AI 助手全屏对话页，已装机实测并复核文字清单）的真机体验打磨轮；
> 按「一包一号」升至 **v2.13.1（versionCode 60）**，合并落库并已覆盖安装 OPPO 真机
> （`3B163300JX500000`），用户已确认真机验收与文案复核全部通过。

- **v2.13.0 核心底座与全屏对话页（code 59，同里程碑合入提交）**：
  - **混合分段流式协议**：`AiProtocolModels.kt` / `AiStreamParser.kt` / `AiChatPromptBuilder.kt` /
    `OpenAiCompatibleClient.streamChat`——自然语言正文与 `<<<PROPOSALS_JSON>>>` 信封流式增量拆分，
    开放 `type` + 通用字段 + `payload`（未知 `type` 降级仅查看且禁止误写入，截断 JSON 容错保正文）。
  - **Room 双表与迁移（DB v18→v19）**：新增 `ai_sessions` / `ai_messages` 与 `MIGRATION_18_19`
    （索引与实体声明严格一致；`AcceptanceStateChecker.EXPECTED_DB_VERSION = 19`）；提案三态
    `PENDING` / `COMMITTED` / `SUPERSEDED`，含 `committed_refs_json` 支持回滚与跳转。
  - **应用级仓库与提案注册中心**：`AiSessionRepository` 托管在 `AppContainer.appScope`（空会话不入库、
    退出全屏不断流自动落库、主动停止标 `CANCELLED`、追改自动将旧 `PENDING` 置 `SUPERSEDED`、
    启动自愈僵尸 `STREAMING` 态、`FocusBookApplication.onCreate` 挂接）；`ProposalRegistry` +
    `ProposalHandlers` 首期注册记账（`ledger`）/ 日程（`schedule`）/ 待办（`todo`），实现 13A 并行校验
    （ICS 课表与自建日程撞车、Android 12+ 精确闹钟权限）、4A 批量事务写入（失败逆序补偿）与
    10A 方案 A 按业务 ID 逆序回滚（`update` 含修改前快照还原）及「去查看 ›」路由解析。
  - **13 项全屏交互规范落地**：`AiFullScreenChat.kt` / `AiProposalCard.kt` / `AiChatViewModel.kt` /
    `AiAssistantNavigation.kt` / `FocusBookShell.kt`——底部上推全屏页、极简空态默认收键盘、双行输入栏
    （1–5 行自适应 + 上下文胶囊切模块/参考日期 + 预留 OCR 位 + 发送/停止）、历史抽屉与未确认琥珀色角标、
    单行微调弹窗即时落库、4 秒「已写入 · 撤销」Snackbar、锁灰卡右上角「去查看 ›」跳回目标 Tab 并切日/切月
    （`BookkeepingNavigation.requestedMonth` + `BookkeepingViewModel.selectMonth`）、主页顶部 5 秒后台完成/报错横幅。
    5 个 Tab 顶栏 `✨` 入口（监控/专注/记账/日历/统计）全部切至 `AiAssistantNavigation.openNewSession(...)`。
  - **v2.13.0 文字清单**：`docs/text-audit/v2.13.0-新增与更改文字.md` 已复核并回改 6 处
    （空态提示/图片预留提示/输入框占位/全局/日历/金额校验提示）。
- **v2.13.1 真机反馈三项打磨（code 60）**：
  - **Markdown 排版与视觉优化**：新增零依赖 `ai/AiMarkdownText.kt`（支持粗体/斜体/行内代码/删除线/标题/引用/
    代码块、无序与有序列表悬挂缩进、流式尾部未闭合 `**` 防闪烁、长按划词复制）；正文收窄为 `15.sp` / 行高
    `24.sp` / 字距 `0.15.sp`；顶栏标题严格居中；输入栏去除双层灰底改为 `22.dp` 圆角描边悬浮卡。
  - **时间感知与过期前置标黄**：`AiChatPromptBuilder` 注入当前真实时钟（`yyyy-MM-dd HH:mm` 周几与时间戳）及
    「不得排回过去」硬约束，推荐输出本地 `"yyyy-MM-dd HH:mm"` 字符串；`ProposalItem.payloadEpochMillis`
    统一兼容本地时间串/ISO-8601/秒/毫秒时间戳；日程与待办 `validate` 新增 `CODE_PAST_TIME`，卡片行末前置标黄
    「已过期」并提示原因。
  - **屏中右滑拉出左侧历史抽屉**：在对话内容区挂 `awaitEachGesture` 自定义手势，避开最左 `36dp` 系统返回边缘，
    屏中右滑 ≥`56dp`（且横向明显大于纵向）拉出左侧历史抽屉，不干扰垂直滚动与系统左边缘返回。
- **单测、验收与文字清单**：
  - 新增 `AiStreamParserTest`、`ProposalRegistryTest`、`AiSessionRepositoryTest`、`AiMarkdownParserTest`；
    同步 `AcceptanceStateCheckerTest`（v19）、`AcceptanceConfig`（追加 `v59` / `v60` 节）与 `AcceptanceConfigTest`（`60`）；
    全量 `:app:testDebugUnitTest`（160 例）与 `:app:assembleDebug` 均 `BUILD SUCCESSFUL`。
  - 文字清单 `docs/text-audit/v2.13.1-新增与更改文字.md` 已复核（全部保持，无回改）。
- **踩坑记录**：
  - `AiSessionRepositoryTest` 收集 `MutableSharedFlow` 事件时若用默认 `launch` 可能晚于后台发射导致偶发漏收，
    单测改用 `CoroutineStart.UNDISPATCHED` 稳定通过。
  - System Prompt 只给参考日期不给当前时刻，大模型会按常识把午睡等事项排到已过去的 13:00，必须显式喂入当前时钟并配合本地 `CODE_PAST_TIME` 校验兜底。
- **留待后续**：5A 预留的图片 OCR 入口接入；AI 会话双表暂未进备份 ZIP（同 `ics_event` 口径）；旧版
  `AiAssistantDialog.kt` 暂留仓库未删（页面已零引用）。

## v2.12.1：记账页 AI 助手弹窗挂载修复（2026-12-16，**真机复测通过**，`b62ec91`，code 58）

> v2.12.0 装机后用户反馈：记账页点击顶栏 `✨` 图标打不开 AI 助手弹窗。按「一包一号」
> 规则升号至 **v2.12.1（versionCode 58）**，已覆盖安装至 OPPO 真机（`3B163300JX500000`），
> 用户实测记账页 AI 助手已可正常打开。

- **根因**：`BookkeepingScreen.kt` 声明了 `showAiDialog` 状态且顶栏 `✨` 按钮 `onClick`
  已置 `showAiDialog = true`，但页面底部遗漏了 `if (showAiDialog) { AiAssistantDialog(...) }`
  条件渲染分支。
- **修复**：在 `BookkeepingScreen.kt` 底部补齐 `if (showAiDialog)` 挂载分支，传入
  `activeTab = AiContextTab.BOOKKEEPING`、`onDismiss = { showAiDialog = false }` 及
  `onNavigateRoute = { route -> ShellNavigation.request(route) }`。
- **同步点**：`app/build.gradle.kts` 升至 `58 / 2.12.1`；`AcceptanceConfig.kt` 追加 v58 节
  （1 AUTO + 3 MANUAL，summary「记账页 AI 助手弹窗挂载修复」）；`AcceptanceConfigTest.kt`
  `current=58` + `byVersionCode` 链追加 `58`。纯修复无业务文案改动，不单建文字清单。
- **构建、装机与验收**：`:app:testDebugUnitTest` 与 `:app:assembleDebug` 均 `BUILD SUCCESSFUL`
  （退出码 `0`）；覆盖安装 `app-debug.apk` 成功；用户已实测确认记账页 AI 助手正常打开
  （可在设置 → 验收助手 v58 节补勾收尾）。

## v2.12.0：AI 能力底座与贴身生活参谋（2026-12-15 规划待实现，code 57）

> C 切片（2026-12-15 会话拍板，紧接 v2.11.0 / code 56）：全 App 通用 AI 能力底座 +
> 各页面生活服务参谋，采用「本地上下文快照 → 三段式 Prompt → JSON Proposal 草案确认/
> 修改 → 落库或白名单跳转」闭环，不直接静默写库。

- **自定义引擎与习惯备注**：设置页新增「AI 助手」配置（自定义 OpenAI 兼容接口
  Base URL / API Key / Model + 一键连通性测试）及**可编辑 200 字个人习惯备注框**
  （User Habit Memory，每次自动拼进 Prompt，沉淀个人分类癖好与作息/记账规则）。
- **全 Tab 统一入口与记账替换**：各 Tab 顶部右侧功能区统一放 `✨` 入口（位置固定、
  不占底部空间，点击附带当前 Tab 上下文倾向）；**「记账」Tab 直接用 `✨` 替换原
  「截图识别」图标**，原截图识别逻辑收拢为弹窗内图片附件输入源，实现文字/截图/
  图文混发统一入口。
- **独立居中弹窗与剪贴板感知**：点击 `✨` 唤起屏幕正中央独立悬浮圆角弹窗；**仅在
  主动打开弹窗瞬间检测一次剪贴板**（有有效文本或刚截取的图片时显示快捷胶囊，无内容
  时完全隐藏不占空间；适配 Android 10+ 隐私规范，后台静默零读取）；短生命周期会话
  （关闭弹窗即销毁，不往 DB 存聊天历史）；已生成确认卡片时点外部遮罩不误关。
- **三段式 Prompt + 本地统计快照**：通用底座（自然清晰、靠谱聪明朋友人设，输出口语
  旁白 `assistant_note`）+ 当前 Tab 动态上下文 + 毫秒级本地聚合统计快照
  （`ContextSnapshotBuilder` 仅取近 7 天聚合简报与最近 15 条刚创建记录，防隐私外泄）
  + `<user_data>` 防注入隔离包裹。
- **扩展 JSON Proposal 协议**：支持跨模块批量 `create`、`update`（支持修改最近 15 条刚创建的账单/日程，展示变更前后对比）、可选关联建议卡片（`is_suggestion: true`）、原因归因快捷选项（`follow_up_chips`）及白名单跨页跳转（`navigation`）。
- **全页面生活服务参谋**：
  - 记账页：文字/截图批量识别（AA 折半、食堂消费提示）、近 7 天支出异常提醒与
    量身定制省钱建议。
  - 监控页：近期违规次数与高发时段提醒、破戒原因快捷追问（`follow_up_chips`）、
    按回答推荐低门槛替代动作并一键跳转目标页面。
  - 日程/待办/专注页：拥挤度挪期/强提醒建议、拖延大任务拆解为 15 分钟小步子、
    按疲劳度推荐休息或短时专注。
- **延后至 `v2.12.x`（本版不做，防范围膨胀）**：
  - 本地正则「零 Token」快速直通车（Fast-Path）。
  - 入库后 3 秒底部撤销条（Undo Snackbar）与卡片内单点快改胶囊（Inline Quick-Edit）。
  - 周日/周一被动触发的「一周生活复盘简报」小入口。
- **安全与发版门禁**：`versionName = "2.12.0"`、`versionCode = 57`（前置确认 v2.11.0 /
  code 56 已通过真机验收）；所有写库与路由跳转必须经客户端强类型白名单校验与用户
  显式确认，禁止静默改数据或改系统/API 配置；单元测试 100% 通过并同步更新
  `AcceptanceConfig` v57 节与 `AcceptanceConfigTest`。
- **本轮代码落地与构建单测结果（2026-12-15）**：
  - AI 底座已写入 `app/src/main/java/com/example/focusreminder/ai/`（`AiModels.kt`、`AiConfigStore.kt`、`ContextSnapshotBuilder.kt`、`AiPromptBuilder.kt`、`OpenAiCompatibleClient.kt`、`AiProposalExecutor.kt`、`AiAssistantDialog.kt`、`AiSettingsSection.kt`），快照默认取近 7 天聚合统计与最近 15 条记录，弹窗打开单次检测文本剪贴板、关窗销毁会话、有确认卡片时防外部遮罩误关，落库与白名单路由均需确认。
  - 入口与配置接线：`SettingsScreen` 新增可折叠「AI 助手」区接入 `AiSettingsSectionContent()`；`BookkeepingScreen` 顶栏用 `✨` 替换原「截图识别」图标并挂接弹窗；`FocusScreen`、`CalendarScreen`、`FocusPlaceholderScreen` 与 `StatsScreen` 顶栏均已补齐 `✨` 入口与对应上下文 `AiAssistantDialog`。
  - 实体与构建排障：`ContextSnapshotBuilder`、`AiProposalExecutor` 与 `AiBaseTest` 已对齐 `BookTransactionEntity.amountCents` / `note` / 审计字段及 `CalendarEventInput` 必填参数；使用 `D:\Android Studio\jbr`（`JAVA_HOME`）再次执行 `:app:testDebugUnitTest` 与 `:app:assembleDebug`（含 `StatsScreen` 补挂后全量复核）均已 `BUILD SUCCESSFUL`（退出码 `0`），临时脚本 `.tmp-run-tests.cmd` 已清理。
  - 装机与文字清单复核流程：已装机 `app-debug.apk`（`2.12.0` / `code 57`），并已生成 `docs/text-audit/v2.12.0-新增与更改文字.md`；用户已于 2026-12-15 确认“已核查”，清单标头已回填且本轮文案保持现状。

## v2.11.0：统计折叠＋通知规则收编（2026-12-14 实现，**装机代跑与用户验收均已通过（12-14）**，code 56）

> B 切片（2026-12-14 会话拍板）：统计新增内容这版不加、PowerCal ②③ 不掺；
> 收编形态=A 类别总开关（用户在渲染图/示意图确认下拍板），图标=Tune。
> 单测 138 全过（136+2），APK 已出包。**装机+代跑复核+用户验收（12-14 当日）**：覆盖安装数据
> 完好；v56 节各项全过（详见节末）；**验收中发现并已修：管理弹窗内容超高被裁**
> （通知规则区底部开关不可达，M3 AlertDialog 不自动滚），外层 Column 加
> verticalScroll 修复后复验通过；用户已于 12-14 完成验收助手 v56 节打勾确认。

- **①管理弹窗「通知规则收编」**：日历「管理」按钮加 **Tune 图标**（Icon+「管理」二字）；
  弹窗改名「**通知管理**」，强提醒列表（320dp，原 420）下方新增「**通知规则 · 到点弹总
  开关**」区：**5 个开关**（日程提醒（含课程）/提醒/截止提醒/待办通知/作业到点提醒），
  默认全开，落 prefs `notification_rules`/`config`（`core/notification/NotificationRules.kt`，
  Gson 全量存 State）。下方两行说明（常驻汇总照发、逐条提前量在编辑里）。
- **闸点原则**：只停「到点弹的普通通知」，在触发点直接 return；常驻汇总照发、强提醒链
  （条目开关+总开关）不拦、数据与逐条配置不动——与页面三态同原则。六处闸：
  CalendarReminderReceiver.showEventNotification（强卡分支后，日程开关）/
  showTaskNotification（截止开关，提前提醒行）/ TaskDueNotification.post（截止开关，到点
  补弹）/ TodoNotification.post（强卡分支后，待办开关，拦普通+常驻强通知）/ 
  ReminderNotification.post（强卡分支后，提醒开关）/ AssignmentNotification.postDueAlert
  （作业开关；refreshSummary 不拦）。
- **②统计页卡片折叠**：`SettingsCard` 从 SettingsScreen 抽出为共享
  `core/ui/CollapsibleCard.kt`（设置页 11 处调用改引用，行为/文案零变化）；统计页五卡
  （总览/每日时长/应用排行/时段分布/停留会话）改为**内容-only**（去 Card+内嵌标题），
  挂进 CollapsibleCard；**默认全收起、摘要行可见**，展开集合 rememberSaveable
  不持久化（与设置页一致）。摘要行在卡外读 state.data：总时长·会话次数／日均·峰值／
  最多应用／高峰时段／n 天·m 条（无数据该行不显示）；SessionListCard 内部的
  展开/收起（长清单）保留，标题位换 Spacer 保右对齐。
- 文字清单：docs/text-audit/**v2.11.0-新增与更改文字.md**（**已复核（2026-12-14）：全部保持
  无回改**；清单本身已按 v2.9.24/v2.10.0 精简格式重写——表只列新文字，未动项入「范围外
  备注」）。
- 同步点：build.gradle.kts 56/2.11.0；AcceptanceConfig 追加 v56 节（1 AUTO+9 MANUAL，
  summary「统计折叠＋通知规则收编」）；AcceptanceConfigTest current=56 + byVersionCode
  链追加 56；新增 NotificationRulesTest 2 例（默认全开/互不牵连）；安全触发器数不变。
- 踩坑记录：FocusStatsData 无 dayCount 字段（在 UI state 上），摘要计算要用 `state.dayCount`；
  提醒条目（ReminderItemEntity）走独立的 ReminderNotification/ReminderReceiver，不经过
  CalendarReminderReceiver——总开关因此是 5 类不是 4 类。
- **代跑复核（2026-12-14，adb + uiautomator dump /dev/tty；注意 Git Bash 会把 /sdcard
  路径改写成 /Files/Git/sdcard 导致 dump 落错路径、读到旧文件——用 /dev/tty 输出规避）**：
  覆盖安装数据完好（监控运行中/预设 2 条/一键验收历史保留）；自检行「2.11.0 (56) · 自检
  已通过（4 项）」；渠道 16/16；v56 节最新在前、summary/10 项渲染正确、AUTO 项
  user_version=18 过；管理按钮 Tune 图标＋「管理」✓（截图核）；弹窗「通知管理」5 规则开关
  默认全开、prefs notification_rules 落盘验证（关待办→todo:false→重开保持→恢复 true）✓；
  统计五卡默认全收起、5 条摘要与展开内容一致（总时长 40h26m·351 次/日均 5h46m·峰值
  6h52m/最多 QQ 21h11m/高峰周日 14–15 时/7 天·160 条）、force-stop 冷启动恢复全收起 ✓；
  设置页分区收起/摘要/展开正常（共享组件回归 ✓）。底栏无统计 tab 属用户三态隐藏（页面
  显示卡可见统计被隐藏），非 bug。**待办通知关掉后「到点不弹」的实弹验证留给日常使用**
  （闸点与三态同机制，代码+prefs 已核）。

## v2.9.25：拖动让位修复（2026-12-13，code 51，装机待复测）

> v2.9.24 装机后用户两模式均不符合预期，定位出两个真 bug，修复轮升号（一包一号）。

- **换位模式根因=手势被杀**：拖拽中一换位，`order` 变化→行按**位置**复用→拖拽行的
  `pointerInput(page)` 随位置重组被重建→进行中的 detectDragGestures 被取消→onDragCancel
  走了 onDragEnd（提前落位+persist），手指继续动就成了页面滚动。用户看到的三症状
  （瞬间换位/带动整页滚/松手卡位）全是这一个根因。**修法：行套 `key(page)`**，
  实例跟页走、手势跨换位存活（标准 reorderable 写法）；顺带 remember(anim)/settle
  状态也随页保留。
- **弹簧模式根因=门条件写错**：`springTarget = if (isDragging && ...)`——isDragging 是
  「该行是被拖行」，让开行永远 null。改为 `dragging != null && ...`。
- **验收**：v51 节（1 AUTO + 4 MANUAL：两模式回归 + 重对比定稿），AcceptanceConfigTest
  同步 51；无文字改动（不生成清单，v2.9.24 清单 3 条仍待复核）；单测 136 全过。
- 待办：装机复测两模式→用户定稿→下版删输方+开关。

## v2.9.26：换位抓取漂移修复（2026-12-13，code 52，装机待复测）

> v2.9.25 装机后用户反馈：换位模式「有时点击位置与拖动手柄不重合」。修复轮再升号。

- **根因=抓取时残留动画竞态**：松手后回槽滑动（Animatable ≤半行）未结束就再次抓住手柄，
  拖起锚点用的是**布局中心**（没算动画中偏移 a₀）→ 行带着 a₀ 的恒定偏差跟手，「有时」
  =取决于抓得多快。**修法**：①Animatable 改**父级持有**（rowAnims map，5 页各一）；
  ②拖起瞬间 pointerY=视觉中心（布局中心+anim.value），dragOffset 承接偏移，行零跳变；
  ③被拖行 translation **不叠加 anim**（`if (isDragging) 0f else anim.value`）——拖拽期
  动画贡献全部由 dragOffset 表达，残留动画不再把行拽离手指。
- PageStateRow 签名变：增 isDragging/anim 两参，删内部 remember(Animatable)。
- **验收**：v52 节（1 AUTO + 4 MANUAL：抓取跟手/回归面/两模式定稿），Test 同步 52；
  无文字改动；单测 136 全过。
- 待办：装机复测（重点=滑回中抓同一行）→定稿→下版删输方+开关。

## v2.9.27：弹簧触发点统一（2026-12-13，code 53，装机待复测）

> v2.9.26 装机后用户反馈：弹簧移动「监控」不触发。真机慢拖+中途截帧复现定位。

- **根因不是 bug 是设计缺陷**：弹簧插入位按「越过下一行**中心**」计数（insertAt=
  count(center<pointerY)），换位按「**中点**」——弹簧比换位晚半行才让位，前半程纹丝不动
  且被拖行已叠压到不动行上，观感=「拖了没反应」。截帧证实：手指已压到专注行身上、
  专注未让。
- **修法**：抽 `targetSlot(cur)`（相邻槽中点±12% 迟滞逐步推进），onDrag 弹簧分支与
  onDragEnd 落位判定共用——**两模式触发点统一**，弹簧只比换位多 spring 回弹手感。
- **另注**：第一行上拖无反应属预期（上方无可让行），v53 节已列为说明项防误报。
- **验收**：v53 节（1 AUTO + 5 MANUAL），Test 同步 53；无文字改动；单测 136 全过。
- 待办（2026-12-13 用户拍板）：拖动让位的问题不再迭代，现状保留；A/B 定稿待用户有空再给结论，给之前不动代码。

## v2.9.28：首展拖动竞态修复（2026-12-13，code 54，装机待复测）

> 用户反馈：冷启动后第一次展开「页面显示」卡拖动异常，收起再展开即正常。真机冷启动
> 两轮实验（cold1-5）+ 代码走查定位；第二轮复现现场被用户并发测试污染（行序/滚动被改），
> 但两态差异证据已足。

- **根因=首展测量竞态**：`rowCenters`（remember map）**收起→重开有上一轮缓存**，冷启动
  首展从空开始、靠 onGloballyPositioned 逐行回填。展开后立刻拖，拖起瞬间可能拿到半成品：
  目标行未测→startCenter 回退 0→dragOffset 巨错（行瞬飞）；部分行已测→slotCenters 快照
  残缺→pitch/插入位错；连锁把 spring targets 搅乱、手势死掉→手指剩余移动变**页面滚动**
  （cold4 实拍页面被滚上去）。重开展开时 rowCenters 已是完整正确值→一切正常，与用户
  两态观察完全吻合。
- **修法**：onDragStart 加防御——`rowCenters[page] != null && rowCenters.size == order.size
  && pitch > 0` 才启动拖动；否则本次不启动（不置 dragging）。体验=首展第一次抓取可能
  无反应，松手重抓（下一帧测量已齐）即正常；彻底杜绝半成品快照。
- **验收**：v54 节（1 AUTO + 4 MANUAL：首展即拖/全修复面回归/定稿），Test 同步 54；
  无文字改动；单测 136 全过。
- 待办（2026-12-13 用户拍板）：拖动让位的问题不再迭代，现状保留；A/B 定稿待用户有空再给结论，给之前不动代码。

## v2.10.0：验收助手改版（2026-12-13 实现，**装机验收通过（2026-12-14）**，code 55）

> 用户 5 条需求 + AskUserQuestion 三问拍板（按 2026-12-13 XYZ 版本号规则由 v2.9.28
> 更名 v2.10.0；code 原拟 54，被 v2.9.25-28 四个修复轮连续占用，顺延至 55）。
> 同日实现完成：单测 136 全过，APK 已出包。**验收已过**：用户 2026-12-14 00:14 前后自验
> 勾满 v55 节 10/10；2026-12-14 上午 adb 代跑复核全部通过（见节末）。

- **①通知渠道块可收起**：渠道块从状态核查块独立，默认收起，摘要行「通知渠道 · 已创建
  x/16（未创建属惰性，触发后出现）」，热区仅箭头（与版本节一致）；展开列 16 条逐条状态；
  展开状态会话内不持久化。
- **②状态核查块删除**：**经用户确认整块删**（权限 5 行、版本+DB 行、周期任务、下一提醒、
  数据条数全删；StateLine 辅助件与 Color/height import 一并移除）。版本信息并入更新自检行：
  「2.10.0 (55) · 自检 PASS（4 项）」+重跑。周期任务/下一提醒/DB 实时状态由各节 AUTO 项
  继续承担（一键验收、AUTO 项数据流未动）。
- **③版本介绍简化**：41-50 用定稿短语、51-54 自拟一行短语、v55「验收助手改版」，全部登记
  docs/text-audit/v2.10.0-新增与更改文字.md。**用户已复核（2026-12-13），4 处回改已落实代码**：
  自检行改「自检已通过（n 项）/自检异常 n 项（通过 m 项）」（不再走 summaryLine()）、
  说明行改「新版本首次启动时自动运行」、自检按钮由「重跑」改「自检」、v51 summary
  「拖动让位 bug 修复」；一键验收「上次：自检 PASS · …」属另一元素未列清单、保持。
- **④已验收节默认隐藏+开关**：「显示已验收版本」Switch 默认关，落 prefs
  （AcceptancePrefs `show_accepted`）；判定=进度满（勾选+AUTO 按当前状态全过），与进度行
  同源（AcceptanceDialog `passedCount`）；state 未采集齐不判满（防误藏）；全隐藏时显示占位行
  「已验收版本已全部隐藏（打开上方开关可查看）」。42(3/9)/43(1/13) 按拍板不补勾、永不判满。
- **⑤最新在前**：仅 UI 层 `visibleChecklists.filter{...}.reversed()`；
  **AcceptanceConfig.checklists 数据顺序未动**（`current=last()`、`byVersionCode` 依赖升序，
  测试仍按升序断言）。
- 同步点：build.gradle.kts 55/2.10.0；AcceptanceConfigTest current=55 + byVersionCode 链
  追加 55；安全触发器数不变（v55 节无新触发器）。导出报告数据流未动（报告仍含状态快照，
  导出说明文案保持）。
- **代跑复核（2026-12-14，adb 驱动 + uiautomator dump，无盲点）**：覆盖安装数据完好
  （监控运行中/预设 3 条/一键验收历史保留）；自检行「2.10.0 (55) · 自检已通过（4 项）」+
  「自检」按钮重跑正常；渠道块默认收起、点开 16 条逐条已创建、可收回；开关默认关——
  开=全节可见、关=44/45/46（7-8/8 满进度）隐藏且 42/43/41 照常，v55 勾满后自身也隐藏；
  列表 55→41 严格倒序；51-54 新 summary 上机正确；勾选与开关状态跨重开保持。
  无问题发现。**注：设置页「无障碍服务」被 ColorOS 夜间回收（已开启但未运行），属既有
  行为与本品无关，页面正确引导「去开启」。**

## v2.9.24：拖动实时让位（2026-12-13，**待装机验收**，code 50）



> 用户反馈：拖动 tab 时其他行要**当场平滑让开**，不等松手。v2.9.23 曾否掉
> 「越邻行中心即交换」（当时是瞬跳无动画），本轮换位模式=同一思路+平滑动画，
> 另做弹簧模式，**两种手感装机 A/B 对比后定稿删一**（连同设置卡切换开关）。

- **改动全在 SettingsScreen.kt `PageDisplayCard`/`PageStateRow`**：共享「手指绝对位置
  pointerY + 槽位中心快照 slotCenters」追踪（快照在拖起时排序一次；translationY 不影响
  布局，槽位拖拽期间不动，换位判定用快照避免测量滞后抖动）。
- **换位模式（SWAP，默认）**：跨相邻槽**中点**（非中心线，迟滞≈行距 12% 防抖）即相邻
  换位，一次可连跨多行；被让开行从旧视觉位置 240ms 滑入新槽（复用落槽动画，gen 递增
  强制重触发支持连续换位）；被拖行 dragOffset=手指−当前槽中心（换位自动补偿保持跟手）。
- **弹簧模式（SPRING）**：拖拽期间布局顺序不动，逐帧按「假设此刻松手的插入位」给每个
  让开行算 ±行距目标偏移，spring（MediumBouncy/Medium）追赶=连续挤压感；松手才重排
  order，让开行弹簧已在其视觉目标（=新槽位）→ 零偏移无缝衔接；被拖行补残余距离落位。
- **临时开关**：页面显示卡说明行下「拖动让位 换位|弹簧」分段开关，prefs
  `page_display/drag_yield_mode`（独立 key，不进 Config，定稿后连开关删）。
- **坑**：①settle 动画 map 由 `page→Float` 改 `page→(gen,from)`——旧值相同不重触发会
  吞连续同向换位；②每次拖起 clear settles/springTargets，防跨拖残留偏移；③弹簧模式若
  松手瞬间 spring 未到位，让开行会小幅跳到新槽（弹性大时可见，待观察）。
- **验收**：v50 节（1 AUTO + 5 MANUAL），AcceptanceConfigTest 同步 50；文字清单
  docs/text-audit/v2.9.24-新增与更改文字.md（开关 3 条待复核）；单测 136 全过。

## v2.9.23：复核回改 + 页面显示卡增强（2026-12-11，**待装机验收**，code 49）

> v2.9.21 装机后用户回填文字清单（docs/text-audit/v2.9.21-新增与更改文字.md），回改 2 条
> 并追加两功能；随后按用户反馈重做拖动交互与验收动画。版本号一波三折（code 48=v2.9.22
> 曾短暂装机 → 交互重做只跳 code → 用户最终定稿：**code 变则版本名也变，一包一号**），
> 现名 v2.9.23/code 49，v23 验收节同步。新清单见
> docs/text-audit/v2.9.23-新增与更改文字.md。**新约定：文字清单「新文」列输入 `**` = 换行**
> （已记入清单文件头与记忆 wrap-up-text-checklist，回改时替换为真实换行）。

- **文字回改 2 条**：页面显示卡说明行精简（「隐藏仅不显示入口，保留通知提醒；静默暂停该页
  通知提醒」——用户删掉了数据保留/统计照跑句）；课表联动通知正文随改名（「已自动开启上课
  监控 · 课名」，TimetableFocusNotification.kt:44，无单测锁定）。
- **专注页入三态卡**：PageDisplayConfig.Page 增 `FOCUS`；底栏六 tab 全入卡（专注暂无打扰源，
  静默暂同隐藏；设置仍不参与）。用户原话「页面显示小卡中专注页面也满足此规则」。
- **拖动排序**：Config 增 `order`（默认 监控/专注/记账/日历/统计），`effectiveOrder()` 归一化
  （剔未知、缺失按默认次序垫尾）；设置卡页名前 DragHandle 手柄；**交互重做（用户否掉
  「越邻行中心即交换」）**：拖拽行自由跟手、其他行不动，松手按落点算插入位，受影响各行按
  槽位差×行距生成初始偏移、Animatable 240ms 滑回 0（smooth 落槽）；底栏 `visibleTabs`
  实时跟随；**设置恒最后不参与排序**。
  **坑**：①prefs key 保持 "states" 且 load 兼容 code 47 的纯 map 旧格式（先 Config 后
  legacy TypeToken），覆盖安装不丢三态数据；②落槽动画假设行高一致（行距=中心极差/(n-1)），
  行高若变不均需回改。
- **验收助手动画**：条目区由「展开才组 item」改为常驻 `Column(Modifier.animateContentSize())`
  ——展开/收起与设置页小卡同款平滑高度动画；热区仍仅箭头（v2.9.19 定稿差异保持）。
- **验收**：v49 节（1 AUTO + 5 MANUAL，含拖动重做与动画项），AcceptanceConfigTest 同步 49；
  单测 136 全过（+2：defaultOrder、effectiveOrder 归一化）。
- **待观察**：落槽动画行高一致性；装机手感不好再调。

## v2.9.21：页面三态 A 切片（2026-12-11，**装机完成待验收**，code 47）

> 「专注」更名「监控」+ 新「专注」空壳页 + 底栏四页三态。设计于 2026-12-10 grilling
> 定稿（见记忆 next-batch-backlog-decisions），本会话开场读完知乎三帖确认设计自洽；
> 会话内新增三决策：**专注空壳页进底栏第 6 tab（放监控旁）**、**监控新图标用户出图**
> （暂用 Icons.Outlined.Visibility 占位）、**设置页不参与三态**（防藏了进不去）。

- **三态语义**（core/notification/PageDisplayConfig.kt，prefs "page_display"）：
  显示 / 隐藏（只抽底栏 tab，通知照常）/ 静默（隐藏且暂停该页打扰=通知、提醒、强执行；
  **数据一律不删、统计采集照跑**）。UI 订阅 StateFlow，后台组件 `load()` 直读 prefs。
- **闸门接线**（MUTED 才拦）：日历页=TaskDue/Todo/Reminder/Assignment.postDueAlert/
  CalendarReminderReceiver 两个 show 入口/强提醒链 reconcileLocked（复用总开关分支撤卡停链，
  恢复由设置卡 persist 触发 reconcile 续链）；记账页=DraftNotifications.post（采集照跑草稿
  照进库）；监控页=DetectionHelper（**遮罩在场即撤、会话计时照跑只停提醒与强拦截**、
  postAlert 拦划掉重发）+HealthCheckReceiver 健康告警+TimetableFocusNotification。
  **豁免照发**：DailySummaryWorker（每日记账汇总）、AssignmentNotification.refreshSummary
  （200_001 常驻）；补发段走已闸 post 兜底未重复接。TTS 随所属页：TodoReceiver 强分支单独拦。
- **底栏**（FocusBookShell.kt）：tab 改 6 个，`ShellTab.page()` 映射三态页，隐藏只过滤
  底栏条目、**NavHost destination 全保留**（外部跳转/去监控/小组件照常直达）；路由字符串
  全部未动（外部跳转零牵连），新 route=focusPlaceholder。
- **改名 8 处**：底栏 label、FocusScreen 标题、StatsScreen 模块 chip、SummaryCardLogic
  小组件行「监控 X小时X分」、TimetableFocusNotification 渠道名+描述（**课表联动监控**，
  id 不变，装机渠道名不自动刷新属预期——v21 清单已注明）、AcceptanceStateChecker 期望表、
  strong_reminder_card「开监控」、SummaryCardLogicTest 两断言。**统计副标题 86 行 v2.9.20
  已改「时间、金钱使用趋势」，笔记里的旧触点失效**；其余页内「专注」文案按 8 处清单范围保持。
- **验收**：AcceptanceConfig 追加 v47 节（1 AUTO + 10 MANUAL：六 tab/空壳页/三态卡/三页
  静默抽查/豁免照发/小组件文案/渠道名/单测），AcceptanceConfigTest 同步 47；
  **单测 134 全过**（130+4：PageDisplayConfigTest）。
- **坑与待办**：①监控底栏图标已定稿换 **MonitorHeart**（12-11 渲染图四选一用户拍板，
  c281a7f，见记忆「v2.9.21 开工确认」节）；②强提醒链
  reconcile 有 2 秒节流，紧邻操作可能跳过一轮（与总开关既有行为一致）；③提醒(30xxx)按
  「随日历页」闸，如要独立成页另说；④B 切片（统计折叠+两挂起项）、C 切片（AI 底座）见
  next-batch-backlog-decisions，C 切片会话开场记得「继续问 PowerCal 保留项」。

## v2.9.20：页面文字简化（2026-12-11，**待装机验收**，code 46）

> 全程派子代理照清单回改、主会话跑测试分簇提交；清单成品在 `docs/text-audit/`（八份、
> 1454 条，含建议稿与用户复核痕迹）。以后改任何用户可见文案，先查清单再动代码。

- **工程本体**：8 簇用户可见文字清单（01 专注 159 / 02 日历 393 / 03 设置 364 / 04 记账 250 /
  05 统计 62 / 06 通知规则 88 / 07 杂项 29 / 08 通知与小组件 109），用户逐簇复核后回改：
  **改 99 / 删 7 / 保持 1348**，9 笔提交（f742cd7 错别字、6691011 专注+排版、ad11c85 日历、
  e93b4cb 设置、76db708 记账、e555958 统计、f12baf1 通知规则、ed549b6 死代码、5d2c463
  通知小组件），每笔单测 130 全过。
- **顺手修的 bug**：`ManageBookkeepingDialog.kt` 内置分类行拼接——Kotlin if/else 表达式作
  `+` 操作数会吞掉后续 `+`，内置分类因此丢「· 已归档」；最小修复=if 表达式加括号。
- **删除项**（核对点）：ICS 日历页「· 上次导入」行（`lastImport` 变量一并删，
  `viewModel.icsLastImportLabel()` 函数保留）、记账引导第 4 条、统计页图表说明、规则页
  重复提示等，全列在 docs/text-audit/ 各清单「~」行。
- **排版**：专注页 4 处列表间距 `Arrangement.spacedBy(2.dp/4.dp)`（文字变短后防挤压）。
- **渠道错别字**：代办→待办（TodoNotification.kt 渠道名/描述 4 处 + KDoc）；**装机渠道名
  不自动刷新**（系统限制），重装/清数据才见新名——v46 清单已写明属预期。
- **保持不动**（耦合，勿再"简化"）：状态词（代码比较值）、「安排到日历」、种子分类/账户/
  内置规则名、「失败：{x}」startsWith、微信测试草稿模拟文案、正则示例 placeholder、
  单测锁定文案 5 文件（DurationFormat/SummaryCard/TimetableCard/TodayPlanCard/
  StrongReminderCard）、渠道名 16+ 条（`AcceptanceStateChecker.kt` 渠道展示表两处同步）。
- **严禁动**：BillParser.kt、CampusCardOcrParser.kt、DetectionHelper.kt（解析关键词耦合）。
- **验收**：AcceptanceConfig 追加 v2.9.20/code 46 节（1 AUTO + 7 MANUAL），已同步
  AcceptanceConfigTest（current=46、byVersionCode(46)）；发版构建单测 130 全过。

## v2.9.19：一键验收 + 验收清单折叠（2026-12-08，**待装机验收**，code 45）

> 需求（B 档拍板）：验收助手加「一键验收」——自动跑完机器能做的部分但不控制屏幕；
> 另加两条 UI：版本分区可收起（**热区仅箭头**）、已勾项打勾后不立即收起（退出重进才收成单行）。

- **一键验收（B 档）**：`AcceptanceViewModel.runOneClickAcceptance()`——采集快照 → 更新自检
  smoke（复用 `AcceptanceSelfCheck.runSmoke`）→ **串行执行 6 个安全触发器**（各隔 1s：
  测试通知/测试草稿/Canvas 单轮/Canvas 全量/健康检查/小组件刷新）→ buildReport 自动进剪贴板 →
  汇总存 Prefs（`oneclick_at`/`oneclick_summary`）。强提醒试弹/TTS 试播属感官打扰**不进一键**
  （`TriggerDef.oneClickSafe` 标记，`AcceptanceConfig.oneClickTriggerIds` 过滤，单测断言）。
- **触发器分发重构**：`runTrigger` 的 when 体抽成 `triggerBody(id)`（suspend 纯执行返回文本），
  手动点击与一键共用；两处 `return@runTriggerJob` 改为分支 if/else 表达式；
  canvas_run_once 原直调 finishTrigger 改为统一走 runTriggerJob（行为等价，多套 busy/runCatching）。
- **版本分区折叠**：Dialog 层 `remember { mutableStateMapOf<Long,Boolean>() }`，默认仅
  `checklists.last()`（v2.9.19）展开、不持久化；**热区只在箭头 IconButton 上，点标题不折叠**
  ——与设置页 SettingsCard 整卡热区（v2.9.18 定稿「勿再改小」）是**有意差异**，两条互不影响。
  条目 items 用 `if (expanded) items(...)` 条件发射；收起态保留 summary+进度行+箭头转向动画。
- **已勾项单行收起**：`beginSession()` 在弹窗打开时快照 checkedByCode 进 `UiState.initiallyDone`
  （会话内不更新）→ 渲染时「当前已勾 ∧ 打开时已勾」才渲染紧凑行（✓ Icon+标题，整行 alpha 0.55，
  hint 隐藏；点行=反勾恢复完整行）。本会话新勾的保持完整行，退出重进才收。
- **手动触发器区移除（装机前定稿，用户拍板整区全删）**：安全触发器由一键验收串行执行后手动区已冗余——
  Dialog 整节删除，`runTrigger`/`runTriggerJob`/`finishTrigger` 一并移除，`triggerBody` 仅剩一键调用；
  强提醒试弹/TTS 无手动入口，强提醒链路由 CHECK_NEXT_STRONG 与 smoke 验证；报告「触发器上次结果」节保留。
- **版本节 v45**：1 AUTO（CHECK_DB）+ 6 MANUAL（一键批跑/排除项/手动区移除/分区折叠/勾后收起/单测），
  triggers = allTriggers（报告标题映射用）。AcceptanceConfigTest：44→45、byVersionCode 加 45、
  新增「安全触发器不含强提醒类」用例。
- **验收**：单测 130 全过（129+1），assembleDebug 通过。装机后**用一键验收本身做本版验收**
  （自举）：确认批跑顺序间隔、剪贴板报告、折叠热区、勾后收起时序。
- **一键验收边界**：状态自检 PASS ≠ 行为验收通过（汇总里自动项/人工项分开计数）；
  已排程闹钟查不到（查库近似）；渠道惰性创建=提示非 FAIL。C 档（事件埋点表让「通知已发出」
  可自动判）未做，可行性结论见记忆 one-click-acceptance-feasibility。

## v2.9.18：设置页分区折叠（2026-12-08，**待装机验收**，code 44）

> 需求：设置页每个分区可展开/收起，默认收起。三问用户拍板：**每次进入全收起（不持久化）/
> 收起带状态摘要/独立展开（非手风琴）**。纯 UI 改动，不碰业务与数据库。

- **单文件改动 `settings/SettingsScreen.kt`**：`SettingsCard` 加 `expanded/onToggle/summary`
  三参——头部行可点、右侧 `ExpandMore` 箭头 `animateFloatAsState` 转 180°、内容
  `if (expanded)` + `Modifier.animateContentSize()`；摘要仅收起时显示（labelMedium 灰字）。
  展开状态 = Screen 层 `rememberSaveable { mutableStateOf(emptySet<String>()) }` + `toggleSection`
  （item 键即分区标题；不持久化故旋转不丢、冷启动全收起）。
- **摘要口径**（全部从已有 state 推导，零新查询）：权限与监控 `N/5 已开启`（五权限计数）、
  免扰时段 `已开启 HH:mm–HH:mm/未配置时段/已关闭`、记账每日提醒 `已开启 HH:mm/已关闭`、
  强提醒 `已开启/已关闭`、课程作业导入 `已配置/未配置`（按 token 非空）、桌面小组件
  `已选 N 分类`（空则不显示）；强拦截/数据与备份/诊断/验收助手/隐私与关于为纯动作卡无摘要。
  新增私有 `formatMinuteOfDay`（Locale.ROOT HH:mm）。
- **坑与注意**：①强提醒卡的 `StrongReminderConfig.load` remember 从内容 lambda 提到 item 层——
  收起后内容不重组，摘要仍需读总开关；②`rememberSaveable { mutableStateOf(setOf()) }` 的
  Set 走 Serializable 存 Bundle，可直接用；③收起会销毁卡内容——各卡均「改动即持久化」，
  无未保存状态丢失风险；④`AcceptanceConfigTest` 硬编码当前 versionCode（43→44），
  与「测试 dbVersion 要跟 EXPECTED 同步」同类坑。
- **验收**：清单已入 `AcceptanceConfig`（v2.9.18 节，1 AUTO + 6 MANUAL：默认收起/展开收起动画/
  摘要实时/独立展开/旋转保留重进收起/无摘要卡）。单测 129 全过，assembleDebug 通过。
- **热区修复（用户验收反馈）**：初版 `clickable` 在 20dp padding 外圈之内，卡片四周 20dp 是
  死区。改为 padding 拆回头部/内容两段、`clickable` 置于 padding **之前**——热区覆盖整张收起卡
  （贴边可点、波纹到边）；展开时头部底 padding 收到 10dp 保持原「标题→内容 10dp」节奏。
- **波纹回退（定稿）**：grilling 拍板的限半径 32dp 波纹（`a019115`）用户真机试用后否掉——
  「改回去」恢复 M3 默认整卡波纹（`clickable(onClick)` 即可），**热区整卡修复保留**。
  结论：折叠卡头部波纹勿再改小，默认波纹 + 整卡热区就是想要的形态。

## v2.9.17：记账附件（2026-12-07，**已装机验收通过**，code 43）

> 需求：记账备注可挂图片/视频。设计三问用户拍板：①**拍照+相册**（视频仅相册选，不录像）；
> ②**每笔 9 个 + 图片压缩**（长边 1600px JPEG q85，视频原样）；③附件**进 ZIP 备份**。

- **数据**：新表 `book_transaction_attachment`（transactionId/fileName/kind IMAGE|VIDEO/mime/
  sizeBytes/displayOrder/createdAt，Index(transactionId)），Room **v17→v18**
  （`MIGRATION_17_18`：CREATE TABLE + 同名索引，同 ICS 迁移口径）。全库无外键惯例 →
  删流水在 `BookkeepingRepository.deleteTransaction/deleteTransactions` 手动清行+删文件
  （先删文件再删行）；导入批次删除不经过这两条路且批次流水无附件，无需处理。
- **文件区 `filesDir/attachments/`（App 首个持久文件区）**：UUID 文件名与来源解耦。
  `bookkeeping/attachments/` 新模块 4 文件：`AttachmentPolicy.kt`（纯逻辑：上限 9/长边 1600/
  q85/sampleSize 2 的幂/mime→kind/UUID 文件名/ZIP 条目名映射，单测 5 例）、
  `BookkeepingAttachmentStore.kt`（stageImageFromUri 压缩拷贝+EXIF 烤进像素/
  stageCameraFile 就地压/stageVideoFromUri 原样拷/decodeBitmap 缩略图与视频首帧/
  pruneMissingFiles+sweepOrphanFiles 对账/wipeFiles）、`AttachmentSection.kt`
  （AttachmentEditorSection 附件条+64dp 缩略图 chips+删除叉/AttachmentViewerDialog 全屏看图/
  openVideoWithSystemPlayer 调系统播放器）、单测 `AttachmentPolicyTest`。
- **UI（都在 TransactionEditorDialog，App 无独立详情页）**：备注下方附件条（拍照/相册选图/
  相册选视频 三选 AlertDialog，BulkCategoryDialog 样式）；TakePicture 需预建目标文件
  （pendingCameraFile），相机权限 RequestPermission 先行（Manifest 新增 CAMERA + FileProvider
  `${applicationId}.fileprovider` + `res/xml/file_paths.xml` files-path attachments/）；
  暂存文件在取消/关闭时统一删（dismissWithCleanup），保存成功才落库不清理；
  **保存流改挂起**：`addTransaction/updateTransaction` 变 suspend（返回 id/Boolean），
  保存成功后 attachStaged(newId, pending)；编辑态移除已存附件记 removedIds 保存时统一删；
  列表行金额前 🖼×N 角标（UiState.attachmentCounts，observeCounts GROUP BY 流）。
  点图全屏（VIEWER 2400px），视频 Intent ACTION_VIEW+grantUri。
- **备份（重要口径变化）**：`SCHEMA_VERSION 1→2`，payload 加 `bookAttachments`
  （**JSON 导出也含附件行**，但附件文件只在 ZIP：`attachments/<fileName>` 条目）；
  importJson 接受 schema {1,2}（旧 v1 备份附件空表随流水清）；新方法 `restoreFromZip`：
  ZipInputStream 流式解包（JSON 限长 50MB）→ 附件文件先解 cacheDir/restore_attachments →
  importJson 成功后整体换入 attachments/（失败不动本机文件）——**顺手补齐：ZIP 备份此前
  只能导出不能恢复**（恢复入口只收 JSON）；仅 JSON 恢复后 pruneMissingAttachments+
  sweepOrphanFiles（同机重装场景文件还在磁盘，附件可存活）；设置页恢复按钮收
  application/zip，文案与恢复完成消息更新（含「附件 N 个」）。
- **验收助手**：`AcceptanceConfig.checklists` 追加 v43 节（1 AUTO + 12 MANUAL，含 ZIP 导出/
  恢复/取消清理/删除清理等）；`EXPECTED_DB_VERSION=18`。**已知显示误差**：v42 节的
  「user_version = 17」AUTO 项在 v43 上会以 18 显示 PASS（checker 用全局期望值，标题是历史文案）。
- **范围决策**：草稿编辑器不做附件——草稿确认记账生成全新 id（draft id 不随交易走），
  附件只挂已落库交易。
- **已知边界**：取消时若有图片还在压缩中，该文件可能残留（罕见，下轮 sweepOrphanFiles 清）；
  视频无大小上限（用户选择）；OPPO 相册选择器走 Photo Picker（minSdk 24 回退 OPEN_DOCUMENT）。
- **版本 2.9.17/code 43**；新增依赖 `androidx.exifinterface:exifinterface:1.3.7`。
  装机验收清单见 App 内设置→验收助手 v43 节。
- **装机验收（2026-12-07）**：42→43 覆盖安装，adb 核查全绿——user_version=18、
  流水 145 笔与装前快照一致、新表 8 列+索引就位、启动无 FATAL、更新自检 smoke
  PASS 4/4；12 项 MANUAL 用户在验收助手里逐项验证通过。

## v2.9.16：验收助手（2026-12-07，**已实现待装机验收**，code 42）

> 需求：App 内置验收工具，减少每次装机验收的麻烦。四项能力：**状态核查**（免 dumpsys/logcat）、
> **手动触发器**（一键触发异步行为）、**版本验收清单**打勾+一键导出、**更新自检**（覆盖安装后
> 自动跑只读 smoke）。观感类判定（通知样式/秒撤/组件渲染）仍需人眼，助手只负责触发+展示。

- **新模块 `settings/acceptance/`（5 文件）**：
  - `AcceptanceConfig.kt`：纯数据。`VersionChecklist / CheckItem(AUTO|MANUAL) / TriggerDef`；
    首批两节——2.9.15(code 41) 剩 5 项日常验证全 MANUAL（③通知点击 ④状态保留 ⑤飞行模式
    ⑥夜间跳过 ⑦重启恢复）；2.9.16(code 42) 自身 9 项（3 AUTO + 6 MANUAL）。8 个触发器 id
    常量 + 3 个 AUTO 检查器 id 常量（CHECK_DB/CHECK_WORKERS/CHECK_NEXT_STRONG）。
    新版本在 `checklists` 追加一节即可，勾选进度按 versionCode 键控自动重置。
  - `AcceptanceStateChecker.kt`：纯逻辑（单测 14 例）。**16 渠道期望静态表**
    `channelExpectations`（id 抓自各创建点常量，实测 16 个非 15）；AUTO 检查器
    `runAutoCheck`；smoke 合并 `mergeSmokeResults`；`needsSelfCheck`；Markdown 报告
    `buildReport`（ZoneId 可注入）。
  - `AcceptancePrefs.kt`：prefs `"acceptance"`：勾选 `done_<code>_<itemId>`、
    `last_seen_version_code`、smoke 报告（at/pass_count/failures）、触发器上次结果。
  - `AcceptanceViewModel.kt`：AndroidViewModel + container。refresh() 采集快照（版本 /
    DB user_version via `openHelper.readableDatabase.version` / 权限五项 / 渠道比对 /
    周期任务 / 下一提醒合并取最近 3 个 / 条数）；runTrigger 按 id 分发 8 个触发器；
    导出=剪贴板 + SAF（`CreateDocument("text/markdown")`）。同文件 `AcceptanceSelfCheck`：
    共享采集器（gatherWorkerStatuses/gatherStrong）+ `maybeRunAfterUpgrade`
    （Application 启动协程尾部调用，lastSeen≠当前 → delay(8s) → 只读 smoke → 存 Prefs）。
  - `AcceptanceDialog.kt`：全屏 Dialog（Surface 0.96×0.9 圆角 24），分区：自检横幅
    （异常 errorContainer 标红+可重跑）/ 状态核查 / 触发器（按钮+上次结果）/ 清单
    （AUTO 亮灯、MANUAL Checkbox、进度 N/M）/ 导出行；无 BackHandler。
- **三处接入**：SettingsScreen 诊断卡后插「验收助手」入口卡（开 Dialog，open 状态记在
  item 内）；FocusBookApplication 启动协程尾部 `AcceptanceSelfCheck.maybeRunAfterUpgrade`；
  build.gradle versionCode 42 / versionName "2.9.16"。
- **关键复用**：`StrongReminderScheduler.collectTrackedItems`（internal suspend，单模块
  可直调）+ `nextTriggerAt` 算强提醒链下次触发；`CanvasAutoImportScheduler.runOnceNow`；
  `HealthCheckReceiver.runCheck`（suspend）；`StrongTtsService.speakFromAlarm`；
  强提醒试弹=合成 `StrongCardSpec`（type=REMINDER、itemId=-1）→ `post(ongoing=false)`。
- **坑（本次编译三轮修正，后续版本引以为鉴）**：
  1. WorkManager 2.12 的 ktx `await()` 对 `getWorkInfosForUniqueWork` 返回的
     ListenableFuture **不可用**（只匹配 `Operation.await`）→ 改 `.get(5, SECONDS)`
     同步取（调用方已在 IO 线程）。
  2. **非内联局部函数参数**（`block: () -> Int`）内不能调 suspend；runCatching /
     buildList / let 等内联块才可以。daoCounts 改逐项 `runCatching { name to dao.count() }`。
  3. `a to (b ?: c)` 必须带括号：`a to b ?: c` 会把 elvis 绑到 Pair 上（Pair 可空类型）。
  4. 每日汇总/Canvas 都有配置开关（`DailySummaryConfig.enabled` / `CanvasImportConfig.autoEnabled`），
     关闭即 cancelUniqueWork → worker 检查必须按开关判定期望，停用显示「已停用（配置关闭）」
     不算异常。
- **边界声明**：「下一个提醒」为查库近似（App 不用 setAlarmClock，系统侧查不到本 App 闹钟）；
  OPPO 闹钟对齐 ±40min；渠道惰性创建显示「未创建（触发后出现）」；TTS 试播受
  ttsEnabled/免扰静音两道开关，结果行有提示。
- **测试**：`AcceptanceConfigTest` 7 例 + `AcceptanceStateCheckerTest` 14 例；全量
  testDebugUnitTest **124 例全过** + assembleDebug 过。无 DB 迁移、无 Manifest 改动。
- **装机验收清单**（App 内设置→验收助手页有同款可打勾导出）：41→42 覆盖安装自检横幅 PASS、
  状态核查与 adb 抽查一致、8 触发器逐个点 logcat 无崩溃、勾选杀进程重进保留、
  复制/存文件 Markdown 完整。

## v2.9.15：Canvas 作业自动导入（2026-12-01，**已实现待装机验收**，code 41）

> 需求：每天自动导入 Canvas 作业，昼间每小时一次、夜间跳过。设计三问用户拍板：
> ①夜间窗口 **23:00–8:00**；②发现新增→发**高优先级通知**（无新增静默）；③失败**连续 3 次
> 才发一次提醒**，成功清零。

- **复用链路**：Worker 直接调 `CanvasImportManager.import()`（externalKey 对账保留完成
  状态、落库后汇总常驻/截止闹钟自动刷新、lastImport 记录，全套现成）。
- **调度**（同 DailySummaryScheduler 模式，WorkManager 周期任务开机自动恢复，无需 BOOT）：
  `PeriodicWorkRequest 1h + NetworkType.CONNECTED`，**夜间窗口由 Worker 内自判短路**
  （周期任务表达不了时段）；整点有漂移，可接受。ColorOS force-stop 后不调度 →
  应用启动 scheduleFromConfig 里**补导兜底**：开着+有密钥+白天+距上次成功 ≥2h →
  额外 enqueue 一次 unique OneTime（导入幂等，与周期 tick 撞车无害）。
- **新文件 3 个**（`todo/canvas/`）：
  - `CanvasAutoImportPolicy.kt`：纯函数（单测 3 例）——`isNight`（23:00–8:00 边界）、
    `shouldNotifyFailure`（==3）、`catchUpNeeded`（从未成功或 ≥2h）。
  - `CanvasAutoImportWorker.kt`：CoroutineWorker。夜间/token 空→短路（不计失败）；
    成功 markAutoSuccess+清零，added>0 发通知；失败 markAutoFailure 计数，==3 发一次。
    渠道 `canvas_auto_import`（IMPORTANCE_HIGH，名「作业自动导入」，**渠道名系统固化**）、
    id `NotificationIds.CANVAS_AUTO_IMPORT=90_004`、点开去日历页、非 sticky 可划掉。
  - `CanvasAutoImportScheduler.kt`：scheduleFromConfig/schedule（关→cancelUniqueWork）、
    runOnceNow（REPLACE OneTime，「立即测试」按钮与补导共用）。
- **状态存储**：沿用 prefs `"canvas_import"`：`Config` 加 `autoEnabled`（Gson 旧 JSON 缺
  字段→基本类型默认 false，存量兼容）；新 keys last_auto_at / last_auto_success_at /
  last_auto_summary / auto_fail_count，不覆盖手动导入摘要。
- **挂接**：FocusBookApplication.onCreate（DailySummaryScheduler 旁 scheduleFromConfig）、
  SettingsViewModel（canvasState 加 lastAutoLabel；saveCanvasConfig **仅开关变化时重排**——
  文本框每键都持久化，别每次 enqueue UPDATE）、SettingsScreen Canvas 卡（开关行+
  「立即测试一轮」按钮+「上次自动导入」状态行；测试后 6s/14s 两次 refreshCanvasStatus）、「隐私与关于」文案+Canvas 三处注释口径改「手动+可选自动」。
- **版本 2.9.15/code 41**；compileDebugKotlin + testDebugUnitTest 全过
  （新增 `CanvasAutoImportPolicyTest` 3 例）。无 DB 迁移、无 Manifest 改动。
- **并入顺手修（2026-12-01）**：Outlook 日历页月网格改**默认收起**——
  `IcsCalendarPage.kt:122` expanded 默认 true→false，与第一页自建日历/总览卡/
  已完成列表口径统一；仍 rememberSaveable（不持久化，当次展开会话内保持）。
  另发现 `CalendarScreen.kt:130` 有被同名局部变量遮蔽的 `calendarExpanded` 死代码，
  无引用未动，后续清理可删。
- **并入顺手修（2026-12-06）**：非专注页按系统返回键偶发「原页面缩到中间→转专注页」。
  根因：设备 Android 16 + targetSdk 37，系统对 36+ 默认强制 predictive back，
  系统先按「将退出应用」播回桌面的窗口缩小动画，应用内 Navigation 又弹回起始页（专注），
  两边抢返回错位。修复：`ComposeShellActivity` 加
  `android:enableOnBackInvokedCallback="false"` 显式退出（官方临时开关），返回恢复
  Android 15 前行为——非专注页直接淡切回专注，专注页按返回正常退出。属本批 Manifest 改动
  （上条「无 Manifest 改动」指 Canvas 功能本身）。
- **装机验收清单**：①覆盖安装 autoEnabled 默认关、旧 token/摘要完好；②开开关（已有
  密钥）→补导立即跑一轮，或点「立即测试」：新增→高优通知+汇总常驻刷新，无新增→静默；
  ③通知划掉不弹回、点击进日历页；④勾完成一条→下一轮「新增 0·更新 N」完成状态保留、
  无通知；⑤飞行模式 3 轮→失败通知恰一次，恢复网络计数清零；⑥夜间边界靠单测，真机可
  23 点后点「立即测试」看 logcat `CanvasAutoImport` "night window, skip"；⑦重启手机→
  周期任务自动恢复；⑧关开关→任务取消不再跑；⑨Outlook 日历页进页默认收起（一周行），
  点「展开」出整月。⑩非专注页按系统返回键→直接淡切回专注页，无缩小动画；专注页按返回→
  正常退出回桌面（覆盖安装后需重开一次 App 让 Manifest 生效）。

- **装机代验收实测（2026-12-06，OPPO 真机，code 40→41 覆盖安装）**：
  - **通过**：①覆盖安装 autoEnabled 无键默认关、token/摘要完好；⑩记账/设置按返回
    →直接淡切回专注（无缩小中间帧）、专注页按返回正常退出；②开开关→补导立即跑
    （Worker SUCCESS「新增 0 · 更新 11」，无新增→静默无通知），周期任务注册
    （+59m NET）、force-stop 重启后 scheduleFromConfig 自动重注册（+58m）；
    ⑧关开关→JobStatus 清零任务取消，恢复装机原状（关）；⑨Outlook 页进页默认一周行，
    「展开」出整月/「收起」复原。
  - **留用户/日常验证**：③通知点击进日历页、划掉不弹回（本轮无新增未触发通知）；
    ④勾完成→下轮状态保留；⑤飞行模式 3 轮失败恰一次通知；⑥夜间 23 点后「立即测试」
    看 logcat skip；⑦手机整机重启。
  - **小瑕疵（不阻塞，待后续顺手修）**：
    a. 打开开关的当次会话里，「上次自动导入」状态行不即时出现（6s/14s 刷新只挂测试
       按钮，开关→补导路径没刷）；重启 App 后显示正常。
    b. 自动导入运行后「上次导入」（手动摘要行）也被刷成自动那轮结果（import() 共用
       路径写 last_import_*），与「不覆盖手动导入摘要」口径不符；信息无损
       （last_auto_* 独立保存），仅两行显示趋同。
  - **观察**：开开关瞬间补导 OneTime 与周期任务首 tick 并发双跑（两条 import 日志），
    幂等对账兜住、无重复数据，与设计预期一致。
- **坑**：Compose 函数体里变量声明必须在使用点之前（Kotlin 顺序解析，testTick 放
  LaunchedEffect 后面直接 Unresolved reference）。

## v2.9.14：Wakeup 同款强提醒——大窗格+语音播报，四类条目通用（2026-11-30，**已实现待装机验收**，`414910b`+`e1a874b`，code 40）

> 背景：用户拿 Wakeup 课程表截图（桌面横幅/通知栏/锁屏同一张大卡：时间+教室大字、
> 课程名、点线分隔、红字「1 分钟后上课」、右侧「免打扰已开启」）问可行性并定稿设计；
> 随后扩范围：**不止课程，日程/待办/提醒三类同样可设强提醒（仅文案不同），强调色逐条可改**。
> 可行性结论（Explore 摸底）：全仓库零 RemoteViews（res/layout 为空，需从零写 XML，
> minSdk 24 覆盖 DecoratedCustomViewStyle）；课程=ICS 日程，有名称/教室/起止时间；
> 复用 v2.9.7 TimetableFocusScheduler 链式闹钟模板+TimetableFocusLogic+
> NotificationIds 分段+EXTRA_ROUTE 跳转。

**设计定稿（2026-11-30，grilling 四轮共十六问+TTS，用户拍板）：**
- **范围=四类条目各加「强提醒」开关**：日程（含 ICS 课程）/待办/提醒；作业/截止
  本版不加。DB 一次加齐两列：`strongReminderEnabled`+`strongReminderColor`
  （DB v16→17，DEFAULT 0/NULL；四类实体落表实现时确认）。默认：ICS 导入课程默认开、
  其余默认关；ICS 再导入按 uid 匹配**保留**用户改过的值。
- **触发=替换原到点通知**：开关开的条目，到点不弹原通知、改弹大卡（时刻不变）。
  有自身提醒时刻的用原时刻；没有的（ICS 课程、未设提醒的日程/待办）用「提前量」
  独立设置（默认 1 分钟，Wakeup 同款），与专注 lead 互不影响。强提醒**豁免免扰**
  （照弹不顺延，同 v2.9.11 截止先例）。
- **与 v2.9.7 轻通知合并**：课程到点不再发轻通知，由大卡承接；到点专注链路
  （chained alarm）照旧不动。
- **点卡与按钮=按类型**：点卡跳对应页（课程→课表/日历、日程→日历、待办/提醒→
  各自列表）；按钮：课程「开专注」、待办/提醒「✓ 完成」、日程无按钮。
- **生命周期=常驻+统一自动撤**：日程/课程挂到结束（上课中换「正在上课」文案）；
  待办完成即撤、未完成挂到时间窗结束（间隔型到当天 24:00）；**提醒按条目自身的
  通知设置来**（原通知怎么常驻/撤，大卡照搬，不另设兜底）。
- **文案=按类型默认模板+可自由修改**：默认课程「X分钟后上课」、日程「X分钟后
  日程开始」、待办「X分钟后到待办时间」、提醒「提醒时间到」；设置页四条模板可
  编辑（占位符 {标题}{教室}{分钟}），可一键恢复默认；卡样式统一。
- **颜色=逐条选色，作用=通知卡底色**：四类编辑器各加颜色选择（预设色板），存
  strongReminderColor；未选=默认深色磨砂底+红倒计时（Wakeup 同款）；选色→卡片
  背景用该色，文字/点线按底色亮度自动黑/白对比保证可读。
- **外观版式（第四轮定稿）**：标题行按类型映射——课程/日程「时间段+教室(有则
  显示)」大字+第二行名称，待办/提醒=条目标题大字+第二行时间；背景默认深色半透明
  +白字固定；右下角小字=免扰中「免打扰已开启」、否则显示时间段；细节默认：上课中
  同卡换文案「正在上课 · 时间段」不变色；缺字段降级（无教室省教室/无时间段显示
  「全天」/名称第二行兜底）；点线分隔保留；按钮=文字胶囊；右上角 app 图标系统固定。
- **语音播报=可设置带默认**：总开关（默认开）+「免打扰时播报」（**默认关**——
  免扰时段默认只弹不播，想听再开）+**播报内容可设置**（独立模板，默认=读当次
  卡片文案，同样占位符/恢复默认）；音量走**闹钟流**（音量独立、不易被媒体盖住，
  免扰时段是否播由上面开关管）；从闹钟 receiver 触发系统 TTS（TextToSpeech），
  后台受限则退前台服务 mediaPlayback；真机验证 ColorOS 中文 TTS 引擎
  （没有则引导安装）。
- **总开关**：设置页加「强提醒总开关」，一键全停（通知+TTS），条目上的开关/
  颜色保留不动，重开即恢复。
- **次要默认（未单独拍板，按此实现，验收留意）**：同一时刻多条各弹各卡（TTS
  顺序播）；连堂下课撤卡后下节再弹；新闹钟段纳入开机重排；ICS 再导入时间变更
  重排；间隔型待办每次到点都弹播；已完成/过期不弹；heads-up 仅弹出瞬间、之后
  常驻通知栏；ColorOS 智能通知简化/锁屏降级为验收观察项，被简化则回退系统富样式。
- **展示两步走**：①四类触发链路+TTS+系统富样式通知先跑通；②RemoteViews 大窗格
  替换展示层（HIGH 渠道 heads-up+锁屏可见；渠道名一次定好——v2.9.11 渠道名固化
  教训）。新 requestCode 段避开 43001（专注）/2_000_000+（截止）。
- **顺手修错别字**：全 app「代办→待办」（纯字符串；**通知渠道名系统固化改不动**，
  涉及渠道保留旧名或换新渠道 id，实现时评估）。
- **验收清单草案**：①四类开强提醒后到点只弹大卡（原通知不再出现）；②横幅三处
  （桌面/通知栏/锁屏）；③TTS 播报随类型/模板正确；④免扰时段通知照弹、TTS 默认
  不播（「免打扰时播报」开则播）；⑤开关默认值（ICS 1/其余 0）+ICS 再导入保留；
  ⑥逐条颜色生效+未选回退红；⑦课程大卡「开专注」真启动专注；⑧上课开始换
  「正在上课」、下课自动撤；⑨待办完成即撤/间隔型当天 24:00 撤；⑩提醒大卡生命
  周期跟随提醒自身设置；⑪文案/TTS 模板改后生效、恢复默认生效；⑫提前量改动不
  影响专注 lead；⑬点卡跳对应页+按钮按类型生效；⑭总开关一键全停再开恢复；
  ⑮播报走闹钟流（媒体/铃声静音不影响，闹钟音量独立可调）；⑯外观：标题行映射/
  缺字段降级/默认深底与逐条底色（文字对比可读）/右下角小字；⑰全 app 无「代办」
  错别字（固化渠道名除外，如有）。
- 版本 2.9.14/code 40（预估）；工作量约 2 个版本节点，按两步走拆提交。

**实现记录（2026-11-30，同日实现完毕，两步提交 `414910b` ①链路 / `e1a874b` ②大窗格；真机 2.9.14 装机成功、DB v16→17 迁移验证通过、零崩溃；单测 100 项全过）：**
- 落表确认：四实体=ics_event / calendar_event / todo / reminder_item，各加
  `strongReminderEnabled INTEGER DEFAULT 0` + `strongReminderColor TEXT`（MIGRATION_16_17 八条 ALTER）。
- **存量数据注意**：迁移后已有 ICS 课程开关=0（设计口径「默认开」只对新导入生效），
  真机验收前**重新导入一次 ICS** 即可让全部课程默认开强提醒。
- 模块 `core/strongreminder/`：Config（SharedPreferences+Gson，PREFS strong_reminder）、
  Card（纯函数：标题行类型映射/{分钟}渲染纯数字/亮度对比 colorsFor）、Notification
  （渠道 `strong_reminder`「强提醒」HIGH+锁屏 PUBLIC；RemoteViews 大窗格+DecoratedCustomViewStyle，
  通知 id 段 300_000–349_999）、TtsService（前台 mediaPlayback+USAGE_ALARM 闹钟流，播完自停）、
  Scheduler（**链式闹钟 requestCode 44001**，全量重放+OnlyAlertOnce 换文案不重响，TTS spokenKey 去重）。
- 链托管范围：ICS 课程+**非重复**手动日程（弹卡→startAt 换「正在上课」→endAt 撤卡）；
  待办/提醒走各自 fire 拦截：TodoNotification.post 入口 + TodoReceiver 免扰豁免
  （强提醒跳过 QuietHours 顺延）+ CalendarReminderReceiver.showEventNotification 拦截 +
  ReminderNotification.post 入口（生命周期照搬 dismissMode，TTS 仅 ADVANCE/ON_TIME 播）。
- 待办大卡 occurrenceKey 恒 0（同条目单卡，cancel 可对上）；间隔型/时间点未完成挂到
  当天 24:00（复用 todoId+1_000_000 的 ACTION_END 撤卡闹钟）。
- ICS 再导入保留：整表替换前按 **(uid, recurrenceIdAt)** 抢救旧值（比设计的按 uid 更精确），
  新条目（含首导）默认开。
- 限制（已记录）：**重复手动日程**强提醒降级——无实例展开逻辑，仅在原提醒时刻弹卡
  （fire 分派路径），无 startAt 换文案/endAt 自动撤，卡为 ongoing 需手动清或下次覆盖。
- 集成点：StartupReceiver/FocusBookApplication 开机启动 reconcile；IcsRepository/
  CalendarRepository 写路径经 onEventsChanged 回调 reconcile；AppContainer 挂回调。
- 按钮链路：「开专注」=switchPreset(默认预设)；待办 ✓=repository.complete；
  提醒 ✓=转发 ReminderReceiver.ACTION_COMPLETE（贪睡/跳过链路未动）。
- 顺手完成：全 app「代办→待办」（TodoNotification 渠道名 4 处系统固化保留，代码注释已标注口径）。
- 验收坑预告：渠道名「强提醒」一次定好勿改；诊断用 `am broadcast -a …ACTION_STRONG_TICK
  -n com.example.focusreminder/.core.strongreminder.StrongReminderReceiver` 可手动触发链
  （debug 包可打未导出 receiver）；logcat 过滤 StrongReminder。

**追加：按名称管理（2026-11-30 当晚，用户四点拍板，装机验证通过）**
- 拍板：入口=**日历右上角「管理」按钮**（非设置页）；存量课程**装上即全部默认开**
  + 课程默认底色**天蓝色**；常驻方式固定「常驻到下课」不配置；**四类都按名管理**。
- 实现：`StrongNameRules`（prefs JSON，key=TYPE|名称，存文案/播报/提前量覆盖）；
  聚合编辑=`calendar/ui/StrongRuleManagerDialog`（四类按名列表+行内开关+编辑弹窗）；
  开关/颜色批量写同名实体（`setStrongEnabledByName`/`saveStrongRule`，提醒的提前量
  批量写 advanceMinutes），文案/播报/课程与日程提前量进规则表、运行时优先于全局。
- 存量 seed：`StrongNameRules.consumeCoursesSeed` 一次性旗标（键 courses_seeded_v1）
  + `IcsEventDao.enableAllStrongReminder`，Application 启动协程内执行；之后用户手动关的保持关。
- colorsFor(colorHex, type)：课程未选色=天蓝 #4FC3F7（黑字系）；其余类仍深磨砂白字。
- 规则读取点：Scheduler（课程/日程 lead 覆盖+template/tts 覆盖）、TodoNotification
  （statusLine=规则模板整体渲染）、ReminderNotification（tts 覆盖）、CalendarReminderReceiver
  （日程 template/tts 覆盖）。注意：开关行只写实体不动规则表（避免抹掉文案）。

**代验收实测记录（2026-11-30 晚，用户授权 adb 驱动 UI；`9cc61dc` 三修复）**
- ✓ 已验证：装机/DB v17/零崩溃；管理入口+按名列表（四类聚合、seed 全开、天蓝色点、
  历史过滤=已结束日程/停用提醒/已完成待办不显示）；编辑弹窗四件套；规则 prefs 落盘
  （720/800/810 三次写入）；**规则运行时读取**（诊断日志证实 ruleFor 返回 leadMinutes=810）；
  **真实弹卡两轮**（20:56/21:08 保存规则后链触发，RemoteViews contentView 加载、
  category=alarm、ONGOING、锁屏 PUBLIC）；TTS 前台服务闹钟豁免启动成功（FGS Allowed）。
- ✗ 实测三 bug 已修（`9cc61dc`）：
  1. **通知 id 碰撞**（弹→撤乒乓根因）：50_000 槽哈希下「未到提前量的课」的合法清理
     撤掉已弹课程的卡（诊断栈证实化学/微积分 cancel 撞生物卡 id）→ 宽空间映射；
  2. TTS 引擎绑定 BLOCKED → manifest queries TTS_SERVICE（修后 not bound 日志消失）；
  3. 写路径并发 reconcile 互踩 → 去抖 500ms + Mutex + 规则先落。
- ⚠→✓ **复验完成（12-01 凌晨，四轮二分定位根因）**：
  1. 大卡「弹出即被撤」（~100-400ms，reason=4）——app 内所有 cancel 调用点加栈日志
     证实**无调用者**（撤卡来自系统层，非本 app 代码）；
  2. A/B 对照（大卡 vs 极简卡同轮并弹）→ **RemoteViews 自定义视图是被撤诱因**；
  3. 二分③（完整布局删点线 View）→ **实锤：点线 View 的 `layerType="software"` +
     line shape 背景**——ColorOS（mbrain 智能通知模块/OplusNotificationFixHelper）
     校验含 software layer 的 RemoteViews 失败即以 app 身份撤除；
  4. **修复**：点线分隔改文本「· · · · · ·」（strong_dots TextView，深浅底由代码
     设色）；删 line shape drawable；
  5. **验证**：大卡存活（4 轮采样稳定=1）；锁屏通知组内展开**大窗格完整渲染**
     （天蓝底+大字时间段+教室+课程名，Wakeup 同款版式，截图 acc_23）；TTS 前台
     服务完整生命周期 3.2s（init+播报+自停，queries 修复后引擎绑定成功）。
- 附加修复（复验过程中实测发现）：通知 id 旧 spread 输出域仅 50_000，宽 span 形同
  虚设——改直接取模（~200 万域）；StrongNameRules 改 SharedPreferences 原生键值
  （Gson 整包反序列化间歇失败）；replay 首弹响铃/重放静默（OnlyAlertOnce 开关，
  替代 cancel+notify——同 id 高频 cancel+notify 触发 ColorOS 通知洪水丢弃）；
  reconcile 2s 节流；管理列表 Ellipsis。
- 验收遗留观察：**ColorOS 智能归组**——大卡被收进「时账」通知组，锁屏需展开组见
  完整大窗格；状态行/点线/按钮在折叠摘要中不显示（系统高度策略，展开组后可见）。
- 复验后已清理：测试用生物课规则（strong_name_rules 已清空）、A/B 试验代码、
  试验布局。诊断日志（logcat -s StrongRem：enter/done/branch）暂留，发布前删。
  **自然验收机会：全局提前量 15 分钟 → 07:45 会真实弹出「生物课 08:00」大卡+TTS。**

## v2.9.13：作业也加「安排到日历」（2026-11-25，`0614096`，code 39，**已装机验收 7/7 全过 ✅**）

> 用户追加：作业编辑器同加「安排到日历」。**复用 v2.9.12 全套**（beforeInstant +
> ScheduleToCalendarDialog），无新纯函数、无新单测（全项目 19 测试类回归通过）。

- `assignment/ui/AssignmentEditorDialog.kt`：说明文案下加「安排到日历」
  OutlinedButton + 空名拦截（内联小字「请先填写作业名称」，不弹选择器）；
  默认窗口 = `beforeInstant(dueAt)`（与截止同规则：截止前 1h~截止，临近/过期
  收敛当前分钟）；新建作业默认截止明天 23:59 → 默认排明天 22:59–23:59。
  创建日程：标题=作业名、**备注=课程**（选填带入）、无分类无提醒、不查 ICS 冲突。
  新**必传**参数 `onScheduleEvent: (CalendarEventInput) -> Unit`，CalendarScreen
  传 `viewModel::saveEvent`（模式同代办）。
- **验收清单**：①作业编辑器按钮渲染（新建+编辑都验）；②空名点按钮→内联错误
  不弹选择器；③新建作业（截止明天 23:59）→选择器默认明天 22:59–23:59；
  ④临近截止作业→收敛当前分钟（同 v2.9.12 ②）；⑤创建→Toast+日视图日程出现、
  打开日程编辑器备注含课程名；⑥日程与原作业共存（作业汇总常驻不受影响）；
  ⑦编辑/删除该日程正常。
- **装机验收（2026-11-25 下午，方式 A adb 代操作，7/7 全过）**：①按钮渲染（新建+编辑
  态都见，AlertDialog 一屏放下）✓；②空名点按钮→内联「请先填写作业名称」不弹选择器
  ✓；③新建作业（默认截止明天 11-26 23:59）→选择器默认 **11-26 22:59–23:59** ✓；
  ④编辑态跨月读取：Lab13（due 12-09 23:55）→默认 **12-09 22:55–23:55** ✓；
  ⑤创建→Toast「已安排到日历」+编辑器保持打开✓，日程编辑器实锤**备注=课程
  （VerifyCourse）**、时间/无分类/不提醒全对✓；⑥共存：总览「日程 1 条 · 作业 15 条」
  +月网格 26 号双点（蓝日程+紫截止）✓；⑦日程可打开编辑/删除（删后总览日程段
  回空态）✓。测试数据全清：日程删、两条 AcceptHW1 作业删、作业回 13 条（原数）。
- **验收坑（复用价值）**：a) 作业编辑器**编辑态无「取消」**（dismissButton 是删除，
  且删除**无确认弹窗**直接删——代操作时绝不乱点，关闭用点弹窗外部）；b) AlertDialog
  弹键盘会顶起布局，连填两框会串（先填→keyevent 4 收键盘→再点第二框）；
  c) 保存后确认入库要看**总览计数**（日视图作业段口径与总览不同，见下）。
- **待查观察（非本功能引入，v2.9.9 起口径如此，不阻塞）**：日视图作业区块的显示
  口径与总览不同——11-26 视图显示 due 12-19/12-26 的作业+已完成折叠块，却不含
  due 11-26/11-27 的作业（总览作业段都在）；疑似排序+截断或「更远截止」口径，
  下次动日历页时顺带查清。
- 版本 2.9.13/code 39。


## v2.9.12：代办/截止「安排到日历」（2026-11-24，`0c85263`，code 38，**已装机验收 8/8 全过 ✅**）

> **设计定稿（grilling 一轮三问，用户拍板）**：编辑器内一键创建（不跳日程编辑器）+
> 选择器含开始/**结束**时间 + **独立快照**（不联动，无 DB 迁移）+ 智能默认。
> 入口=代办/截止编辑弹窗表单尾部的「安排到日历」按钮（标题为空时提示先填标题，
> 不关弹窗）。注：App 没有独立"详情页"，点行即开编辑弹窗，故入口落在编辑弹窗。

- **纯函数层** `calendar/data/ScheduleToCalendarLogic.kt`（无 Android 依赖，单测 6 例）：
  `beforeInstant(anchor, now)`（锚点前 1h~锚点；锚点距今<1h 或已过期→开始收敛到
  当前分钟、结束=max(锚点, start+1h)）；`fullWindow(start, end)`（窗口原样，终点
  缺失/不足 1h 兜底 start+1h）；`tomorrowMorning(today, zone)`（明天 9:00–10:00，
  间隔代办/全天截止兜底）。
- **选择器** `calendar/ui/ScheduleToCalendarDialog.kt`：紧凑 Dialog——说明行+
  「开始/结束」两个 DateTimePickerField+结束≤开始时「创建」禁用并提示；确认回调
  `(start, end)` 由调用方落库，不查 ICS 冲突（快速路径，设计如此）。
- **截止编辑器**（CalendarEditorDialogs.kt CalendarTaskEditorDialog）：按钮放备注后；
  确认即 `viewModel.saveEvent`（标题/备注/分类带过去，allDay=false、无地点无提醒），
  Toast「已安排到日历」，编辑器不关；非全天默认 beforeInstant(dueMillis)。
- **代办编辑器**（TodoEditorDialog.kt）：新**必传**参数 `onScheduleEvent:
  (CalendarEventInput) -> Unit`（编辑器内构建 input；CalendarScreen 传
  `viewModel::saveEvent`，方法引用返回 Long 可 coerce Unit）；默认按策略——
  时间点=beforeInstant(startAt)、窗口=fullWindow(startAt, endAt)、间隔=tomorrowMorning；
  代办无分类传 null。
- **验收清单**：①截止按钮→默认截止前 1h~截止→创建→日视图出现该日程+Toast；
  ②临近（<1h）/已过期截止→默认收敛到当前分钟；③全天截止→明天 9-10 点；
  ④代办三策略默认：时间点前 1h~该点/窗口整段/间隔明天 9-10 点；⑤结束≤开始
  创建禁用；⑥创建的日程是普通日程（可编辑/删除/带分类色）；⑦原条目不受影响；
  ⑧标题空时点按钮→提示「请先填写标题」不弹选择器。
- **装机验收（2026-11-24 上午，方式 A adb 代操作，8/8 全过）**：①截止（due 18:00）
  默认 17:00–18:00、创建 Toast「已安排到日历」、日视图 0→1 日程（17:00–18:00 ·
  未分类）+月网格蓝点+总览计数联动✓；②临近（due 10:45，now 10:29）默认收敛
  10:30–11:30（向上取整+1h 兜底）✓；③全天截止→明天 11-25 09:00–10:00✓；
  ④代办三策略：间隔→明天 9-10、时间点（锚点 11:00）→10:36–11:36、窗口
  →11:00–19:00 原样✓；⑤结束 09:00<开始 10:30→红字提示+创建按钮 disabled
  （dump 父节点 enabled=false 双证）✓；⑥日程可正常编辑/删除✓；⑦日程与原
  截止共存（1 日程·1 截止）互不影响✓；⑧空标题→「请先填写标题」不弹选择器✓。
  测试数据 AcceptTest1/2/3/4 全清（3/4 未保存），日视图回 0 日程·0 截止·2 提醒，
  用户原数据未动。
- **验收坑（复用价值）**：`keyevent 111`(ESC) 会关整个编辑器弹窗（收键盘用 4，
  again）；DateTimePickerField 的值**不进 uiautomator dump**（验默认时间一律
  截屏）；Material 选时间是「日期→下一步→时钟」两步，时钟盘按 content-desc
  「N 小时/M 分钟」节点可直接自动选。
- 版本 2.9.12/code 38。


## v2.9.11：截止进常驻汇总 + 免扰豁免（2026-11-23，`8b1924a`+遗留修复 `984859e`，已出包 code 37，**未装机**）

> **背景与定稿（grilling 两轮，用户四条拍板）**：「截止」（calendar_task）与「作业」
> （assignment）高度重叠但通知割裂，做**轻量并入**（不动表结构合体）：①截止编辑器加
> 「截止前进常驻汇总」开关，与作业共用 200_001 一条常驻，**新建默认开、旧数据不动**
> （DB 默认 0）；②进了常驻的截止，到点**没设提前提醒才补弹一次**强提醒，已设的不重复弹；
> ③汇总通知**分区展示**——作业组在前、截止组在后，中间插「── 截止 ──」分隔行，
> 标题改「作业·截止」，headline「未完成 N 项 · 最近：…」；④**免扰不再覆盖截止**
> （日程/通用提醒/代办照旧顺延）。汇总口径两侧统一：未完成且未过期，过期不回常驻。

- **DB v15→16**：`MIGRATION_15_16` 一行 `ALTER TABLE calendar_task ADD COLUMN
  summaryEnabled INTEGER NOT NULL DEFAULT 0`（不建索引——14_15 的教训）。
- **双源汇总**：`AssignmentLogic.buildSummary(assignments, tasks, now, zone)`，task
  过滤=summaryEnabled && 未完成 && !allDay && dueAt!=null && 未过期；
  `AssignmentRepository` 构造加 `taskSummaryLoader` lambda（AppContainer 传
  `{ calendarTaskDao().loadAll() }`，无模块环）；`repostSummary` 委托
  `assignmentRepository.refreshSummary()`（划掉重发自动含截止）。
- **截止到点闹钟**：`CalendarRepository.rescheduleTaskDueAlarm(id)`（eligible=
  summaryEnabled && !allDay && 有 dueAt && 未完成未过期；setExactAndAllowWhileIdle）+
  `cancelTaskDueAlarm` + `hasEnabledReminder`；挂点 saveTaskLocked 尾部/setTaskCompleted
  （完成撤、撤销重排）/deleteTask/rescheduleAll。requestCode=2_000_000+taskId 避开
  reminder.id 空间。`CalendarReminderReceiver` 新 `ACTION_TASK_DUE` 分支：先刷常驻
  （过期退出）→ 有启用提醒行则止 → 无则 `TaskDueNotification.post`。
- **新文件** `calendar/notify/TaskDueNotification.kt`：新渠道 `task_due`「截止到点提醒」
  IMPORTANCE_HIGH（**不复用 assignment_due——渠道名系统固化**，避免「作业截止提醒」
  名不副实）；标题「已截止：<标题>」，可划掉一次性，无 deleteIntent 重发（与作业到点一致）。
- **通知段**：新 250xxx 段 `TASK_DUE_START/END` + `taskDueNotificationId`，
  `isStrongReminderId` 已加入（进 APP 清理）；与作业 200_100+ 分段防取模互撞。
- **免扰豁免**：`CalendarReminderScheduler.schedule` 对 itemType==TASK 跳过
  QuietHours.adjustFireAt 原点触发（同包无 import）；免扰卡文案改「（日程、代办、提醒）
  …截止到点原点触发，不受免扰影响」。
- **编辑器**：`CalendarTaskInput` 加 `summaryEnabled`；开关行在「提醒」chips 之后、
  「已完成」之前，`allDay` 时隐藏并强制 false 落库；新建默认 true、编辑读存量值。
- **顺带闭环 v2.9.9 遗留**：`SettingsViewModel.restoreBackup` 补
  `assignmentRepository.rescheduleAll()`（恢复后作业闹钟/常驻立即重排，不等下次启动）。
- 单测 `AssignmentLogicTest` 9 例全过（全项目 88 例）：分区/分隔行/仅截止组无分隔/
  截止四条过滤（全天/未勾/已完成/已过期）/双源最近/回归改名 headline「N 项」。
- **装机验收清单**：①新建截止默认勾开关→常驻出现截止分区（分隔行+标题「作业·截止」）；
  ②编辑旧截止不勾→不进；③勾完成→常驻行减；④划掉常驻→重发完整（作业+截止都有）；
  ⑤未设提前提醒的常驻截止到点：撤常驻+弹一次「已截止」可划掉；⑥设了提前提醒的到点
  只从常驻消失不弹；⑦全天截止不进常驻；⑧免扰时段内的截止提醒原点触发；⑨日程提醒
  仍被免扰顺延（回归）；⑩恢复旧备份不崩（summaryEnabled 缺字段默认 0）。
- **装机验收（2026-11-24 凌晨，方式 A 会话代操作，9.5/10 通过）**：迁移✅（user_version=16、
  旧 7 条全 summaryEnabled=0）；①新建默认勾+常驻出现截止分区（「── 截止 ──」分隔行+
  标题「作业·截止」+「未完成 N 项」）✅；②旧截止编辑开关默认关✅；③勾完成常驻 12→11✅；
  ④划掉常驻 StickyRepost 重发✅；⑤到点（未设提醒）撤常驻+弹一次「已截止」id=250008
  channel=task_due 可划✅；⑥设准时提醒的到点只弹提醒不弹 250xxx（活跃闹钟无 TASK_DUE）✅；
  ⑦全天截止开关隐藏+不进常驻+DB 0✅；⑧免扰开启时截止提醒 origWhen 原点不被顺延✅；
  ⑨日程免扰分支零改动（同函数 TASK 分支真机反证+adjustFireAt 单测）✅；
  **⑩恢复旧备份并入下次备份演练**。测试数据 5 条已删（截止回 7 条）、免扰恢复关闭、
  遗留提醒通知由进 APP 清理回收。
- **验收中发现并修复 3 处（`d520e7d`，已装真机回归）**：①「已设提前提醒到点不重复弹」
  原实现触发时查提醒行（提前提醒触发后行已删会漏判），改**排程时判定**（rescheduleTaskDueAlarm
  里 hasEnabledReminder 拦截，编辑改提醒经 saveTaskLocked 天然跟随）；②计划漏挂**截止写路径
  的汇总刷新**——CalendarRepository 构造加 `onTasksChanged` 回调（saveTask/deleteTask/
  setTaskCompleted 后调），AppContainer 接 `assignmentRepository.refreshSummary()`；
  ③**有提醒行的截止过期后常驻滞留**——CalendarReminderReceiver.handleFire 的 TASK 分支
  触发后补 refreshSummary（回归实锤：01:05:03 提醒弹出 21ms 后常驻刷新、过期条目退出）。
  修复后装机启动兜底 rescheduleAll 自愈验证同过。
- 装机后重开 MonitorAccessibilityService（覆盖安装会停）。


## v2.9.10：C 卡改版「今日安排」（2026-11-19，已实现+单测 9 例+出包 code 36，**未装机**）

> **需求定稿（grilling 一轮四问，用户确认）**：①修「只能显示 3 条」——不是渲染
> bug，是 TimetableCardLogic MAX_ROWS=3 定稿折叠设计，用户卡下方有大片空白，
> 行高不变、按卡片实际高度多显示；②改名「今日安排」，五类（日程/截止/提醒/
> 代办/作业）**按时间混排**+类型标记；③口径=今日为主+逾期不丢：日程=今日、
> 截止/作业=今日到期+已过期未完成、提醒=今天的+待确认、代办=全部未完成
> （无时刻排最前）；④整卡点击维持跳课表页（calendar_page=1）。

- **修条数 bug 的正解**：Glance 1.2.0 有 `androidx.glance.LocalSize`
  （CompositionLocalsKt，DpSize，SizeMode.Single 下=组件实际尺寸，已反编译确认）。
  `TodayTimetableContent` 按 `((height-56)/21).coerceIn(3,12)` 算 maxRows，
  全量行在渲染层 take——逻辑层返回全量行（不再传 maxRows），hiddenCount 改为
  `model.hiddenCount(shown)` 函数。
- **新文件** `widget/TodayPlanCardLogic.kt`（纯函数层）：输入普通化的五类
  PlanEvent/PlanTask/PlanReminder/PlanTodo/PlanAssignment + ICS 双窗，输出
  TodayPlanCardModel（rows 全量/nextText/empty/hiddenCount(shown)）。排序：
  无时间组（全天日程 MIN+1 → 待确认提醒 MIN+2 → 无时刻代办 MIN+3）→ 时刻升序
  （过期项自然置顶）→ 同刻按 type.ordinal。`nextTriggerAt` 扩展五类边界
  （截止/作业 dueAt、提醒 slot、代办 fireAt、ongoing 窗口 endAt）。
- **TodayTimetableWidget.kt 改造（类名/Receiver 名全不动——改了覆盖安装桌面卡会消失）**：
  `TodayTimetableData.load` 补拉 calendarRepository.allEvents/allTasks（内存过滤）、
  reminderRepository.loadAll+loadPendingOccurrences（待确认+今天 nextSlot，
  `ReminderScheduleCalculator.nextSlot(item,now,zone)`）、todoRepository.loadAll
  （TodoPolicy.nextFireAt 算时刻；WINDOW startAt<=now 标 ongoing）、
  assignmentRepository.loadUnfinished。行样式=时间+类型标签（9sp 语义色：
  ICS 蓝/日程绿/截止紫/提醒青/代办橙/作业红，日浅夜深）+标题+副标题（@地点/课程）。
  文案：今日安排/今天没有安排/+N项/下一项。`TimetableCardLogic.kt` 保留
  （formatCountdown 被 TodayPlanCardLogic 复用，旧测试照跑）。
- **AppContainer.registerWidgetRefresh**：Observer 表扩为 10 张
  （+calendar_event/calendar_task/reminder_item/reminder_occurrence/todo/assignment），
  去抖 1.5s updateAll 三卡照旧。
- 版本 2.9.10/code 36；strings.xml widget_timetable_label/description 同步改。
- 单测 `TodayPlanCardLogicTest` 9 例：混排/逾期置顶/无时间组序/ongoing 高亮/
  折叠 hiddenCount/下一项三态/明天提醒剔除/nextTriggerAt 最小值/日期头。
- **装机验收通过（2026-11-19）**，验收中修一处：首版动态行数仍只显示 3 条——
  **ColorOS 启动器不回报组件实际尺寸，Glance `LocalSize` 恒=info XML 最小值
  250x110dp，而 4×2 实际放置=310x146dp**（dumpsys/日志实锤）。用 uiautomator
  实测校准：行高 ~17.5dp、头部+底部预留 ~52dp；公式改 `((H-52)/17.5)
  coerceIn(5,12)`——110dp 兜底 5 行正好铺满当前卡。诊断日志
  `Log.d("WidgetPlan", "LocalSize=... maxRows=...")` 保留。**局限**：卡片拉大
  行数不跟涨（启动器不给尺寸），需要时做「更多行+去底栏」变体。
- **装机验收清单**：①覆盖安装后桌面已放的卡不消失、标题变「今日安排」；
  ②内容与 App 日历页总览口径一致（待确认提醒、过期作业「已过期」置顶）；
  ③记/改任一类事项 ~2s 卡片自动刷新；④卡片拉高显示条数变多（动态行数）；
  ⑤深浅色。装机后重开 MonitorAccessibilityService。
  （①②已过：5 行直显+3 项折叠、底栏正常；③⑤剩日常验证）


## v2.9.9：独立作业模块（2026-11-16，`336c76c`+修复 `ca55b7b`，**装机验收 7.5/8 通过**）

> **需求升级（装机验收中途，用户改设计）**：作业不再寄宿代办，改为**与提醒并列的
> 独立模块**——可手动新建、截止前通知栏**一条汇总常驻**（展开逐行作业名+截止）、
> 截止未完成**撤常驻+弹一次强提醒**、标「已过期」保留可补勾。三轮 grilling 定稿：
> 汇总一条（不每条一挂）、到点撤常驻弹一次、旧 7 条 canvas 代办自动迁移。

> **装机验收（2026-11-16 凌晨，方式 A）**：①迁移 v14→15✅（7 条迁入，残留 0）；
> ②汇总常驻✅（初版行截断+限 5 行，改 BigTextStyle 折行+不设上限+课名缩短
> substringBefore('|')限 16 字）；③7 条截止闹钟✅；④勾选完成→DB+汇总 7→6✅；
> ⑤划掉重发✅；⑥手建到点强提醒 logcat 实锤（id 200108=AUTO_CANCEL，同毫秒汇总
> 刷新）+标已过期+补勾✅；⑦再导入 新增 0·更新 7、完成状态保留✅。
> **剩 1 项：恢复旧备份不崩**——有覆盖当前数据风险，并入下次备份演练
> （代码 null 容忍已实现，与 todo 同模式）。
> **坑**：MIGRATION_14_15 首版多建了实体未声明的 index_assignment_dueAt，
> Room schema 校验失败回滚→启动崩溃；**迁移不得建实体未声明的索引**。

- **DB v14→15**：新表 `assignment(id,title,course,dueAt,completedAt,externalKey,
  createdAt,updatedAt)`；`MIGRATION_14_15` 建表+**把 todo 里 externalKey LIKE
  'canvas:%' 的行 INSERT…SELECT 迁入（完成状态保留）再 DELETE**。
- **新文件 5 个**（`assignment/`）：`data/AssignmentLogic.kt`（纯函数：汇总口径=
  未完成**且未过期**，过期不回常驻防霸屏；明细行上限 5+N；单测 6 例）、
  `data/AssignmentRepository.kt`（save/complete/undoComplete/delete/refreshSummary/
  rescheduleAll；截止闹钟 setExactAndAllowWhileIdle 到 `duePendingIntent`）、
  `notify/AssignmentNotification.kt`（**汇总常驻 id=200_001**，channel
  assignment_persistent IMPORTANCE_LOW，InboxStyle，deleteIntent→StickyRepost
  重发；**截止强提醒 id=200_100+id%49900**，channel assignment_due HIGH，
  登记 isStrongReminderId 进 APP 清理）、`notify/AssignmentReceiver.kt`
  （ACTION_DUE：弹一次+刷新汇总）、`ui/AssignmentEditorDialog.kt`（标题/课程
  选填/截止 DateTimePickerField，新建默认明天 23:59）。
- **段位**：NotificationIds 新 200xxx 段；200_001 **不在** isStrongReminderId
  （进 APP 不撤常驻），200_100+ 在。
- **挂接 6 处**：AppContainer（repository+manager 改注入）、FocusBookApplication
  +StartupReceiver（rescheduleAll 兜底）、StickyRepostReceiver（新 ACTION 分支）、
  BackupRepository 四处（assignments 段，null 容忍旧备份）、设置页 Canvas 卡
  （删强提醒开关，文案改「作业」）、日历页（CalendarViewModel 4 方法+assignments
  Flow；新建菜单第五项；日视图「作业」区块含已完成折叠块；总览卡第五段）。
- Canvas 导入落库目标改 assignmentRepository，对账逻辑照旧（保留完成状态）。
- 版本 2.9.9/code 35。
- **装机验收清单**：①覆盖安装→7 条 canvas 代办迁入作业区块（完成状态保留）、
  代办区消失、user_version=15；②通知栏汇总常驻出现（展开 7 行）；③勾选完成→
  汇总行减少；④划掉汇总→自动重发；⑤手建 2 分钟后截止作业→到点撤常驻+强提醒
  弹横幅+标已过期；⑥补勾完成；⑦再导入→新增 0·更新 7；⑧恢复旧备份不崩。

## v2.9.8：课程作业导入（Canvas API，2026-11-16，`66dc3f3`，**装机验收 4/8 通过后被 v2.9.9 设计取代**）

> 验收已过：装机迁移 v13→14✅、启动不崩✅、错 token 401 提示✅、断网提示✅、
> 真实 token 导入 7 条✅（DB+闹钟实锤）。剩余项（勾选保留/NORMAL 开关/恢复备份）
> 随 v2.9.9 一并验收。调研结论保留：**西湖大学=Canvas LMS（canvas.westlake.edu.cn，
> CAS 登录）**，用户网页端「账户→设置→New Access Token」自生成 Bearer Token；
> App 首次打破完全离线（恢复 INTERNET+OkHttp 4.12.0，仅手动导入联网）。

- 原 v2.9.8 主体（todo/canvas/ 四件套、DB v13→14 externalKey、设置卡）已并入
  v2.9.9 体系；强提醒开关已删，落库目标已改作业表。


## v2.9.8：课程作业导入（Canvas API，2026-11-16，已实现+单测 5 例+构建通过，**未装机验收**）

> **需求定稿（grilling 确认）**：从学校课程平台 API 密钥手动导入作业为**代办**
> （强提醒+勾选完成+截止时间）。调研实锤：西湖大学课程平台 = **Canvas LMS**
> （`canvas.westlake.edu.cn`，CAS 登录），官方 REST API，用户在 Canvas 网页端
> 「账户→设置→New Access Token」自生成 Bearer Token。每次手动点「导入作业」
> 拉**全部未截止已发布**作业；重复导入按作业对账，**保留已勾选完成状态**。

- **重大前提变化**：App 原本**刻意完全离线**（Manifest `tools:node="remove"` 移除
  INTERNET），本版本经用户确认**恢复 INTERNET 权限 + 引入 OkHttp 4.12.0**，但
  仅手动导入时联网，无任何后台自动同步。「隐私与关于」卡文案已同步改写。
- **DB v13→14**：`TodoEntity` 加可空 `externalKey`（`"canvas:<assignment_id>"`），
  `MIGRATION_13_14` 一行 ALTER TABLE；`TodoDao.findByExternalKey` 新查询（实际
  对账用 `loadAll` 内存匹配，此查询备用）。备份自动兼容（Gson 字段缺省 null）。
- **新文件 4 个**（`todo/canvas/`）：
  - `CanvasImportConfig.kt`：prefs `"canvas_import"` + Gson，`Config(baseUrl 默认
    canvas.westlake.edu.cn, token, notifyStrong=true)` + load/save + lastImport 摘要。
  - `CanvasApiClient.kt`：OkHttp。`GET /api/v1/courses?enrollment_state=active` →
    逐课程 `GET /api/v1/courses/:id/assignments`（Link header rel="next" 分页）；
    Bearer 头鉴权；401→「密钥无效」、单课程 403/404 跳过；due_at ISO8601
    （OffsetDateTime）解析。异常 `CanvasApiException(message 可直接展示)`。
  - `CanvasImportLogic.kt`：纯函数可单测。过滤 `published && dueAt>now`；
    按 externalKey 对账：已有→更新 title/notes/startAt/notifyMode（保留
    completedAt/enabled/createdAt/id），没有→新建（TIME_POINT，notes=课程名）。
    单测 `CanvasImportLogicTest` 5 例全过。
  - `CanvasImportManager.kt`：串 Config→Api→Logic→`TodoRepository.save()` 逐条
    落库（save 自带精确闹钟+强提醒常驻通知全套，无需自造通知）。
- **挂接**：`AppContainer.canvasImportManager`、`SettingsViewModel`（canvasState/
  saveCanvasConfig/importCanvasAssignments，Dispatchers.IO）、设置页新卡
  `CanvasImportCard`（地址+密钥密码框+强提醒开关+导入按钮+上次导入摘要），
  插在「记账每日提醒」与「数据与备份」之间。版本 2.9.8/code 34。
- **装机验收清单**：Canvas 网页生成 token→导入→待办出现在日历页带截止时间→
  到期强提醒触发→勾选完成再导入完成状态保留→错 token 提示 401→飞行模式提示
  网络错误→恢复旧备份不崩→强提醒开关切 NORMAL 生效。


## v2.9.7：课表联动专注（2026-11-14，已实现+单测+构建通过，`5402715` tag `v2.9.7-timetable-focus`，code 33 已装机，**真机验收主体通过，剩 2 项**）

> **设计定稿（grilling 三轮用户确认）**：有课**自动开启**专注；**全局上课模式**=
> 从现有预设选 1 个；**强制覆盖**手动会话，下课**切回默认不恢复**；提前量默认
> **5 分钟**（0~10 可调）；课中手开**收编**为上课预设至下课；划掉**与手动一致**
> （弹回族重建）；自动开启发**轻通知**；免打扰互不影响；入口在**专注页**；
> 总开关**默认关**。

- **架构关键**：本 app 专注会话=预设会话（`FocusPresetManager.switchPreset(id,duration)`
  规则快照整体替换写回 `focus_rule` 表 + `activeUntil`；`checkExpiry` 2s 轮询兜底
  切回默认）——接管/收编/划掉一致全部免费，新代码只做「调度+对账+轻通知」。
- **新文件 5 个**（`focus/preset/` 4 + `focus/ui/` 1）：
  - `TimetableFocusLink.kt`：配置（prefs+Gson 照 QuietHours）`Config(enabled=false,
    presetId, leadMinutes=5)`；`markSessionActive/isSessionActive` 区分课表驱动与
    手动会话（下课只回收课表驱动的）。
  - `TimetableFocusLogic.kt`：纯函数。`classWindows(occs, lead)`——busy 口径同 C 卡
    （`!allDay && !transparent`），窗=[startAt-lead, endAt)，下一节开启时刻≤上一节
    下课即合并（连堂连续管控）；`currentWindow`/`nextTriggerAt`（边界+午夜兜底）。
    单测 `TimetableFocusLogicTest` 6 例全过。
  - `TimetableFocusScheduler.kt`：`reconcileAndSchedule` 唯一状态决策入口（幂等）——
    课时窗内 `switchPreset(上课预设, 至窗末)`+标记+轻通知（预设=默认预设时静默）；
    窗外有标记则切回默认；然后排下一条边界闹钟。8 天滚动窗+午夜兜底触发防断链；
    精确闹钟未授权降级 `setAndAllowWhileIdle`。`currentWindow()` 供课中手开查询。
  - `TimetableFocusNotification.kt`：轻通知渠道 `timetable_focus`
    （IMPORTANCE_DEFAULT），id=91_001（NotificationIds 新 91xxx 固定段，不在
    isStrongReminderId 内），setAutoCancel、点击跳 focus 页、不挂
    StickyRepostReceiver。
  - `TimetableFocusLinkCard.kt`：设置卡（开关+选预设 radio 弹窗+提前量±步进），
    插在专注页「当前预设」卡之后，改动即调 `saveTimetableFocusLink` 保存+对账。
- **挂接 4 处**：`FocusBookApplication.onCreate`（appScope 对账+注册 ics 监听）、
  `StartupReceiver`（BOOT/覆盖安装）、`AppContainer.registerTimetableFocusRefresh()`
  （听 `ics_event` 去抖 500ms——重导课表立即生效）、`SettingsViewModel.restoreBackup`
  （容忍课表为空，ICS 不进备份）。`FocusViewModel.switchPreset` 加课中收编。
  Manifest 注册 `TimetableFocusReceiver`（exported=false，仅显式投递）。
- **无 DB 迁移**。**验收清单（装 code 33 后）**：设置卡开关/选预设/提前量、
  课前自动开启+轻通知、强覆盖手动会话、下课切回默认、课中手开被收编、
  重导 .ics 立即生效、开机/杀进程恢复、连堂连续管控、未导入课表时静默。

> **真机验收进度（2026-11-14 晚，OPPO 真机，测试课表+run-as/dumpsys/logcat 验证）**
> ✅ 已过 7 项：①设置卡 UI（开关/选「上课」预设/文案，用户自配）；②导入课表→
> 边界闹钟重排（两次重导均 `origWhen` 精确到 startAt-lead）；③21:00 自动开启+
> 轻通知（id 91001/channel timetable_focus/AUTO_CANCEL，logcat events 实锤）；
> ④强覆盖（手动开的「上课」2h 会话被压到下课时刻）；⑤session_active 标记；
> ⑥进程死亡恢复（覆盖安装杀进程→MY_PACKAGE_REPLACED→状态/闹钟无损重建）；
> ⑦切回默认（重导真实课表触发 reconcile：不在窗→切默认+清标记，与下课触发
> 同路径）。**剩 2 项**：课中手开收编（窗口内切预设应被强制回上课预设+toast）、
> 连堂合并改提前量实测（纯函数层已有单测）。用户要求当晚收摊，测试课表已
> 还原为真实课表（5 事件），accept_test*.ics 已从 Download 删除。
> **注意**：用户真实课表 8 天内无课→联动闹钟只剩午夜链；有真实课时自然生效。


## v2.9.6(D)：桌面小组件·D 今日摘要卡 2×2（2026-11-14，已实现+单测+出包 code 32，**真机验收通过 ✅**）

> **D 卡改版（用户定稿）**：原「专注状态条 4×1」取消，改为 2×2 摘要卡。
> 设计三轮确认：①「使用时间」= 专注时长 + 手机屏幕使用时间**两者都要**；
> ②布局**上下两块**（上=记账摘要、下=时间摘要）；③**分块各自跳**（记账块→
> bookkeeping 页，时间块→stats 页）。布局前提变化：B 2×2+C 4×2+D 2×2=6 行
> （原定 5 行），同页放不下时 D 可放第二屏。

- **新文件**（`widget/` 包 2 个 + 单测 + 资源 2 个）：
  - `SummaryCardLogic.kt`：纯函数层（无 Android 依赖，可单测）。模型
    `SummaryCardModel(expenseText/focusText/screenText)`；`formatMoney`（"%.2f"，
    对齐 BookkeepingViewModel）；`formatDuration` 紧凑档（1小时25分/1小时/25分/0分）；
    `build(expenseCents, expenseCount, focusMillis, focusCount, screenMillis?)`，
    screenMillis=null（未授权/无数据）→「屏幕 --」。单测 `SummaryCardLogicTest`
    4 例（金额/时长分档/常规构建/空态）。
  - `TodaySummaryWidget.kt`：Glance 2×2 卡（`today_summary_widget_info.xml`
    targetCell 2×2，min 125×110dp，updatePeriodMillis 30min 兜底）。布局仿 B 卡：
    居中标题「今日摘要」→ 上块蓝格「今日支出 ¥xx.xx · N笔」→ 下块绿格两行
    「专注 X · N次」「屏幕 X」（配色 ExpenseBg/TimeBg/OnBlockColor，日浅夜深）。
    分块 `clickable(actionStartActivity + open_route)`，根 Column 无 clickable。
    `TodaySummaryData.load`：支出=`bookkeepingRepository.loadTransactions(今日)`
    filter EXPENSE（口径同 DailySummaryWorker）；专注=`focusStatsRepository.loadStats
    (today, today, emptyList())`（rules 只影响 appTotals 标签，传空即可）取
    dailyTotals 今日 millis + sessionCount；屏幕=`queryTodayScreenTime`——
    `UsageStatsManager.queryUsageStats(INTERVAL_DAILY, 0点, now)`，同包多 bucket
    **取 max**（口径同 backfillRecent）再跨包求和，无 PACKAGE_USAGE_STATS 权限
    返回 null。provideGlance 全程持本卡独立 `renderMutex`。**无自建 Scheduler**。
  - Manifest：`TodaySummaryReceiver`（APPWIDGET_UPDATE + meta-data，exported=true，
    仿 B 卡声明）。
- **改动 2 处小改**：
  - `AppContainer.registerWidgetRefresh`：Observer 表扩为 `("book_category",
    "ics_event", "book_transaction", "focus_segment")`，去抖 1.5s 后 updateAll
    **三张卡**（记账写入/专注段落落库即时刷 D 卡）。
  - `WidgetTimetableRefreshReceiver`（TodayTimetableWidget.kt 内）：闹钟触发时
    顺带 `TodaySummaryWidget().updateAll`——**D 卡跨天清零搭 C 卡 0 点闹钟链**。
  - 启动钩子不动（D 卡与 B 卡同策略：30min 周期 + DB 监听 + 闹钟搭车）。
  - 版本 2.9.6(D)/code 32（versionName 字面量 "2.9.6(D)"）。
- **坑**：`androidx.glance.color.ColorProvider` 是**工厂函数**不是类型，别名只能
  当构造器用；函数参数类型要写 `androidx.glance.unit.ColorProvider`。
- **装机验收清单**（OPPO 3B163300JX500000）：添加 D 卡→数值与 App 内一致；
  点上块进记账页/点下块进统计页；记一笔后 1.5s 去抖自动变；跨 0 点清零；
  深浅色；未授权使用情况访问时「屏幕 --」不崩。
- 提交 `67bb1cd`。

## v2.9.6(C)：桌面小组件·C 今日课表卡（2026-11-14，已实现+单测+出包 code 31，**待装机验收**）

> 设计定稿（本轮用户确认）：**C=4×2**（前提 B 2×2 + C 4×2 + D 4×1 共 5 行，B/C/D
> 同页放下）；课表直显 3 节超出折叠「+N节」；空态/课后底部补「明天 第一节」。
> 布局形式用户未逐字确认，按竖排列表实现（时间+课名+地点一行一节）。
>
> ~~下一步 = D 专注状态条 4×1~~ → **已改为 D 今日摘要卡 2×2，见上节**。B 卡实现细节仍见下节。

- **新文件**（`widget/` 包 2 个 + 日历导航 1 个）：
  - `TimetableCardLogic.kt`：**纯函数层（无 Android 依赖，可单测）**。输入今天+明天
    两窗 `IcsOccurrence`，输出 `TimetableCardModel`（dateText/rows≤3/hiddenCount/
    nextText/empty）。口径：只取**有时间的忙事件**（非 allDay、非 transparent），
    排序按 startAt；进行中=`startAt<=now<endAt`；下一节=今天第一节未开始的，
    没有则「明天 课名 · HH:mm」；`formatCountdown`（40分钟后/1小时5分后/马上开始）；
    `nextTriggerAt`（0点+每节上/下课边界+明天第一节的最早值）。
    单测 `TimetableCardLogicTest` 6 例（排序/高亮/折叠/空态/倒计时分档/触发点）。
  - `TodayTimetableWidget.kt`：Glance 4×2 卡（`today_timetable_widget_info.xml`
    targetCell 4×2，min 250×110dp，updatePeriodMillis 30min 兜底）。布局：居中
    日期头（11月14日 · 周六）→ 最多 3 行课程（时间+课名+@地点一行一节，进行中
    整行蓝底高亮+加粗，配色 OngoingBg/AccentColor/SecondaryText 日浅夜深）→
    底部「下一节 …」强调行 +「+N节」。**整卡点击**跳 APP 课表页（open_route=
    "calendar" + calendar_page="1"，无点击后画面变化的交互）。provideGlance
    全程持本卡独立 `renderMutex`；渲染数据里带 `triggerAtMillis`，渲染时顺手
    `WidgetTimetableScheduler.scheduleNext`——**闹钟链随渲染自续**。
  - `WidgetTimetableScheduler`（同文件）：setExactAndAllowWhileIdle + 显式
    component（复用 WidgetMidnightRefresher 模式，REQUEST_CODE 42001）；
    `canScheduleExactAlarms()` 为 false 时跳过（30min 周期兜底）；
    `scheduleFromData(context)` 只排闹钟不渲染（Application/BOOT/覆盖安装调用）。
    `WidgetTimetableRefreshReceiver`（Manifest exported=false）：原生 goAsync +
    自管协程 updateAll（Glance 的 goAsync 扩展是 internal，别用）。
  - `calendar/ui/CalendarPageNavigation.kt`：单例 StateFlow 请求页码（仿
    CalendarNavigation）。链路：widget 点击 → `ComposeShellActivity.handleIntent`
    解析 `EXTRA_CALENDAR_PAGE`（"calendar_page"）→ CalendarScreen 在 pagerState
    声明后新加 LaunchedEffect collect → `animateScrollToPage(page)` → consume。
- **改动**：`AppContainer.registerWidgetRefresh` Observer 表扩为
  `("book_category", "ics_event")`，去抖 1.5s 后 updateAll 两张卡；
  `FocusBookApplication.onCreate` 与 `StartupReceiver`（BOOT/MY_PACKAGE_REPLACED）
  各加 `WidgetTimetableScheduler.scheduleFromData`；版本 2.9.6(C)/code 31。
- **刷新机制三层**：精确闹钟（0点跨天+课程边界，倒计时/高亮准点）→ ics_event
  表监听（重导课表/清空后 ~2s 刷新）→ 30min updatePeriodMillis 最终兜底。
- **编译+6 单测全过，assembleDebug 出包成功（2026-11-14），已装真机（2.9.6(C)/code 31）**。
  **验收计划（用户确认方案 A）**：2026-11-14 为周六无课，今天只验 ① 空态
  「今天没有课」、⑤ 整卡点击直达课表页（冷/热进程）、⑦ 深浅色；
  **课表内容/进行中高亮/下一节倒计时/上下课边界翻新/折叠（②③④⑥）延至
  周一（2026-11-16）自然验收**；⑥ 重导 .ics 刷新随时可验。
  装机后记得重开 MonitorAccessibilityService（覆盖安装会停）。

## v2.9.6(B)：桌面小组件·B 快捷打卡卡（2026-11-14，已实现并装机 code 30，排版/配色已验收）

> 设计定稿（用户确认，**后改为仅快捷记账**）：分类按钮=**跳转 APP 预填**（非一键入账）、
> 按钮=**APP 内自选配置**；初版的「开始专注」按钮及预设配置已按用户要求整体移除
> （WidgetFocusReceiver/通知 id/预设监听均已删）。全程遵守 v2.9.6 系列 B/C/D 强制约束
> （见下「总览卡项目收尾」节）：无「点击后卡片画面要变」的交互；
> Trampoline/快照/0 点闹钟整套弃用（B 卡无日期内容、无模式切换，均不需要）。
>
> **下一步 = C 今日课表卡 4×3**（见下 Backlog 节；复用 v2.9.4 课表数据，进行中高亮+
> 下一节倒计时）。实现直接参照本节 B 卡：QuickCheckInWidget 骨架、renderMutex、
> 四个 Glance 布局坑（含零基准等分）、quick_check_in_widget_info.xml、
> Manifest receiver 写法。D 专注状态条 4×1 在 C 之后。

- **新文件**（`widget/` 包，2 个）：
  - `QuickCheckInWidget.kt`：Glance 卡（2×2，`targetCellWidth/Height=2`，min 125×110dp）。
    布局：标题「快捷记账」→ 2×2 分类格（`actionStartActivity` 直达记账页预填；
    空槽「去设置添加」跳设置页），分类格占满余下高度。provideGlance 全程持
    `renderMutex`（companion 单例）。数据类 `QuickCheckInData.load`：读配置+分类名。
    `QuickCheckInReceiver : GlanceAppWidgetReceiver`。
  - `QuickCheckInConfig.kt`：SharedPreferences `widget_quick_check_in`
    （`category_ids` 逗号串，最多 4 个）。
- **跳转预填链路**（仿 calendar_date 先例）：
  - `ComposeShellActivity.handleIntent` 新增解析 `prefill_category_id` extra →
    新单例 `bookkeeping/ui/BookkeepingNavigation.kt`（仿 CalendarNavigation）requestPrefill。
  - `BookkeepingScreen`：collect 该 flow → LaunchedEffect 置本地 `prefillCategoryId` +
    打开弹窗 + consume；FAB 正常记账会清空预填。
  - `TransactionEditorDialog` 新参 `prefillCategoryId`，categoryId 的 remember key
    加入该值（init 优先级：transaction > prefill > 该类型第一个分类）。
- **设置页配置卡**：`SettingsScreen` 新增 `WidgetQuickCard`（数据与备份与诊断之间）：
  分类多选 FilterChip（仅支出一级未归档分类，≤4，超选忽略）。改动即存即 `updateAll` 刷卡。
- **自动刷新**：`AppContainer.registerWidgetRefresh()`（Application onCreate 调用）：
  Room invalidationTracker 监听 `book_category` → SharedFlow 去抖 1.5s → updateAll。
  注意 Glance 1.2 三个坑又踩了一遍：`updateAll` 顶层扩展必须 import；`defaultWeight`
  只能 Row/Column 作用域内取值，CategoryGrid 改为调用处传 modifier；**Row 里放
  weighted 子元素时 Row 自身必须显式 `fillMaxWidth()`**——Glance 底层 FlexboxLayout
  行宽默认收缩成内容宽（Compose UI 会自动撑满，Glance 不会），漏掉会把按钮压成
  左侧细长条（be2e3bf 真机实测修复，C/D 卡同此约束）。
  **等分网格第四坑（7ed3137）**：`defaultWeight` 按「内容基准+剩余均分」分配，
  文字长短不一格子就不等大；`fillMaxWidth()`（match_parent）在 Flexbox 不收缩，
  会把后面的格子挤出屏幕；`fillMaxWidth(fraction)` Glance 不支持。唯一严格等分
  方案 = **格子 `width(0.dp)` + `defaultWeight()`（零基准 flexGrow 均分）**。
  四格按位置配色（蓝绿橙紫，`SlotColors` 日浅/夜深自适应，空槽同色）。
- **排版压缩修复（`be2e3bf`，2026-11-14）**：真机截图确认按钮挤压后补 fillMaxWidth，
  重新装机 adb 截图复核 2×2 铺满整卡、无截断。
- **对称化+四色（`7ed3137`，2026-11-14，用户验收通过）**：标题居中、四格位置配色、
  零基准等分网格。
- **编译+单测通过，已覆盖安装真机（2026-11-14）**。**待用户验收**：
  ① 设置页「桌面小组件」卡选 2-4 个分类；② 长按桌面添加「快捷打卡」卡；
  ③ 点分类按钮→记账页弹窗预填分类（冷/热进程都试）；④ 空槽「去设置添加」跳设置页；
  ⑤ 深浅色观感。

## v2.9.6(A)：桌面小组件·今日总览卡（2026-11-14，已装机 `b8915cd`+`a862459`，验收主体通过）

> 真机 OPPO 实测：卡片渲染/本月收支/胶囊切换/待办进度全过（我 adb 实测），
> 「整卡点击进总览页」用户自己还没点过，其余剩日常验证。

- **首版验收中发现的口径问题**：上半区首版按「今日」算收支，今天没记账就显示
  ¥0.00，用户以为坏了——APP 记账页头部是「本月」口径。**已改为本月**
  （支出/收入/结余，标签与记账页完全一致），真机确认与 APP 数字对上
  （¥1513/¥2500/¥987.21，千元以上金额取整显示，万元 x.x万）。
- **误报澄清**：「今天没有日程」是对的——日历历史记录弹窗列的是**整月**日程，
  当天没有就是空态。加了一行 `Log.d("WidgetOverview")` 诊断（tx/selfEvents/
  ics/todos 数量+当日窗口），排查用，保留。
- **「待办切不过去」根因链已查明并修复（`dbe0857`+`f347bbc`）**：两层问题。
  ①热区过小（11sp+3dp 内边距 ≈4mm 高），点偏落到整卡点击打开 APP——已恢复
  紧凑尺寸（12dp/4dp），命中问题不再依赖热区。②**主因：ColorOS 丢弃发往
  已停止/冻结进程的 glance-action 广播**（force-stop、am kill 后实测 0 投递
  日志），暖进程一直正常所以 adb 测试复现不了。修复：胶囊改
  `actionStartActivity<WidgetModeTrampolineActivity>`（透明中转页，
  widget PendingIntent 拉起 Activity 不受限制）。中转页三坑（都实测过）：
  - finish 后进程被秒回收 → 后台协程随机被掐，写模式必须等渲染完一起完成；
  - 主线程 runBlocking 阻塞 looper → Glance 的 Compose 渲染依赖主线程
    消息队列，随机死锁（load 跑了但画面不刷新）；
  - 冷启动渲染尾部（Room+组合+binder 推送）可超 12s，超时窗口 20s。
  最终：透明页保持前台保活进程，Dispatchers.Default 写模式+updateAll，
  完成（或 20s 超时兜底）后 finish；Log.d("WidgetOverview","trampoline
  finished=...") 可观测；WorkManager 兜底 worker 仅作保险（force-stop 后
  不调度，别依赖它）。冷进程双向切换实测通过（~2s 完成）。
- **调试经验**：widget 元素坐标用 `uiautomator dump` 拿 `glance_view_id_*`
  bounds（截图目测有 ~19% 缩放误差）；`adb shell screenrecord` 录屏可回放
  点击时序（本模型读不了视频，用截图+日志替代）。
- **DataStore 持久化已验证**：覆盖安装后模式保留。
- **装机副作用（重要）**：每次 `adb install -r` 都会停掉 MonitorAccessibilityService
  并弹风险确认弹窗（需手动重开）；调试用 `am force-stop` 也会停服务。
  今天调试共触发多次，用户问过原因——日常使用不会发生。
- **无障碍服务**：覆盖安装会停掉 MonitorAccessibilityService，需手动重开
  （系统弹「时账检测已停止」通知）。装机后常规动作，与 widget 无关。

## v2.9.6(A) 后续：widget 体验修复（2026-11-14 已实现并装机，真机实测通过）

用户真机验收结论与决策（已确认，不要再问）：
1. ~~点胶囊整卡变形~~ **已修**：胶囊改自定义广播（无 Activity = 无转场）。
2. 整卡点击落点：用户说没影响，**不需要改**。
3. extras 编组已被用户实测证明正常（现改用 action 区分模式，extra 仅兜底）。
4. ~~切换延迟 2-3s~~ **已修**：快照缓存跳过 Room，实测热态 7-53ms、
   冷态 10-20ms（receiver done 日志），无变形。
5. ~~跨天不主动刷新~~ **已修**：0 点精确闹钟（见下）。
6. 深色模式观感未测——**下次会话要主动提醒用户测试深色模式**。
7. 单设备 OPPO 适配未知：暂无影响。8. 无障碍副作用：用户接受。

**最终实现（`广播+快照缓存+渲染互斥锁`，2026-11-14 装机验证）**：
- `WidgetModeReceiver`：自定义广播 receiver，intent 显式
  `FLAG_INCLUDE_STOPPED_PACKAGES` + component 显式。Glance 1.2.0 的
  `actionSendBroadcast(Intent)`（androidx.glance.appwidget.action 包）会
  **原样透传我们传入的 Intent** 构建 PendingIntent（只补 FLAG_IMMUTABLE），
  自定义 flags 可用——已反编译 SendBroadcastActionKt/ApplyActionApi31Impl 确认。
  注意 Glance 的 `goAsync()` 扩展是 internal，用 Android 原生 goAsync() + 自管协程。
- `WidgetSnapshotCache`：`TodayOverviewData`（已 implements Serializable）+
  当日 epochDay 写 cacheDir（原子 rename）；跨天/损坏返回 null 走全量加载。
- **并发渲染竞态（真机复现过）**：进程重启后系统触发的慢速全量渲染与快速
  切换渲染并发，慢渲染后推完会把切换结果顶回旧模式。修复：provideGlance
  全程持 `TodayOverviewWidget.renderMutex`（Mutex 公平队列，最后推送=最新
  请求）+ 渲染前以 DataStore 当前模式为准兜底。
- fallback 链：快照缺失/8s 超时/渲染异常 → 拉起原透明中转 Activity。
- **0 点自动刷新**：`WidgetMidnightRefresher`（setExactAndAllowWhileIdle，
  复用日历提醒模式）→ `WidgetMidnightReceiver`（先排下一天再全量刷新+重建
  快照）；APP 启动（FocusBookApplication）、BOOT、MY_PACKAGE_REPLACED
  （StartupReceiver）三处重排；dumpsys alarm 实测注册成功。30min
  updatePeriodMillis 仍是最终兜底。
- **实测发现（重要，别误判成 bug）**：
  - NotificationListenerService 被系统重绑会让进程在 force-stop 后 ~0.2-1s
    内拉活、stopped 标志秒清——这台机器上「真 stopped」窗口极窄；
  - force-stop 后 OPPO 桌面会**延迟应用** widget 更新（系统侧 dumpsys
    appwidget 的 views 已是最新，launcher 不重绘，直到下次触摸交互）——
    纯 adb 调试场景，用户日常不 force-stop，不会遇到；
  - launcher 重装/更新后可能跳回第一屏，且 force-stop 后立刻点胶囊会撞上
    重渲染换 RemoteViews 导致点到整卡——冷态测试要等 ~5s 再点。

**剩余验证（用户日常使用）**：深色模式观感（下次主动提醒）；整卡点击进
总览页（16:28 实测已通：整卡点击正确打开日历页，open_route 编组无恙）；
0 点自动刷新实际跨天效果（改系统时间或等次日）。装机后记得重开
MonitorAccessibilityService。

### 总览卡项目收尾（2026-11-14 用户决定：放弃继续优化，保留现状，后续做 B/C/D）

> **2026-11-14 更新：今日总览卡已整体删除**（用户决定不要这张卡）。
> 已删：`widget/` 全部源码（TodayOverviewWidget/Data、WidgetModeReceiver、
> WidgetModeTrampolineActivity、WidgetSnapshotCache、WidgetMidnightRefresher、
> WidgetModePrefs）、provider XML、Manifest 四个组件声明、Trampoline 主题、
> strings 两条、AppContainer.registerWidgetRefresh、Application/StartupReceiver
> 的 0 点闹钟排程。Glance 依赖仍在 build.gradle.kts（无害）。Git 历史可随时找回。
> **删卡后的经验与 B/C/D 设计约束仍然有效**，见下。

**ColorOS 桌面懒应用（本项目最终 boss，APP 端无解，已实锤）**：桌面把
widget 画进快照纹理，RemoteViews 更新只落到离屏视图（`AppWidgetHostView
inflateAsync` 都执行），可见画面要等**下一次 widget 触摸**才用「上一次」
的内容重截——「慢一拍」。数据链路（广播→写模式→快照渲染→推送→系统接收）
100% 可靠（5-30ms），仅可见纹理滞后。已试无效的手段（别再试）：
原样 options 回发、MIN_WIDTH ±1 抖动、updateAppWidget(id,null)（ROM NPE：
RemoteViews.setOriginalDensity null）、加载布局硬复位（更糟：桌面把加载圈
画上去）、1.5s 延迟补推（还会被 inflateAsync 的 CancellationSignal 掐掉，
AOSP 异步应用每次新推送会 cancel 上一次）、重加 widget、移到第一屏、
重启手机、翻页可见性。框架机制见 /tmp/fw_dis.txt（framework.jar 反汇编，
AppWidgetHostView.inflateAsync/ViewApplyListener）。

**对 B/C/D 卡的强制设计约束（血泪教训）**：
1. 任何「点击后卡片画面要变」的交互（如 B 卡的打卡按钮变✓）都会慢一拍，
   且再点一下才显示——交互反馈不能依赖 RemoteViews 重绘，**点击后的反馈
   应走通知/APP 内**，卡片只做「状态展示 + 跳转入口」；
2. 胶囊/按钮命中区 ≥48×28dp（Material 最小触控），小热区脱靶会误触整卡
   点击（真机实锤脱靶打开 APP 被当成「没反应」）；
3. 自定义广播 receiver + FLAG_INCLUDE_STOPPED_PACKAGES 是可靠的冷进程
   触达方式（actionRunCallback 会丢）；别用 Glance 的 goAsync 扩展
   （internal），用原生 goAsync()+自管协程；
4. 渲染必须持进程内 Mutex（provideGlance 全程），否则系统慢渲染与快速
   切换并发会顶回旧内容；
5. 0 点/状态类刷新用精确闹钟（WidgetMidnightRefresher 模式可复用）。


## v2.9.6 准备：桌面小组件（2026-11-14，设计已定稿，待实现）

- **实现**（新包 `widget/`，3 文件 + xml + manifest + AppContainer 挂钩）：
  - `TodayOverviewWidget.kt`：Glance 卡片（provideGlance 一次性读 Room 快照渲染）
    + `TodayOverviewReceiver` + `SwitchModeAction`（胶囊钮切换，DataStore
    `widget_overview` 持久化）+ 整卡 `actionStartActivity` 带
    `open_route="calendar"` extra（**extra 传递是否生效待真机确认**，不生效会落到
    默认 focus 页；`ComposeShellActivity` 已加 `singleTask` 走 onNewIntent 路由）。
  - `TodayOverviewData.kt`：快照加载（收支三列 / 日程=自建非全天+ICS 忙事件合并
    排序，进行中高亮+剩余数；待办=今日完成/（完成+未完成）进度+前两条）+
    `WidgetModePrefs` + `widgetMoney()` 紧凑金额（千元取整、万元 x.x万）。
  - **刷新机制**：`AppContainer.registerWidgetRefresh()` 用 Room
    invalidationTracker 监听 5 张表（book_transaction/todo/calendar_event/
    calendar_task/ics_event），去抖 1.5s 后 `updateAll`；日期翻页/进行中状态由
    provider info `updatePeriodMillis=30min` 兜底。未做 ViewModel 埋点。
  - provider info：targetCell 4×2、initialLayout 用 `glance_default_loading_layout`。
- **Glance 1.2 API 坑**（与 1.1 教程差异大，改了多轮）：① `ColorProvider(day,night)`
  工厂在 `androidx.glance.color`，类型仍是 `unit.ColorProvider`（同名需 alias
  import）；② GlanceTheme 色名改 Material3 对齐——`onWidgetBackground/primarySurface/
  secondarySurface` 全没了，用 `onBackground/primary/secondary`；③
  `defaultWeight` 变成 Row/Column **scope 成员扩展**，不能在 Row 外当参数传
  （StatsRow 因此重构为 Row 内直接 Column）；④ Box/Row/Column 的 `content`
  参数必填（空 Box 要 `{}`）；⑤ reified `actionStartActivity<T>()` 在
  `androidx.glance.action`（core），appwidget 包只剩 Intent 重载；⑥
  `GlanceAppWidget.updateAll` 是顶层扩展函数要 import；⑦ Room
  invalidationTracker 的 lambda 版 `addObserver(tables){}` 不存在，用经典
  `Observer` 子类，`onInvalidated` 签名是 `Set<String>`。
- **验收清单**：① 长按桌面添加「时账」今日总览卡，深浅色跟随；② 收支三列与
  APP 当日一致、记一笔后 ~2s 卡片自动刷新；③ 胶囊钮 日程⇄待办 即时切换且
  重进后记住；④ 日程模式进行中高亮+剩余数、待办模式进度条+前两条；⑤ 整卡
  点击进 APP 总览（日历）页——**重点验证**；⑥ 覆盖安装后记账数据完好。

## v2.9.6 准备：桌面小组件（2026-11-14，设计已定稿，待实现）

> 本会话只做了设计，未写实现代码。`build.gradle.kts` 已把版本号预留为
> **2.9.6(A) / versionCode 29**（改动在工作区未提交，随 widget 功能一起提交）。
> v2.9.5（code 28，心跳内存缓存修复）已提交 `92a3245` 并装机。

- **技术路线**：Glance（androidx.glance，Compose 风格编译成 RemoteViews）；项目目前无任何 AppWidget。小组件与应用同进程，数据直接读 Room。
- **卡片 A「今日总览卡」4×2（首张，设计定稿）**：
  - 上半区固定：日期头（「11月14日 周六」+ 时账 icon 文字）+「总支出/总收入/余额」三列（支出红/收入绿/余额中性加粗，tabular-nums）。
  - 下半区可切换：卡片右上角「日程 | 待办」胶囊钮 → 点击发广播重绘、选择持久化。日程模式=两条日程（进行中高亮标记+底部剩余节数）；待办模式=进度条+前两条待办。
  - 主题跟随系统深浅色；整卡点击进总览页；效果图见会话可视化目录 `widget-overview-card-mockups.html`（HTML 结构可直接对照 Glance 布局）。
- **Backlog（后续批次）**：B 快捷打卡卡 2×2（常用类别快捷入账+开始专注）；C 今日课表卡 4×3（复用 v2.9.4 课表数据，进行中高亮+下一节倒计时）；D 专注状态条 4×1（剩余分钟局部更新）。
- **交互共识**：卡片只做点击（PendingIntent 广播/跳转），滑动/缩放/长按不做，复杂操作进 App。

## v2.9.4 补丁 3：周课表 UI 四连改（2026-11-14，已装机，用户验收通过 → 已收尾）

> 用户给了一张课程表类 App 截图要求借鉴排版（原版太拥挤），随后追加
> 「仅重叠处并列」与「点击弹详情」两项。4 个提交，均覆盖安装 code 27 真机。

- **`ff613cb` 文字竖排**：块标题去掉 maxLines=3 省略号，不限行数+Clip——窄格
  自动逐字竖排，捏合放大后可读全名；**字号固定 9sp 不随缩放**（用户明确要求
  字号不随捏合变化）。水平 padding 3→2dp。
- **`9f6066b` 疏朗排版**（借鉴参考截图）：新增 `BLOCK_GAP=2dp` 色块四周留缝
  （此前几乎贴满格子，是拥挤感主因）；圆角 4→6dp；**两段式文字**：标题在上、
  地点「@…」在下（8sp、75% 白、maxLines=3）——`IcsEventEntity.location` 本来
  就入库但一直没显示；网格线 #E0E0E0→#EAEAEA。色板未动（语义色+冲突红）。
  TimetableBlock 新增 `location` 字段，buildIcsBlocks 从 `IcsOccurrence.location`
  传入（该字段 IcsEngine 一直有，无需改引擎）。
- **`d7d0887` 分簇分道修复**：原 `withLanes` 把当天**全部用过道数**给每个块的
  `lanes`——当天任意两块有重叠，所有块（含互不重叠的）都被压半宽。改为先按
  传递重叠分簇（新块起点 ≥ 当前簇最晚终点 → 另起一簇），只在簇内分道；
  互不重叠的块保持全宽（用户要求「仅在日程重叠处并列」）。
- **`ad70317` 点击详情弹窗**：色块加 clickable，弹出 `BlockDetailPopup`
  （Compose `Popup` 独立窗口层、居中、fillMaxWidth(0.82f)）：● 色点+typeLabel
  （日程/截止/代办/提醒/Outlook，TRANSPARENT 带「· 闲」）+ 标题 +「M/d 周X
  HH:mm–HH:mm」+ 地点 + 冲突红字警示。`focusable=true + dismissOnClickOutside`
  ——点窗口外任意位置或返回键关闭。TimetableBlock 新增 `typeLabel`
  （默认「事项」，addSpan 加参传入）。
- 验收：用户逐项过（排版借鉴/并列修复/弹窗）后说「收尾」。捏合缩放手感自测
  未报问题，视为接受。

## v2.9.4 补丁 2：课程表双指缩放（2026-11-14，待用户真机试捏合）

- `IcsCalendarPage.WeekTimetable`：行高可双指捏合缩放（rowScale 0.5×–2.5×，
  rememberSaveable），**双击恢复默认** 1×。手势：`awaitEachGesture` 只在
  双指时消费事件（避免与 verticalScroll 拉扯），单指滚动不受影响
  （真机复验滚动正常）。adb 无法模拟多点触控，捏合手感待用户自测。
- **缩放以双指中心为焦点**（用户要求）：每帧按 `新 scroll = (旧 scroll+焦点y)
  × actualZoom − 焦点y` 调 scroll（dispatchRawDelta，非 suspend，可在
  awaitPointerEventScope 内调）。注意本 Compose 版本无 `calculateCentroid`
  扩展，焦点 y 手算 changes.position 均值；`scrollTo` 是 suspend 不能在
  pointer event scope 里调。
- 顺带确认：真实课表上冲突标红已生效（用户自建「微积/线性」事项与课表
  重叠 → 红块）。

## v2.9.4 补丁：真实课表导入失败两修复（2026-11-14，真机验证 ✅）

> 用户反馈 Download/QQ/26Fall课表 (1).ics 无法导入，两个根因均已修：
> 1. **MIME 过滤**：OpenDocument 限 `text/calendar` 等类型，QQ 下载的 .ics
>    无标准类型被过滤不可选 → 改 `arrayOf("*/*")`（解析失败有错误提示兜底）。
> 2. **UTF-8 BOM**：KejianToIcs 导出的 ics 带 BOM，biweekly 把
>    `\uFEFFBEGIN:VCALENDAR` 当非法标记 → 「导入成功：0 个事件」。
>    `IcsEngine.parse` 改读全文 `trimStart('\uFEFF')` 再解析（ics 均为 KB 级）。
>    单测新增 BOM 回归用例。
> 真机复验：26Fall 课表 17 门课（WEEKLY COUNT=17）全进，月网格 9–12 月蓝点
> 密布、周课表 生物/化学 块位置正确。注意该文件 02:40 首次导入时其实成功过
> （当时可能经不同路径），被验收测试数据覆盖后重导才暴露问题。

## v2.9.4：Outlook .ics 日历接入（2026-11-14，`c809d81`，**待真机验收**）

> 设计经三轮问答定稿（见记忆 ics-calendar-v2-9-4-design）：手动导入 .ics +
> 按 UID 幂等合并 + 第二页课程表 + 冲突提示不阻止。本会话实现完成，
> 编译 + 49 个单测全过，APK 已出（code 27），**未装真机**。

- **依赖**：`net.sf.biweekly:biweekly:0.6.8`（.ics 解析，纯 Java 库，minSdk 24 兼容）。
- **DB v13**：新表 `ics_event`（IcsEventEntity/IcsEventDao/MIGRATION_12_13）。
  同一 UID 可多行（RECURRENCE-ID 修改实例），uid 非唯一索引。
  重复事件存原始 RRULE 字符串 + EXDATE millis 列表，查询时实时展开。
- **IcsEngine**（纯函数层，可单测）：parse（VEvent→Entity）；expand（窗口内展开
  实例，剔 EXDATE 与 RECURRENCE-ID 被替换实例，单事件上限 2000 次）；
  findConflicts（区间重叠、忽略 TRANSPARENT「闲」）；findConflictsForInstants
  （时间点落事件内才算——用户选的严格口径）。
  **坑**：biweekly 的 `Recurrence.toString()` 返回 `类名@hash` 不是 RRULE 文本，
  必须用自写 `rruleToString()`（FREQ/UNTIL/COUNT/INTERVAL/BYDAY/BYMONTHDAY/
  BYMONTH/BYSETPOS/BYHOUR/MIN/SECOND/WKST）；反向也没有 `Recurrence.parse`，
  用最小 ICS 文本（`parseRule`）借库自己的 scribe 解析。属性值多用 String
  （EnumProperty extends TextProperty），CANCELLED/TRANSP 用字符串比较；
  Duration 各字段是可空 Integer。
- **IcsRepository**：importFromUri（SAF stream→解析→事务内 deleteAll+insertAll
  ＝按 UID 幂等整体替换）、occurrencesBetween/findConflicts、lastImportLabel
  存 prefs（`ics_calendar`）。**ics_event 不进备份 ZIP**（BackupRepository 未纳入）。
- **CalendarViewModel**：icsEvents/icsImporting/icsMessage 流 + importIcs/clearIcs
  + icsConflictsForRange/ForInstants/ForTodo（窗口代办按区间、点/间隔按 startAt 落点）。
- **冲突提示**（不阻止）：四个编辑器保存按钮先查冲突（检查中…），
  命中弹 `IcsConflictConfirmDialog`（列出冲突事件，仍要保存/返回修改）。
  提醒按未来 14 天触发时刻判定（`CalendarScreen.reminderConflictInstants`，
  仅显示型跳过）。
- **第二页 UI**（IcsCalendarPage.kt）：CalendarScreen 套 HorizontalPager 双页
  （第一页主体抽成私有 CalendarMainPage，FAB 只在页 0，底部页面指示点）；
  页 2 = 导入卡（导入/清空/上次导入时间/空态引导）+ MonthHeader/WeekdayHeader/
  MonthGrid（MonthHeader/WeekdayHeader/MonthGrid 改 internal，DayCell 加蓝色
  ICS 圆点）+ WakeUp 风格周课程表（7 列×30 分钟行，默认滚到 7:00，Canvas 网格）。
  叠加：ICS 蓝块（TRANSPARENT 淡化）、日程绿/代办橙/截止紫/提醒青细条，
  全天事件顶部单独条；与忙块重叠 = 红底红边（冲突可视化）。同日重叠块并排分道。
- **单测**：IcsEngineTest 3 例（解析/展开/冲突口径）。
- **真机验收（2026-11-14 凌晨，OPPO，全过 ✅）**：覆盖安装 code 27 迁移 v13
  数据完整；双页左右滑+页面指示点；页 2 空态引导；SAF 导入（4→5 个事件，
  UID 幂等替换 ✅）；月网格 ICS 蓝点；周课程表组会/晚课位置正确、自建提醒/
  日程叠加、同日重叠分道、全天条；保存冲突提示精确列出「凌晨测试
  （11/14 03:00–04:00）」并可仍要保存；第二页冲突双块红底红边 ✅。
  **验收中修 1 bug**：全天块混入时间网格（全列浅蓝带）→ 只留顶部条，
  `IcsCalendarPage.WeekTimetable` 过滤 startMinute==0&&endMinute>=1440。
- **坑**：① biweekly `Recurrence.toString()` 返回类名@hash 非 RFC 文本，
  自写 rruleToString 序列化、用最小 ICS 文本 parseRule 反解；② OPPO SAF
  「最近」不索引 adb 新推文件，须 浏览→全部文件→Download 手动进；返回键
  会关整个选择器；③ OPPO SAF DISPLAY_NAME 曾返回错误文件名（26Fall课表
  (1).ics），数据本身正确，疑似系统 quirk；④ 用户 02:40 自己导过一次
  26Fall课表 (1).ics，被验收测试导入覆盖——需重新导入真实课表。
- 测试数据处置：ConflictTest 日程已删；Outlook 页现有 5 个测试事件
  （组会/验收讲座/验收全天/凌晨测试/晚课），**用户应重导真实 .ics 覆盖
  或点「清空」**；手机 Download/test-calendar.ics 可删。
- 遗留说明：v2.9.2 剩余 3 项日常验证照旧；生活费测试值 ¥2500 待改。

## v2.9.4 收尾

- **tag `v2.9.4-ics-calendar`**（ad70317，code 27，含补丁 1/2/3），2026-11-14 收尾，
  真机验收通过。v2.9.4 全部工作闭环：ICS 接入 → 真实课表导入修复 → 捏合缩放 →
  课表 UI 四连改。后续改动新开会话，先读本 HANDOFF 顶部小节。

## v2.9.3：备份演练遗留两发现修复（2026-11-14，待真机复验）

> 备份真机演练（2026-11-13 全过）留下的两个发现，均已修：
> 1. **ZIP 内 CSV 条目名乱码**：`BackupRepository.writeBackupZip` 条目名
>    `账单流水.csv`（部分解压工具按本地码表 GBK 读会乱码，内容本身正常）。
>    改为 ASCII 条目名 `transactions.csv`，一劳永逸；SAF 导出的文件名不受影响。
> 2. **恢复后僵尸代办闹钟**：restore 直写表绕过 delete 的 cancelRuntime，
>    被覆盖删除的代办旧闹钟残留（无实害，TodoReceiver 静默跳过）。
>    `TodoRepository` 新增 `cancelRuntimeForMissing(oldIds)`（逐 id 查
>    `findById`，已不存在则 cancelRuntime＝撤通知+闹钟+结束闹钟）；
>    `SettingsViewModel.restoreBackup` 在 importJson **前**快照
>    `todoRepository.loadAll()` 的全部 id，rescheduleAll 之后调用清理。
>    旧备份缺 todoItems 时表未动，findById 命中 → 不误撤。
- 版本 2.9.3（code 26），构建+单元测试通过；**待装真机复验**：导出 ZIP 用
  Windows 资源管理器看条目名不乱码；恢复一次后 dumpsys alarm 无已删代办闹钟。
- v2.9.2 剩余 3 项日常验证照旧（缺餐提示/微信读屏/疑似重复），生活费测试值 ¥2500 待改。

## 记账板块三需求：设计定稿 + 全部实现（2026-11-14，真机验收主体通过 → v2.9.2）

> 用户 3 项需求（漏记/地铁重复误吞/超前消费），与用户逐条确认设计后当天全部实现。
> 版本 2.9.2（code 25）。各项提交：A 查重 `4a03958`；C 生活费+预算卡 `97a5e9f`；
> B1 餐次标签 `98dcfb1`；B2 缺餐提示 `3a0e613`；B3 读屏捕捉 `47afb01`。
> 验收中修了 2 个 UI bug（见下）。

### 真机验收（2026-11-14 凌晨，OPPO，主体通过）
- ✅ 覆盖安装 code 25 数据完整（支出/收入/结余、原预算 ¥2000 无损）；
  无障碍服务更新后自动重连，监控心跳正常。
- ✅ C 预算卡全链路：生活费 2500 保存落 prefs → 预算 2000 仍生效 →
  「储蓄目标 ¥500.00 / 月」出现；日期进度点（46% 刻度线）、橙条+红字
  「超前消费：时间进度 46%，已用 75%」、「照当前速度月底约 ¥3230.97」全部正确。
- ✅ B1 餐次：记一笔弹窗「餐次（可空）」chips，凌晨 01:41 正确预选「不标」；
  选午餐保存后行副标题「餐饮 · 午餐 · 微信」，无标签的行不受影响。测试数据已删。
- ⏳ **B2 缺餐提示**：凌晨行为正确（1 点 < 早餐结束 10 点，不出提示）；
  **白天 10/14/20 点后**需验出现 → 忽略（当天不再提示）→ 去补记（预填餐次）。
- ⏳ **B3 读屏捕捉**：待用户微信内扫码真实支付验证；聊天收到含「支付成功」
  文字的消息不误报也待验。
- ⏳ **A 疑似重复**：待下次真实同价重复消费（如地铁同日两笔）验证第二笔
  入账并带橙色「疑似重复」角标。
- **验收后遗留**：prefs 里生活费是测试值 ¥2500（`bookkeeping_living_expense_cents=250000`），
  用户应在预算设置里改成真实值。

### 验收中发现并已修的 2 个 bug
1. **月底预测恒 ¥0.00**：`BookkeepingViewModel.recompute` 的投影用了
   `current.netExpenseCents`（上一轮旧状态）而非本轮局部 `netExpense`，
   最后一次 recompute 后永远滞后一拍。改用局部变量（真机复验 ¥3230.97 ✓）。
2. **储蓄目标行永不显示**：显示条件 `totalBudgetCents in 1 until budgetCents`，
   设了预算时 budgetCents==totalBudgetCents，区间上界排他 → 死条件。
   改为 `totalBudgetCents > 0 && livingExpenseCents > totalBudgetCents`（真机复验 ✓）。
- 坑（操作层面）：adb `input keyevent 111`（ESC）会关掉整个 Dialog 而不只是键盘，
  验收时导致一次「保存」没执行；收键盘应发 `keyevent 4`（BACK）。

### A. 入账查重误吞地铁费用 ✅ 已实现（`4a03958`）
- 根因：`confirmDraftLocked` 入账前 `findSimilarTransaction` 同类型+同金额+同商户、
  24h 窗口内已有一笔即静默拒收（草稿层 2 分钟桶无问题）。
- 实现：DB v11 加 `book_transaction.suspectedDuplicate`（MIGRATION_10_11）。
  5 分钟内相似 → 照旧跳过；5min–24h → 照常入账 + suspectedDuplicate=true，
  流水行标题下显示橙色「疑似重复」小标。窗口常量在
  `NotificationDraftRepository` companion（DUPLICATE_WINDOW_MILLIS/SUSPECTED_WINDOW_MILLIS）。

### C. 超前消费指标 ✅ 已实现（`97a5e9f`）
- **月生活费为主、预算可选**：生活费存 SharedPreferences（`bookkeeping_living_expense_cents`，
  不进 DB/备份）；月预算沿用原 `book_budget` TOTAL 行，留空时有效预算=生活费
  （`BookkeepingUiState.effectiveBudgetCents`）。预算设置弹窗新增「月生活费」字段。
- 预算卡（记账页顶部，已有卡片增强）：进度条上叠加**日期进度点**（BoxWithConstraints
  偏移竖线）+ 超前判断（支出进度 > 时间进度 → 橙色条 + 红字「超前消费：时间进度 x%，已用 y%」）
  + 「照当前速度月底约 ¥Z」+ 储蓄目标行（预算<生活费时显示）。仅当月显示进度/预测。

### B1. 餐次标签 ✅ 已实现（`98dcfb1`）
- DB v12 加 `book_transaction.mealTag`（MIGRATION_11_12，值 BREAKFAST/LUNCH/DINNER）。
- 常量与推断函数在 `BookTransactionEntity.companion`：`mealTagFor`（6–9 早餐/11–13 午餐/
  17–19 晚餐，其余 null）、`mealLabel`。
- 记一笔/编辑弹窗「餐次（可空）」chips（仅支出类型）；新增时按当前时间自动预选。
- 三条路径自动打标：手动记账（不预填时按时间）、通知草稿确认入账、OCR 校园卡导入
  （均按 occurredAt 时间，非支出不打标）。
- TransactionRow 副标题显示「分类 · 午餐 · 账户」。

### B2. 缺餐提示行 ✅ 已实现（`3a0e613`）
- VM recompute 算 `missingMeals`：某餐时段已过（10/14/20 点）、今天无该餐次标的支出、
  且未被忽略。忽略状态存 prefs stringSet（`bookkeeping_meal_hint_dismissed`，key=日期:餐次，
  只留当天条目，次日自动重置）。
- UI：记账页金额卡与预算卡之间浅橙卡行「今天 午餐 还没记 [忽略] [去补记]」；
  去补记打开记一笔弹窗并预填该餐次（`prefillMealTag` 参数）；FAB 正常记账会清空预填。

### B3. 无障碍读微信支付成功页 ✅ 已实现（`47afb01`，真机验证是重点）
- 新增 `notifications/PaymentScreenDetector`，挂在 MonitorAccessibilityService
  onAccessibilityEvent（仅微信包名，独立于专注检测节流）。
- 触发条件（防误报）：页面同时存在 ≤12 字的「支付成功/付款成功」短文本节点 **和**
  独立纯金额节点（`^[¥￥]?\s*\d+(\.\d{1,2})?$`）；聊天里整段长文本不会同时满足。
  扫描 BFS 上限 300 节点、500ms 节流、同金额 10 分钟抑制；命中后走
  `matchAndCreateDraft`（受既有记账捕捉开关约束）+ DraftNotifications，
  草稿层 2 分钟桶去重兜底。
- **真机验收重点**：微信内扫码支付（无通知场景）能否出草稿；聊天窗口收到含
  「支付成功」文字的消息不误报；耗电/卡顿无可感知恶化。

## v2.9.1 图标重设计 + 改名「时账」（2026-11-13/14，已装机验收 ✅）

- **图标（J3 定稿）**：蓝青三段柔和渐变底（`#85B6FF→#529BEE→#20C9E8` 对角）+
  玻璃拟态三卡 180° 中心对称（主卡 55.2dp/圆角 15.8/88% 白居中，左上 30%、右下 45% 底卡各露一角）+
  蓝色进度环 `#4F8CFF`（右上缺口）+ 浅蓝指针 `#7FB2FF`（长 9.4/宽 4.6，经真机两轮微调定）。
  新增 `ic_launcher_background.xml`、`ic_launcher_monochrome.xml`（Android 13+ 主题图标）；
  foreground/legacy/adaptive 三件套全部重写。
- **改名**：`app_name` 专注提醒→**时账**（用户从 20+ 候选中选定，极简双字双关：时间账+钱账）；
  DetectionHelper 通知渠道名、HealthCheckReceiver 通知标题同步改。SettingsScreen 的
  「专注提醒、每日汇总…」是功能枚举文案，未动。**注意**：通知渠道名系统固化，覆盖安装后
  系统设置里可能仍显旧名，卸载重装才刷新。
- **版本**：2.9.1（code 24），覆盖安装数据完整，真机验收通过（2026-11-14）。
- 设计过程：共 20+ 方案三轮可视化预览（会话目录 icon-*.html），用户逐轮反馈收敛：
  中心圆点去掉→卡片与主色冲突→玻璃拟态→图案不明显→对称性→放大→指针缩小。
- 教训：adaptive icon 内容虽按 108dp 画布设计，构图主体务必居中（偏置层叠卡真机上明显歪）；
  矢量卡片圆角 <25% 在小尺寸读作矩形。

## 备份真机演练 ✅ 全过（2026-11-13 傍晚，OPPO，会话代操作）

- **A 导出**：设置页一键导出 ZIP（141KB）→ pull 校验：schemaVersion=1、17 表齐全
  （todoItems=4/reminderItems=2/流水 39 与真机一致）。**v2.8.3 流式 ZIP 导出实测闭环**。
- **D+ B 回滚恢复**：先建 DrillTest 代办（闹钟 17:00 起排）→ 恢复同份备份 →
  DrillTest 被覆盖删除（搜索 0 结果）、提醒/代办闹钟按备份重排（dumpsys 确认）。
- **C1 版本边界**：schemaVersion=2 → 拒绝（BackupRepository.kt:173），诊断数据未动。
- **C2 缺 todoItems**：删字段后恢复 → Toast「代办 0 条」（跳过代办表），4 条已完成
  代办原样保留。
- 演练文件：`C:\Users\admin\.zcode\workspace\drillA\`（PC 端校验副本）；手机 Download/
  下留有 focusbook-backup-20261113-1650.zip（真实备份）+ drill-restore/c1/c2.json（可删）。
- **发现 1（小 bug，待修）**：导出 ZIP 内 CSV 条目名乱码（`ަªÕìòµÁüµ¦¦.csv`）——
  ZIP 条目名用本地码表编码中文文件名所致，内容不受影响。
- **发现 2（低优先级改进）**：恢复不取消被删代办的旧闹钟——restore 直写表绕过
  TodoRepository.delete 的 cancelRuntime，被删代办闹钟成僵尸（实测 DrillTest 的
  19:00 闹钟残留）。无实害：TodoReceiver 对已删代办 `find ?: return` 静默跳过，
  闹钟触发后自灭。改进方向：restore 后按恢复前全量 ID cancel，或 TodoReceiver
  触发时顺带 cancel。
- 坑：OPPO SAF 选择器「保存」需先进目录（文件名预填在目录内才出现）；搜索不索引
  新推文件；uiautomator 坐标是真实像素（1080 宽），截图 Read 显示是 910 宽（×1.187）。

## v2.9.0 真机验收 ✅ 全过（2026-11-13 下午，OPPO，tag `v2.9.0-backlog-batch`）

- 2026-11-13 需求池 7 项全部落地并验收闭环：P0×2（划掉恢复/通知按钮）、
  P1×2（日历重排/记账每日提醒）、P2（柱形图弹窗）、P3（统计口径）。
- 覆盖安装 code 23 数据完整。本节验收清单全部通过，无遗留问题。

## P3 专注统计口径（2026-11-13，`fe8dd9a`，已验收 ✅）

- 原「日均较昨日」= 范围日均 vs 昨日单日，口径别扭。拆为两个指标：
  **今日较昨日 +x%**（单日对比，今日>昨日仍用 error 色警示）+ **日均**（纯范围日均，无对比）。
- FocusStatsUiState 新增 `todayTotalMillis`（refresh 时从 data.dailyTotals 取当日行）；
  今日/昨日任一无数据显示「昨日无记录/今日暂无记录」。
- compileDebugKotlin + testDebugUnitTest 通过。**真机验收项**：总览卡显示「日均 X / 昨日 Y /
  今日较昨日 ±x%」，数字与柱状图当日一致。

## P2 统计柱形点击弹小窗（2026-11-13，`25ff405`，已验收 ✅）

- 新增共享 `ChartBarPopup`（core/ui）：锚定柱形顶部的 Popup 小窗（标题=日期、明细一行，
  focusable，点外部关闭）。
- **专注统计每日时长**（StatsScreen）：原柱下方内联明细文本（v2.3.4 由弹窗改内联的）删除，
  改回锚定弹窗（用户明确偏好弹窗样式），显示日期+时长+本地精确/系统回填。
- **记账每日支出图**（BookkeepingReport.DailyExpenseCard）：原来不可点击，柱子加
  clickable + 选中描边 + 弹窗显示日期+当日支出金额。
- compileDebugKotlin + testDebugUnitTest 通过。**真机验收项**：专注图点柱弹窗、点外部关闭、
  高柱弹窗不越界（系统自动钳制）；记账图点柱弹窗；两图选中描边。

## P1 日历重排 + 记账每日提醒（2026-11-13，`c291cd7`/`bcb0066`，已验收 ✅）

- **P1-3 日历重排（`c291cd7`）**：总览卡只留进行中四组（今天/未来日程、待完成截止、
  待确认/今天/未来提醒、待完成代办）；历史/已完成/已停用移入标题栏「历史 N」按钮打开的
  全屏 Dialog（可操作：编辑、截止撤销完成、提醒启停、代办撤销/清空）。副标题只统计进行中。
  11 个弹窗状态收敛为 sealed interface `CalendarDialog` + 单个 `activeDialog` 状态，
  渲染段改 `when`；分组过滤抽 `historyBuckets()` 供入口计数与历史页共用。
  注意：提醒/代办历史按状态展示（不按月），日程/截止随当前查看月份。
- **P1-4 记账每日提醒（`bcb0066`）**：DailySummaryScheduler 改为按 `DailySummaryConfig`
  调度（SharedPreferences，默认开/21:30，工作名 `daily_bookkeeping_summary` 不变）；
  关闭即 cancelUniqueWork，开启按配置时间算 initialDelay；设置页免扰卡后新增
  「记账每日提醒」卡（开关+TimeOfDayField，改后立即重排）；应用启动走 scheduleFromConfig；
  WorkManager 周期任务开机自动恢复，无需 BOOT receiver。**注意 WorkManager 周期任务有漂移，
  非精确闹钟**（原 21:00 实现同样如此）。
- compileDebugKotlin + testDebugUnitTest 通过。**真机验收项**：总览卡四组只显示进行中、
  历史 N 计数正确、历史页四段+各操作（编辑/撤销完成/启停/撤销/清空）、新建/搜索/各编辑器
  回归、记账提醒默认 21:30 到点、改时间立即生效、开关关闭后不再推送。

## v2.8.4 真机验收（2026-11-13 凌晨，OPPO，主体通过）

- **已装真机**：2.8.4（code 22，覆盖安装），数据完整，无障碍服务/健康检查闹钟正常。
- **P0-2 按钮 ✅**：通用提醒通知带 完成/延后 10 分钟/跳过本次；日志确认点击
  `ACTION_COMPLETE → ReminderReceiver` → 通知取消、状态落库，端到端通过。
- **P0-1 划掉恢复 ✅**：通用提醒（id 30006）两次划掉分别 **18ms/24ms** 弹回；
  代办强提醒（id 175551，todo_strong 通道）两次划掉 **21ms** 内弹回；按钮/进 APP
  结束后不再弹回（deleteIntent 不触发的路径正确）。
- **专注族 ✅（2026-11-13 下午补验）**：专注强提醒（id 4）两次划掉 15/16ms 弹回；
  进 APP（app cancel, reason 8）后无重发（已 ack，补发检查跳过）。
- **④ 跳过**：通用提醒进 APP 被清后退出、60s 补发会把它带回来（occurrence 仍
  pending 时）——用户选择跳过不验，视为接受该设计行为；日后若嫌烦给补发加宽限。
- 测试数据 ST1（已点完成）/ST2/测试待办待清理。
- **坑**：`run-as cat databases/` 拉库 + WAL 活跃 → 本地镜像必然 malformed，
  `.recover` 也救不了；验收别依赖离线读库，用 dumpsys/logcat。

## P0 提醒修复（2026-11-13，`5029995`，已验收 ✅）

- **P0-1 划掉不恢复**：`StickyRepostReceiver` 重写——deleteIntent 不再塞整个
  Notification（TransactionTooLargeException 高危），只带最小 ID，receiver 收到后
  按通知族重建：通用提醒（按 pending occurrence/MISSED→FINAL 查 DB 重发）、
  日程/截止（提醒行发出后即删，凭 itemType/itemId 回查实体重建）、代办（查 todo
  状态重发）、专注规则（SessionStore「已提醒未确认」才重发，无 grace 后缀）、
  健康（重跑 runCheck）。`deleteIntent(context, action, notificationId) {}` 新签名。
- **双保险**：HealthCheckReceiver 60s runCheck 兼职补发——通用提醒（有 pending
  occurrence）、专注规则（notified 未 ack）、时间点/时间段强代办（startAt≤now<endAt）
  不在场（`activeNotifications` 对比）就重发；`ComposeShellActivity.isForeground`
  （onResume/onPause 维护）为真时跳过，避免进 APP 清理后弹回。
  覆盖不到的：日程/截止（提醒行已删）、重复间隔代办——只靠 deleteIntent。
  健康检查闹钟只在监控开启时跑，监控关闭期间补发同样只有 deleteIntent。
- **P0-2 action 按钮**：ReminderNotification.post 恢复 完成/延后 X 分钟(非 FINAL)/
  跳过本次（v2.5.0 代码回归），指向 ReminderReceiver 既有 ACTION_COMPLETE/SNOOZE/
  SKIP（receiver 处理逻辑 v2.6.0 起一直在，未动）。requestCode 通知ID*10+offset。
- 新增 `ReminderRepository.loadPendingOccurrences()`；HealthCheckReceiver 改 goAsync
  协程 + try/catch（顺带修了体检备选清单的「协程无 ExceptionHandler」）。
- compileDebugKotlin + testDebugUnitTest 通过。**真机验收项**：强提醒通知划掉后
  立即恢复（五个族各测一个）、按钮直接完成/延后/跳过、进 APP 划掉不弹回、
  专注强提醒划掉恢复且不带倒计时文案。
- 中途踩坑：CalendarReminderReceiver 移函数进 companion 时一次 Edit 把函数头
  截断，靠大段整体重写修复——移动代码块时应整段替换而非锚点拼接。

## v2.8.3 真机验收（2026-11-13 凌晨，OPPO，部分通过）

- **已装真机**：v2.8.3 优化版（versionName 仍 2.8.1/code 21，覆盖安装），数据完整：
  监控运行中、心跳正常、3 条规则/预设完好。
- **双代办并发通知 ✅**：NBTest1/NBTest2 同设 01:15，两条 `todo_normal` 通知同时在线
  （id 139215/145665，新 5 万槽位 splitmix 映射），互不覆盖——通知 ID 冲突修复确认。
- **未测**：流式 ZIP 导出（用户取消）、遮罩触发速度（用户选择跳过，风险低）。
  导出实测并入备份演练（见「下次继续」）。

## v2.8.3 优化清单执行进度（2026-11-13，每条独立提交）

- ✅ 项1[高] `f6c509e`：无障碍事件回调 500ms 节流（漏掉由 5s 轮询兜底）；心跳内存缓存
  15s 落盘一次（onUnbind/onDestroy 强制落盘）；MonitorState 注入 DetectionHelper 单例。
- ✅ 项2[高] `7d54e34`：commitImport/undoImport/addOcrTransaction、日程/截止跨表写
  （saveEvent/saveTask/deleteEvent/deleteTask/setTaskCompleted/snooze）、confirmAll/
  ignoreAll 全部包 `database.withTransaction`（三个仓库新增 database 参数，AppContainer 注入）；
  confirmDraft 提取 confirmDraftLocked 供 confirmAll 事务内复用。
- ✅ 项3[高] `3565a57`：代办通知段扩到 5 万槽位（强 40000-89999 / 普通 100000-149999 /
  窗口 150000-199999），splitmix64 打散自增 id，确定性可重算 cancel；旧段 40000-42999
  仍在新强提醒段内，升级后旧通知会被进入 APP 清理回收。DetectionHelper fallback 改用
  段顶专用子段 9801-9999（focusRuleFallbackNotificationId），不再与正常规则顺序 ID 互顶。
- ✅ 项4[中] 部分 `ce7d030`：CalendarScreen 的 dayEvents/dayTasks/dayReminders/
  reminderOverview/eventDates/taskDates/reminderDates 全部 remember；分类名/色预建 Map；
  BookkeepingScreen TransactionRow 改收 accountNames/categoryNames/categoryColors Map。
  **剩余未做**：两屏弹窗状态收敛 sealed class（11/12 个弹窗状态）、重复删除确认弹窗合并、
  硬编码语义色入主题——留给下一阶段（建议独立会话）。
- ✅ 项5[中] `7c806f0`：导出改流式——PendingExport 持有 writeTo(OutputStream) 而非
  ByteArray，BackupRepository 提供 writeBackupJsonTo/writeTransactionsCsvTo/
  writeBackupZip（gson.toJson(payload, Appendable) + 逐行 CSV，不再同时持三份字节）。
- 修复过程中 3 个编译错：splitmix 常量超 Long.MAX（改十进制负数）、Char write、
  confirmDraftLocked 漏改 draft.id——均已修，compileDebugKotlin 通过；单测见下。

## 代码体检结论（2026-11-13，只读审查，未改代码）— v2.8.3 候选优化清单

> 本轮由 3 个只读子代理扫完全部 132 个 Kotlin 文件（25k 行），结论按优先级排序。
> 每条独立小步修复 + 提交。整体评价：无 GlobalScope/runBlocking/主线程 DB 查询，
> 闹钟调度与重启恢复规范，底子好；问题集中在「无障碍热路径」和「多步写无事务」两类。

1. **[高] 无障碍检测热路径**：`MonitorAccessibilityService.kt:112-121` 每个事件（高峰每秒
   多次）都 doTick → 全量扫 5 分钟 UsageEvents + 多次 prefs 读写；`124,207-213` 每事件
   写心跳；`DetectionHelper.kt:176` doCheck 每次 new MonitorState。修法：回调只记
   lastAppPkg，检测交给 5 秒轮询（或 500ms 节流）；心跳内存缓存+定期落盘；MonitorState 注入单例。
2. **[高] 多步 DB 写无事务**：`BookkeepingRepository.kt:294-413` commitImport 四步写；
   `447-508` OCR 导入竞态+非原子；`415-422` undoImport 三步写；`CalendarRepository.kt:111-118,205-216`
   日程/代办+提醒表跨表写（崩溃产生幽灵闹钟）；`NotificationDraftRepository.kt:285-296`
   confirmAll 每条 4+ 次往返。修法：全部包 `database.withTransaction`；confirmAll 批量预载。
3. **[高] 通知 ID 冲突（用户可见 bug）**：`NotificationIds.kt:63-71` `todoId % 999` —
   相差 999 的两条待办互顶（强提醒被普通提醒覆盖）；`DetectionHelper.kt:471-472`
   `hashCode()%9999` 回退同样碰撞。修法：确定性唯一映射 + 段内去重。
4. **[中] God Composable + 重组浪费**：`CalendarScreen.kt:85-497`（~410 行、11 个弹窗
   状态）、`BookkeepingScreen.kt:85-500`（12 个弹窗状态、3 个子 VM 内联创建）；
   `CalendarScreen.kt:229-231,611-613` dayEvents 等每次重组全量过滤未 remember；
   `293-297` LazyColumn 每行 O(n) 查分类。修法：弹窗状态收敛 sealed class、派生数据
   remember(key) 或下沉 VM、预建 Map。附带：5 处重复删除确认弹窗、11 个文件硬编码语义色。
5. **[中] 备份导出内存峰值 ≈ 数据量 3 倍**：`BackupRepository.kt:79-152` 全表拼 JSON
   String + CSV + ZIP 字节共存，流水多易 OOM。修法：流式写 ZipOutputStream。

备选（未进 Top5，留意）：全项目 0 外键约束（备份导入顺序错→孤儿数据）；
`ReminderReceiver.kt:20-34` 协程无 ExceptionHandler（DB 异常崩进程）；
`FocusBookDatabase.kt:35` exportSchema=false + 10 个手写迁移无回归测试；
`ReminderRepository.kt:100-110` rescheduleAll N+1；
`HealthCheckScheduler.kt:23-27` 60s setRepeating 在 Doze 下不可靠；
`StickyRepostReceiver.kt:24,38-50` PendingIntent 塞整个 Notification 有
TransactionTooLargeException 风险；`SessionStore.kt:89-97` pause 两次 apply 非原子；
中文文案未入 strings.xml。

## v2.8.2：代办总览

- **功能**：日历页新增单个可展开的「总览」卡片，内分四段：**日程**（今天/未来/历史）、
  **截止**（待完成/已完成，带勾选切换）、**提醒**（待确认/今天/未来/历史/已停用）、
  **代办**（待完成/已完成，已完成划线 +「完成于 M 月 d 日 HH:mm」+ 每行「撤销」+
  组级「清空」）；卡片高度上限 360dp 内滚动，副标题汇总各类型条数。原「通用提醒总览/
  代办总览」两张独立卡片已合并删除，"通用提醒"文案统一改回"提醒"。
- **决策**：已完成一直保留 + 手动清空；支持撤销完成（恢复待完成并按策略重排闹钟，
  时间点已过的不再触发）；总览页整体重排暂缓（看完代办总览再定）。
- **改动文件**：TodoDao（observeCompleted/clearCompleted）、TodoRepository
  （undoComplete/clearCompleted）、CalendarViewModel（completedTodos+2 方法）、
  CalendarScreen（OverviewCard 四段总览 + OverviewEventRow/OverviewTaskRow/
  TodoOverviewRow/泛型 OverviewGroup）、TodoEditorDialog
  （TodoNotificationXStrategy 改 internal 复用）。
- **真机验收（OPPO，2026-11-11 全过）**：合并总览卡片四段显示 ✓（日程今天/历史、
  截止已完成勾选、提醒今天开关、代办空态）；新建 OVTest 后总览实时出现在待完成 ✓；
  日视图点完成 → 已完成组（划线+完成时间+撤销/清空）✓；撤销后回待完成且 dumpsys
  确认闹钟重排（03:00 起始）✓；再次完成 + 清空 → 空态、无残留代办闹钟 ✓；测试数据
  已随清空删除。
- **提交**：见 git tag `v2.8.2-todo-overview`。

## 上一版本 — v2.8.1（2026-11-09 已提交收尾）

## 状态

- **提交**：`a14411e` — v2.8.1，tag `v2.8.1-todo-quiet-fixes`，工作区干净。
- **真机**：OPPO 已装 2.8.1（code 21）+ 滚轮间隔选择器，数据完整。
- **真机验收全部通过**：
  - 删除代办后编辑弹窗关闭；
  - DelTest 19:45 时间点代办 19:45:13 准时发 `todo_normal` 通知（AUTO_CANCEL），
    19:46:48 点击后自动清除；测试数据 PointTest/DelTest 均已删除；
  - 间隔滚轮选择器（快捷芯片 + 小时 1–48 / 天 1–30 收窄滚轮）用户验收通过。
- 详细修改与验证证据见根目录 `V2.8.1-CHANGE-REPORT.md`。

## 本版本做了什么

- 免扰时段改按设备本地时区（原按 UTC 会偏移 8 小时），补 Asia/Shanghai 回归测试。
- 备份 JSON 增加 `todoItems`；旧备份缺字段不清空本机代办；恢复后重排代办。
- 开机 / 应用更新后重排代办闹钟。
- 已停用代办新增「已停用」区块与「启用」入口；编辑停用代办不再发通知。
- 时间段代办独立 42xxx ID 段，不纳入「进入 APP 清理强提醒」；窗口结束自动撤除。
- 普通代办通知点击后自动清除；编辑器拒绝已过去的时间点和已结束的窗口。
- 搜索覆盖代办；补全「任务→截止」遗漏文案；免扰配置修改后立即重排闹钟。
- 代办编辑器：删除后关闭弹窗；间隔选择改为滚轮（`IntervalPickerDialog/Field`，
  快捷芯片 + 按单位收窄范围），复用 `TimePickers.kt` 的 `WheelColumn`（改 internal）。

## 已定的关键决策

- 时间段代办用独立 42xxx 通知 ID，**不**纳入「进入 APP 清理强提醒」。
- 旧备份没有 `todoItems` 字段时，恢复**不删除**本机代办。
- 免扰时段只覆盖日历/截止/通用提醒/代办，不覆盖专注提醒/遮罩；时区显式
  `ZoneId.systemDefault()`，纯函数测试传固定 Asia/Shanghai。
- 间隔滚轮上限：小时 ≤48、天 ≤30；快捷芯片 1/2/6/12 小时、1/3/7 天。

## 踩过的坑

- OPPO 闹钟对齐给 `setExactAndAllowWhileIdle` 加最长约 40 分钟 window；实测 19:45
  闹钟 19:45:13 触发（13 秒延迟），dumpsys `origWhen` 正确不代表准点。
- 真机截图在会话里被缩放，`input tap` 坐标要按 `wm size`(1080x2374) 与截图实际
  像素换算；用户正在用手机时不要盲点（会误触到 QQ/Outlook）。
- 代办编辑器原「删除」只删数据不关弹窗，看起来像没生效。
- 系统通知 zen 日志滚动快（约 1 小时），验收要在触发后及时 dump。

## 下次继续（按顺序）

0. **需求池（用户 2026-11-13 提出，已排序）**：7 项全部落地并验收 ✅
   （P0×2 `5029995`；P1×2 `c291cd7`/`bcb0066`；P2 `25ff405`；P3 `fe8dd9a`）。
   v2.9.0（code 23，tag `v2.9.0-backlog-batch`）已装真机，验收全过。
1. ~~备份真机演练~~ ✅ 2026-11-13 全过（见顶部小节，含两个新发现）。
2. ~~旧需求（总览页代办列表/重排）~~ 已被 v2.8.2 代办总览 + v2.9.0 日历重排覆盖。
3. 阶段 6：测试矩阵、性能/耗电、release 签名 APK。
3. 会话管理：新版本新会话；一阶段一会话；节点完成即 /compact。

Links: 相关记忆 phase-10-todos-quiet-hours、focusreminder-revived。
