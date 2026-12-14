---
name: widget-cards-plan
description: 桌面小组件批次规划（2026-11-14 定）：4 张卡片全进 Backlog，首张做 A 今日总览卡；技术路线 Glance；实现版本 v2.9.6（后并入 2.9.6(A/B/C/D) 系列）。
metadata:
  node_type: memory
  type: project
  originSessionId: sess_ca9afa67-508f-48c7-9d92-570e21946d65
---

2026-11-14 与用户确认的桌面卡片（AppWidget）规划。**实现版本 = v2.9.6（versionCode 29，build.gradle.kts 已在工作区预留未提交）**；v2.9.5（code 28）= 心跳内存缓存修复，已提交 92a3245 并装机。〔2026-11-14 后续：四张卡并入 2.9.6 一个版本号，按卡字母化 A/B/C/D——原 v2.9.6/7/8/9 → 2.9.6(A/B/C/D)，versionCode 不变。〕设计细节也已写入项目 HANDOFF.md 顶部「v2.9.6 准备」一节，新会话先读 HANDOFF。

- **技术路线**：Glance（androidx.glance，Compose 风格，编译成 RemoteViews），项目目前无任何 AppWidget，纯 Compose（BOM 2026.09）。
- **已确认的交互共识**：卡片点击（PendingIntent）进 App / 发广播执行操作；卡片上不做滑动/缩放/长按等手势，复杂操作进 App 完成。
- **首批 4 张卡片全进 Backlog**：
  - A 今日总览卡（4×2，首张，设计已定 2026-11-14）：上半区固定「总支出/总收入/余额」三列（支出红/收入绿/余额中性加粗）+ 日期头；下半区卡片右上角「日程/待办」切换钮（点击→广播→重绘，选择持久化），日程模式=两条日程(进行中高亮)+剩余节数，待办模式=待办进度条+前两条待办；整卡点击进总览页；主题跟随系统深浅色。效果图：会话可视化目录 widget-overview-card-mockups.html。
  - B 快捷打卡卡（2×2）：常用记账类别按钮 + 开始专注，点击直接入账/启动专注。
  - C 今日课表卡（4×3）：今日课程时间轴、进行中高亮、下一节倒计时；点课程块进详情（复用 v2.9.4 课表数据）。
  - D 专注状态条（4×1）：专注中显示剩余时间（每分钟局部更新），未专注显示开始按钮。
- **实现要点**：Glance + 数据直接读 Room（小组件与应用同进程）；主题用 light-dark 跟随系统。

相关：[[focusreminder-revived]]、[[ics-calendar-v2-9-4-design]]、[[todo-overview-decisions]]
