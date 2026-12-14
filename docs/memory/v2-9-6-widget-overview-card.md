---
name: v2-9-6-widget-overview-card
description: 今日总览卡已整体删除（71a7d9c，用户决定不要此卡）；ColorOS 桌面「慢一拍」懒应用教训保留，B/C/D 卡设计必须规避
metadata:
  node_type: memory
  type: project
  originSessionId: sess_35e5604f-3bd5-4ea6-ae5a-6b510a6dd42c
---

桌面小组件「今日总览卡」（Glance 1.2.0，4×2）经历完整开发→深排查→收尾后，**2026-11-14 用户决定删除**（71a7d9c）：widget/ 全部源码、provider XML、Manifest 四组件、Trampoline 主题、strings、AppContainer.registerWidgetRefresh、0 点闹钟排程挂钩全部移除；Glance 依赖留在 build.gradle.kts（无害）。Git 历史可找回。后续会话转 B 快捷打卡卡 / C 今日课表卡 / D 专注状态条（见 [[widget-cards-plan]]）。

**Why:** 数据链路做到 100% 可靠（30+ 连击 receiver 全部 5-30ms、推送全部 handleNotifyUpdateAppWidget 成功），但撞上 **ColorOS 桌面懒应用**系统级限制：widget 画进快照纹理，RemoteViews 更新只落离屏视图（`AppWidgetHostView inflateAsync` 都执行），可见画面等**下次触摸**才用上一次的内容重截——「慢一拍」（用户自记时序实锤：无反应→同按钮再点→成功，交替循环）。8 种 APP 端手段全无效（options 原样回发/MIN_WIDTH±1 抖动/null 复位（ROM NPE：setOriginalDensity null）/加载布局复位（更糟：桌面把加载圈画上去，已回滚）/1.5s 补推（被 inflateAsync 的 CancellationSignal 掐）/重加 widget/移第一屏/重启）。框架依据：framework.jar 反汇编 AppWidgetHostView.inflateAsync（/tmp/fw_dis.txt）。用户最终不接受慢一拍体验，弃卡。

**How to apply:**
- **B/C/D 卡强制设计约束（HANDOFF「总览卡项目收尾」节完整版）**：①交互反馈不能依赖 RemoteViews 重绘（B 卡打卡按钮变✓必然慢一拍）——点击后反馈走通知/APP 内，卡片只做状态展示+跳转入口；②命中区 ≥48×28dp，小热区脱靶会误触整卡点击（实锤被当成「没反应」）；③自定义 receiver+INCLUDE_STOPPED_PACKAGES 是可靠冷进程触达（actionRunCallback 会丢）；④provideGlance 全程持 Mutex；⑤0 点刷新用精确闹钟（WidgetMidnightRefresher 模式，代码在 Git 历史 737a9c0 可找回）。
- **要主动提醒用户测深色模式**（用户明确要求，尚未测）。
- Glance 坑：`androidx.glance.appwidget.goAsync` 是 internal——用原生 `goAsync()`（PendingResult）+ 自管协程 finally 里 finish()；Glance API 查 AAR 反编译（见 [[android-build-environment]]）；库资源 R 类要用 `androidx.glance.appwidget.R.layout.*`（非传递 R）。
- 调试：`uiautomator dump` 拿 `glance_view_id_*` bounds；AppWidgetManager 推送日志在 **system 缓冲区**（`logcat -b system`）；widget 排查看 `dumpsys appwidget`（id/host.callbacks/zombie/views_bitmap_memory）；`Log.d("WidgetOverview")` 有 load/receiver done+latency 日志；`//sdcard/` 双斜杠防 Git Bash 路径转换。
- 实测怪癖：①NotificationListenerService 重绑使 force-stop 后进程 ~0.2s 拉活、stopped 秒清；②重启后桌面 host callbacks 有 ~2min 空窗（「widget is not ready」全扣）；③force-stop 后 5s 内点胶囊撞重渲染会点到整卡；④`am broadcast` 直发未导出 receiver 被 Permission Denial（uid 2000）；⑤BootPressureHolder/`setDeferPolicy defer:true` 会扣广播数秒。
- 装机副作用：每次 `adb install -r` 停 MonitorAccessibilityService，装机后提醒用户手动重开。
