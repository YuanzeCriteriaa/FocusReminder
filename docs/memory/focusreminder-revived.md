---
name: focusreminder-revived
description: FocusReminder_Revived 入口记忆——版本线、当前状态、未实现需求与继续顺序（更新至 2026-11-14：桌面卡系列 2.9.6(A/B/C/D)，D 摘要卡真机验收通过；B/C 卡待验收）
metadata:
  node_type: memory
  type: project
  originSessionId: session_current
---

本文件由 FocusReminder_1 / _2 / _3 三个会话整合而成（2026-11-09），是新会话（FocusReminder_Revived 及之后）的**首选入口**：先读这里，再按需读 `HANDOFF.md`，不要重新探索代码或重复读大文档。

## 版本线（三个会话各做了什么）

- **FocusReminder_1**（11-05~11-09，2087 条消息）：v2.5.0（tag `v2.5.0-reminders-search`，已提交）——通用提醒类型全套：DB v9、AlarmManager 调度、日历提醒编辑器/月视图标记/总览、跨类型搜索、专注提醒防误划、备份/重启恢复。细节见 [[phase-9-reminders-search]]。
- **FocusReminder_2**（11-08，528 条消息）：开发 v2.8.0「任务→截止、一次性代办、提醒策略」并部分真机验证；尾部用户提出新需求（见下）。会话因上下文超限中止。
- **FocusReminder_3**（11-08~09，353 条消息）：v2.8.0 真机验收 + v2.8.1 修复（免扰 UTC 时区、备份缺代办、开机重排、停用恢复入口、窗口策略等），生成 HANDOFF 与变更报告。细节见 [[phase-10-todos-quiet-hours]]。

## 当前状态（2026-11-09 深夜收尾）

- **v2.8.1 已提交收尾**：`a14411e`，tag `v2.8.1-todo-quiet-fixes`，工作区干净；OPPO 运行 2.8.1（code 21）+ 滚轮间隔选择器，数据完整。
- **真机验收全部通过**：删除代办后弹窗关闭（PointTest 已删）；DelTest 19:45 时间点代办准时发通知（19:45:13，批处理延迟 13 秒）+ 点击 AUTO_CANCEL 清除；间隔滚轮用户验收通过。细节见 [[phase-10-todos-quiet-hours]]。
- 本会话新增：按间隔策略的间隔选择改为滚轮（`IntervalPickerDialog`/`IntervalPickerField`，快捷芯片 + 小时 ≤48/天 ≤30 收窄滚轮）。
- **v2.8.2 总览改版（_Revived 会话）**：合并式「总览」卡片（内分日程/截止/提醒/代办四段）+ 代办撤销完成/手动清空已实现；**已提交收尾**（2026-11-11，`3508ee1`，tag `v2.8.2-todo-overview`，版本号保持 2.8.1/21），我代操作真机验收全过（含撤销后 dumpsys 确认闹钟重排、清空后无残留代办闹钟），测试数据 OVTest 已随清空删除。决策见 [[todo-overview-decisions]]。
- **v2.8.3 优化 + P0 提醒修复（2026-11-13）**：体检优化 5 提交见 [[v2-8-3-optimizations]]；需求池 P0 两项已修（`5029995`，划掉强提醒按族重建+补发、通知三按钮）见 [[p0-reminder-fixes]]，真机验收全过（专注族划掉恢复下午补验通过；60s 补发用户选择跳过）。
- **v2.9.0 需求池批次（2026-11-13，验收全过）**：P1 日历重排+历史记录 Dialog+弹窗收敛（`c291cd7`）、P1 记账每日提醒可配置（`bcb0066`）、P2 柱形图锚定弹窗（`25ff405`）、P3 统计口径拆分（`fe8dd9a`）；tag `v2.9.0-backlog-batch`，code 23 已装 OPPO。需求池清空，细节见 [[backlog-2026-11-13]]。
- **v2.9.1 图标+改名（2026-11-13/14，验收通过）**：新自适应图标（玻璃层叠卡+进度环时钟）+ 改名「时账」（846bdfe），细节见 [[v2-9-1-icon-rename]]。同日备份真机演练 A-D 全过（见 HANDOFF）。
- **v2.9.2 记账批次（2026-11-14，实现+真机验收主体通过）**：查重修复（5min 严格窗+疑似重复角标）、生活费+预算卡（进度点/超前判断/月底预测/储蓄目标）、餐次标签、缺餐提示行、微信读屏捕捉（PaymentScreenDetector）。验收中修 2 个 UI bug（预测滞后/储蓄行死条件）。剩 3 项日常验证（缺餐提示白天、微信扫码读屏、地铁疑似重复），细节见 [[v2-9-2-bookkeeping-batch]] 与 HANDOFF.md 顶部节。
- **v2.9.6(A) 今日总览卡（2026-11-14，原 v2.9.6）**：4×2 Glance widget 装机验收主体通过；后续用户决定**整体删除该卡**（71a7d9c），遗留经验= B/C/D 卡强制设计约束，见 [[v2-9-6-widget-overview-card]]。
- **v2.9.6(B) B 快捷打卡卡（2026-11-14，原 v2.9.7，`8f5ea54`+`7ed3137`，code 30 已装机，排版/配色已验收）**：**用户后改为仅快捷记账**——专注按钮/WidgetFocusReceiver/预设配置/预设自动刷新监听已全部移除（初版 e866f9b 含一键开始专注）。现布局：标题「快捷记账」居中 + 2×2 分类格（按位置配色蓝绿橙紫，深浅色自适应；点击直达记账页预填弹窗，空槽跳设置）。分类按钮=跳转预填、APP 内自选配置（≤4 个支出一级分类）。新 widget 包 2 文件（QuickCheckInWidget/QuickCheckInConfig）+ BookkeepingNavigation 预填单例 + 设置页 WidgetQuickCard 配置卡 + book_category 去抖自动刷新。**Glance 等分网格关键坑（HANDOFF 有全文）：格子必须 `width(0.dp)+defaultWeight()` 零基准等分**——wrap 基准随文字不等宽、match_parent 不收缩会挤出屏幕；Row 放 weighted 子元素时 Row 自身要 fillMaxWidth。剩验收：点分类→预填弹窗（冷/热进程）、空槽跳转、深浅色。

- **v2.9.6(C) C 今日课表卡（2026-11-14，原 v2.9.8，`a1b16c5`，code 31 已出包**未装机**）**：4×2 竖排列表（用户定稿 B/C/D 同页：B 2×2+C 4×2+D 4×1=5 行），直显 3 节超出折叠「+N节」；只取 ICS 有时间的忙事件（非 allDay/非 transparent），进行中蓝底高亮，下一节倒计时、空态/课后补「明天 第一节」。纯函数层 TimetableCardLogic（6 单测过）+ TodayTimetableWidget（独立 renderMutex）+ 精确闹钟 WidgetTimetableScheduler（0点/课程边界，渲染自续闹钟链，canScheduleExactAlarms 兜底 30min 周期）+ ics_event 表监听刷新 + CalendarPageNavigation 单例（calendar_page extra 直达课表第二页）。**待验收：桌面加卡/高亮/倒计时/整卡跳转（冷热进程）/重导 .ics 刷新/深浅色**。下一步 D 专注状态条 4×1。
- **v2.9.6(D) D 今日摘要卡（2026-11-14，原 v2.9.9，`67bb1cd`，code 32，**真机验收通过 ✅**）**：**D 卡改版——原「专注状态条 4×1」取消**，改为 2×2 摘要卡（用户三轮定稿：专注+屏幕使用时间两者都要/上下两块/分块各自跳）。上块蓝格今日支出（loadTransactions filter EXPENSE），下块绿格两行「专注 X · N次」「屏幕 X」（UsageStatsManager 全应用前台合计，同包多 bucket 取 max，无权限显示 --）。纯函数层 SummaryCardLogic（4 单测过）+ TodaySummaryWidget（独立 renderMutex，**无自建闹钟**：跨天搭 C 卡 0 点闹钟链，即时性靠 DB 监听 book_transaction/focus_segment + 30min 周期）。布局前提变 6 行（B 2×2+C 4×2+D 2×2）。装机坑：**出包后必须真装到手机，桌面才能搜到新卡**（用户一度搜不到，其实是 code 31 旧包未装）。

## 未实现的需求（仅存在于 _2 尾部用户消息，其他文件均未覆盖）

1. ~~每项代办完成后可标记为「已完成」~~ —— 已确认在 _3 落地（`TodoEntity.completedAt` + TodoRow「完成」按钮）。
2. ~~总览页面逐条列出已完成/待完成的代办，与提醒总览并列~~ —— v2.8.2 已实现并验收通过（见 [[todo-overview-decisions]]）。
3. 重新排版总览页，避免臃肿 —— 用户决定先看代办总览效果再定，暂缓。

## 下次继续（按顺序）

0. **v2.9.6(B) B 快捷打卡卡用户验收**（设置页选分类→桌面添加卡→验预填跳转/空槽/深浅色）；**v2.9.6(C) C 今日课表卡装机验收**（code 31 已出包未装机；D 卡验收时已确认新包安装后桌面可搜到）；~~v2.9.6(D) D 今日摘要卡~~（**验收通过 ✅**）；**v2.9.2 收尾**：3 项日常验证等用户顺手确认后更新 [[v2-9-2-bookkeeping-batch]]；手机上生活费测试值 ¥2500 待用户改真实值。
1. 备份演练的两个小发现（CSV 乱码、恢复僵尸闹钟）待修，见 [[backup-drill-plan]]。
2. 阶段 6（测试矩阵、性能/耗电、release 签名）。
3. 项4 剩余 UI 重构（硬编码语义色入主题等，见 [[v2-8-3-optimizations]]）。
4. 会话管理：一阶段一会话；节点完成即 /compact；新版本新会话。

## 会话管理约束（见项目 AGENTS.md）

一阶段一会话；工具调用 ~150 次或完成一个节点即提醒 /compact；版本收尾更新本文件或 `HANDOFF.md`。

Links: [[todo-overview-decisions]], [[phase-10-todos-quiet-hours]], [[phase-9-reminders-search]], [[android-build-environment]], [[design-grilling-workflow]].
