---
name: wakeup-class-reminder-feasibility
description: Wakeup 式「上课提醒大窗格」可行性分析结论（2026-11-30）——可行，三空白点/四复用件/4 个待 grilling 设计点；代码摸底结论在此
metadata:
  node_type: memory
  type: project
  originSessionId: sess_a51971c0-25bc-4f35-b43d-712ff5f85c30
---

用户想做 Wakeup 课程表同款「上课提醒大窗格通知」（2026-11-28 提出可行性分析，未拍板实现）。

**结论：可行，约 1~1.5 个版本节点。推荐两步解耦：①触发链路+系统富样式（InboxStyle）→ ②RemoteViews 大窗格替换展示层。**

代码摸底结论（Explore 代理，路径在 `app/src/main/java/com/example/focusreminder/`）：
- **全仓库零 RemoteViews**（仅 BigTextStyle），`res/layout` 为空（纯 Compose）；大窗格需从零写 XML。minSdk 24 恰好覆盖 DecoratedCustomViewStyle（API 24）。
- 课程 = ICS 的 calendar_event（IcsEventEntity），字段只有**名称/教室/起止时间**——无老师、无节次（外部 KejianToIcs 转换器已固化绝对时间）。
- **无「上课前提醒」链路**；最近的是 v2.9.7 联动专注（TimetableFocusScheduler 链式闹钟，固定 REQUEST_CODE 43001，DEFAULT 渠道轻通知弹不出横幅）。
- 可复用：TimetableFocusLogic 纯函数（当前/下一节课判定）、CalendarReminderScheduler exact-alarm 模板、NotificationIds 分段表、EXTRA_ROUTE 跳转。
- 渠道：需新建 HIGH 渠道（渠道名一次定好——v2.9.11 渠道名固化教训）；新 requestCode 段避开 43001。

设计已全部拍板（2026-11-30，grilling 四轮共十六问+TTS），**范围扩大为四类通用「强提醒」**：①课程/日程/待办/提醒各加开关（作业/截止本版不加；ICS 导入默认开其余默认关、再导入按 uid 保留）；②触发=**替换原到点通知**，无提醒时刻的用独立提前量默认 1 分钟（与专注 lead 不合一）；③与 v2.9.7 轻通知=合并成一条；④生命周期=常驻+统一自动撤（日程到结束/待办完成或窗末、间隔型当天 24:00/**提醒按条目自身通知设置**）；⑤文案=按类型默认模板+设置页可自由编辑（占位符 {标题}{教室}{分钟}，可恢复默认，全局非逐条）；⑥颜色=**逐条选色，作用=通知卡底色**（DB 加 strongReminderColor；未选=默认深色磨砂底+红倒计时，选色→背景用该色、文字按亮度自动黑/白对比）；⑦TTS 可设置带默认（总开关默认开+「免打扰时播报」**默认关**+播报内容独立模板可编辑+**走闹钟流**）；⑧免扰=通知**豁免照弹**不顺延（同截止先例）；⑨点卡跳对应页+按钮按类型（课程开专注/待办提醒 ✓ 完成/日程无）；⑩「强提醒总开关」一键全停（条目设置保留）；⑪顺手全 app「代办→待办」（通知渠道名系统固化不动）；⑫外观=标题行按类型映射（课程/日程「时间段+教室」大字、待办/提醒标题大字）+右下角免扰状态/时间段+上课中换文案不变色+缺字段降级。次要默认：多条各弹各卡、连堂下课再弹、开机重排、ICS 变更重排、间隔型每次弹播、过期完成不弹、ColorOS 简化则回退系统样式。
**设计稿已写入 HANDOFF.md v2.9.14 节（两步走+验收清单 17 项）。下一步：新开会话实现（v2.9.14/code 40 预估，约 2 节点工作量），实现时先确认四类实体落表与 DB v16→17。**

ColorOS：支持大窗格（Android 标准能力，Wakeup 本身在 ColorOS 上就这么做）；验收点=智能通知简化/锁屏降级/横幅权限。实况通知/流体云（需 OPPO SDK）不推荐。

**How to apply:** 实现前先按上述 4 点 grilling 定稿，新开会话（一个版本一会话）。关联 [[v2-9-7-timetable-focus-link]]、[[android-build-environment]]。
