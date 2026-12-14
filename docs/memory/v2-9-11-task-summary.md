---
name: v2-9-11-task-summary
description: v2.9.11 截止进常驻汇总（轻量并入作业 200_001/到点补弹/免扰豁免截止）已实现+88 单测过+提交 8b1924a，出包 code 37 未装机
metadata:
  node_type: memory
  type: project
  originSessionId: sess_c57019f2-b353-49fd-a780-bdf703fad13f
---

v2.9.11「截止进常驻汇总」（2026-11-23 实现，2026-11-24 装机验收 **9.5/10 通过**；特性 `8b1924a`+**验收三修 `d520e7d`** 已装真机，code 37）：**轻量并入**（不动表结构合体，完整合并方向 C 暂缓）。设计四条（grilling 定稿）：①截止编辑器「截止前进常驻汇总」开关，与作业共用 200_001，新建默认开、旧数据不动（DB 默认 0）；②到点没设提前提醒才补弹一次，已设的不重复弹；③汇总分区展示——作业组在前、截止组在后插「── 截止 ──」分隔行，标题「作业·截止」；④免扰不再覆盖截止（日程/提醒/代办照旧）。唯一剩项：旧备份恢复并入下次备份演练。

**验收三修（d520e7d，装机回归过）**：
- 到点「不重复弹」判定从触发时改**排程时**（rescheduleTaskDueAlarm 里 hasEnabledReminder 拦截）——提前提醒触发后行即删，触发时查会漏判。
- **截止写路径漏挂汇总刷新**：CalendarRepository 加 `onTasksChanged` 回调（saveTask/deleteTask/setTaskCompleted 后），AppContainer 接 refreshSummary。
- **有提醒行的截止过期后常驻滞留**：handleFire 的 TASK 分支触发后补 refreshSummary（回归实锤 21ms 内常驻刷新）。

**坑与关键点**：
- 渠道名系统固化 → 截止到点新建独立渠道 `task_due`「截止到点提醒」，不复用 assignment_due。
- 通知段：截止到点用 250xxx（TASK_DUE），与作业 200_100+ 分段防取模互撞；requestCode=2_000_000+taskId 避开 reminder.id 空间。
- 双源汇总：`AssignmentRepository` 构造加 `taskSummaryLoader` lambda（AppContainer 传 calendarTaskDao().loadAll()），`repostSummary` 委托 refreshSummary；SummaryRow.assignmentId 改名 itemId。
- 顺带闭环 v2.9.9 遗留：restoreBackup 补 `assignmentRepository.rescheduleAll()`。
- 到点闹钟在 OPPO 有系统对齐窗（window ~1m40s），实测晚 2-57 秒触发，dumpsys 别误判。
- dumpsys alarm 的 grep 要区分**活跃列表 vs 历史统计区**（Recent uses/Snapshot 区有 cancel 记录，别当活跃闹钟）。

关联 [[v2-9-9-assignment-module]]、[[v2-9-8-canvas-import]]。
