---
name: v2-9-13-assignment-schedule
description: v2.9.13 作业编辑器也加「安排到日历」（复用 v2.9.12 全套，备注带课程），code 39 已出包待装机。
metadata:
  node_type: memory
  type: project
  originSessionId: sess_1ce35448-4ce6-46a6-a662-fa50e39cd5ca
---

v2.9.13（code 39，2026-11-25）：作业编辑器（assignment/ui/AssignmentEditorDialog.kt）
加「安排到日历」——完全复用 v2.9.12 的 ScheduleToCalendarLogic.beforeInstant +
ScheduleToCalendarDialog，无新纯函数无新单测。

- 差异点：空名拦截文案「请先填写作业名称」（AlertDialog 内联小字）；创建日程
  **备注=课程**（选填）、无分类；新必传参数 onScheduleEvent，CalendarScreen 传
  viewModel::saveEvent。
- 新建作业默认截止明天 23:59 → 默认排明天 22:59–23:59。
- 已提交 `0614096`（feat）+ docs；code 39 装机验收 **7/7 全过**（2026-11-25 下午）：
  ①按钮渲染 ②空名内联拦截 ③新建默认 11-26 22:59-23:59 ④编辑态跨月 12-09
  22:55-23:55 ⑤Toast+备注=课程（VerifyCourse 实锤）⑥共存（日程 1 条+26 号双点）
  ⑦日程可编辑可删。测试数据全清，作业回 13 条原数。
- 验收坑：作业编辑器**编辑态无取消、删除无确认**（代操作别乱点，关闭点外部）；
  AlertDialog 弹键盘顶布局会串框（先收键盘再点下一框）；保存确认看总览计数。
- 待查观察（非本功能引入）：日视图作业段口径与总览不同（11-26 视图显示 12-19/12-26
  作业却无 11-26/11-27 的），下次动日历页顺带查。

相关：[[v2-9-12-schedule-to-calendar]]。
