---
name: v2-9-10-today-plan-card
description: C 卡改版「今日安排」v2.9.10（4f25935，code 36）——五类事项混排+LocalSize 动态行数，未装机
metadata:
  node_type: memory
  type: project
  originSessionId: sess_4287d52b-5edf-4366-a368-d365db614f6a
---

v2.9.10（2026-11-19，`4f25935`+校准 `4ae977e`，code 36）：C 卡「今日课表」改版「今日安排」，已实现+单测 9 例+**装机验收通过**（主体；③自动刷新/⑤深浅色剩日常验证）。

- 用户需求：修「只能显示 3 条」（根因=原定稿 MAX_ROWS=3 折叠设计，非渲染 bug；用户卡下方有空白）+ 改名合并五类事项。
- 定稿口径（grilling 一轮四问）：按时间混排+类型标记；日程=今日、截止/作业=今日到期+已过期未完成、提醒=今天的+待确认、代办=全部未完成（无时刻排最前）；点击维持跳课表页。
- **ColorOS 启动器不回报组件实际尺寸**（本版本最大坑）：Glance `LocalSize` 恒=info XML 最小值 250x110dp，4×2 实际放置=310x146dp。按实机校准：行高 ~17.5dp、预留 ~52dp，公式 `((H-52)/17.5).coerceIn(5,12)`，110dp 兜底 5 行铺满当前卡；卡片拉大行数不跟涨（局限已告知用户）。诊断日志 Log.d("WidgetPlan") 保留。
- 新文件 `widget/TodayPlanCardLogic.kt`（纯函数）+ `TodayPlanCardLogicTest` 9 例；`TodayTimetableWidget.kt` 改数据装载（类名/Receiver 名不动，改了覆盖安装桌面卡会消失）；AppContainer 刷新表扩到 10 张。
- 验收清单在 HANDOFF v2.9.10 节；装机后重开 MonitorAccessibilityService。

相关：[[v2-9-9-assignment-module]]（作业口径同源）、[[focusreminder-revived]]。
