---
name: todo-overview-decisions
description: v2.8.2 代办总览的设计决策（用户 2026-11-09 经四问确认）——独立卡片、已完成保留+手动清空、支持撤销完成、「提醒总览」改名「通用提醒总览」
metadata:
  node_type: memory
  type: project
  originSessionId: sess_2840c73f-5b73-47be-88de-06433c37f845
---

v2.8.2「代办总览」动手前经 AskUserQuestion 确认的范围（2026-11-09 深夜，FocusReminder_Revived 会话）：

- **形态**：日历页「通用提醒总览」卡片下方新增独立「代办总览」卡片，展开/收起交互与提醒总览一致，内分「待完成/已完成」两组。用户要求把「提醒总览」改名为更贴合功能的名称——我定为「通用提醒总览」，**用户未明确认可这个名字**，验收时可再改。
- **已完成代办**：一直保留 + 手动「清空」（只删已完成，不动待完成/已停用）；已完成行划线标题 + 副标题「完成于 M 月 d 日 HH:mm」。
- **撤销完成**：已完成行每行「撤销」，恢复为待完成并重排闹钟/通知；时间点已过的不触发（与编辑器拒绝过去时间点的规则一致）。
- **总览页重排**（原 _2 需求 3）：用户决定先看代办总览效果再定，本轮不动。
- 顺带确认：_2 尾部需求 1「完成标记」已在 _3 落地（`TodoEntity.completedAt` + `TodoRow` 完成按钮），非本轮工作。

实现落点（编译+单测均过）：`TodoDao.observeCompleted/clearCompleted`；`TodoRepository.undoComplete/clearCompleted/observeCompleted`；`CalendarViewModel.completedTodos + undoCompleteTodo/clearCompletedTodos`；`CalendarScreen.TodoOverviewCard/TodoOverviewRow`；`TodoNotificationXStrategy` 由 private 改 internal 供总览复用。

状态：**v2.8.2 已提交收尾**（2026-11-11，`3508ee1`，tag `v2.8.2-todo-overview`，版本号保持 2.8.1/21 未改）。真机验收全过。**形态经用户二次调整**：不做成两张独立卡片，而是合并为单个「总览」卡片，内分**日程（今天/未来/历史）/ 截止（待完成/已完成带勾选）/ 提醒（待确认/今天/未来/历史/已停用）/ 代办（待完成/已完成+撤销/清空）**四段，360dp 内滚动；「通用提醒」文案改回「提醒」。下一步：备份真机演练 → 阶段 6。完成后 /compact。

Links: [[focusreminder-revived]], [[phase-10-todos-quiet-hours]], [[design-grilling-workflow]], [[android-build-environment]].
