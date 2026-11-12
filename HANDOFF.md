# HANDOFF — v2.8.2（2026-11-11）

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

1. **备份真机演练**（2026-11-11 凌晨已备好方案未执行）：A 安全备份导出→pull 校验；
   B 同份恢复+闹钟重排验证；C 边界（schemaVersion=2 拒绝 / 缺 todoItems 保留代办）；
   D 真实回滚。分工：用户点真机、会话截图验证。**注意：演练前确认无专注会话进行中**
   （当天凌晨遇遮罩盖微信，用户选择收工）。
2. 旧需求（_2 尾部提出，仍未实现）：
   - 总览页逐条列出已完成/待完成代办，与提醒总览并列；
   - 重新排版总览页，避免臃肿。
2. 阶段 6：测试矩阵、性能/耗电、release 签名 APK。
3. 会话管理：新版本新会话；一阶段一会话；节点完成即 /compact。

Links: 相关记忆 phase-10-todos-quiet-hours、focusreminder-revived。
