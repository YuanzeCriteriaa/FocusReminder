---
name: v2-9-12-schedule-to-calendar
description: v2.9.12 代办/截止编辑弹窗「安排到日历」一键建日程（独立快照+智能默认）已实现出包 code 38，待装机验收。
metadata:
  node_type: memory
  type: project
  originSessionId: sess_1ce35448-4ce6-46a6-a662-fa50e39cd5ca
---

v2.9.12（code 38，2026-11-24）：代办/截止编辑弹窗加「安排到日历」——弹紧凑选择器
（开始/结束，智能默认：锚点前 1h~锚点 / 窗口整段 / 间隔或全天截止→明天 9-10 点），
确认即建一条**独立快照日程**（带标题/备注/分类，无提醒不联动，无 DB 迁移）。

- 新文件 3：`calendar/data/ScheduleToCalendarLogic.kt`（纯函数 3 个，单测 6 例）、
  `calendar/ui/ScheduleToCalendarDialog.kt`、`ScheduleToCalendarLogicTest`。
- 改 3 处：CalendarTaskEditorDialog（按钮+直接 saveEvent+Toast）、TodoEditorDialog
  （新必传参数 `onScheduleEvent`，CalendarScreen 传 `viewModel::saveEvent`）、版本号。
- 关键点：App 无独立详情页（点行=编辑弹窗），入口落在编辑弹窗表单尾；不查 ICS 冲突
  （快速路径设计如此）；截止编辑器 else 分支默认窗口靠 allDay 判断。
- 已提交 `0c85263`（feat）+ `515552f`/docs；code 38 装机验收 **8/8 全过**（2026-11-24，
  方式 A）：①默认17-18+Toast+日视图 ②临近收敛 10:30-11:30 ③全天→明天9-10
  ④三策略默认 ⑤结束<开始→创建 disabled ⑥日程可编辑可删 ⑦日程与原截止共存
  ⑧空标题拦截。测试数据全清。
- 验收坑：keyevent 111 关整个编辑器（收键盘用 4）；DateTimePickerField 值不进
  uiautomator dump（验默认值要截屏）；Material 时间选择「下一步→时钟盘按
  desc 选刻度」可全自动。

相关：[[v2-9-11-task-summary]]、[[android-build-environment]]。
