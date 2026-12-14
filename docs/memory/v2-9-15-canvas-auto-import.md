---
name: v2-9-15-canvas-auto-import
description: v2.9.15 Canvas 作业自动导入装机代验收主体通过（2026-12-06，①②⑧⑨⑩过）；另并入系统返回键 predictive back 修复；剩 5 项用户日常验证
metadata:
  node_type: memory
  type: project
  originSessionId: sess_ab6be1d7-0550-40f9-960f-e0f7430848d1
---

v2.9.15（code 41，2026-12-01 实现）：Canvas 作业自动导入。**2026-12-06 装机代验收主体通过**（code 40→41 覆盖安装，OPPO 真机）：①默认关/旧数据完好、②补导即跑+静默+周期注册+force-stop 自恢复、⑧关开关任务取消、⑨Outlook 页默认收起，全过；剩 ③④⑤⑥⑦（通知点击/勾完成保留/飞行模式 3 轮/夜间 skip/整机重启）留用户日常验证。同批并入：Outlook 日历页月网格默认收起；**系统返回键 predictive back 修复**（Android 16 对 targetSdk 36+ 强制 predictive back → 非专注页返回偶发「缩小→跳专注」，manifest 加 enableOnBackInvokedCallback=false，验收过）。小瑕疵记录在 HANDOFF：开开关当次会话状态行不即时刷（重启后正常）、「上次导入」手动行被自动轮结果覆盖（口径趋同）。

设计三决策（用户拍板）：夜间窗口 23:00–8:00（Worker 内自判短路，PeriodicWork 1h+CONNECTED）；发现新增→高优通知（渠道 `canvas_auto_import` 名「作业自动导入」系统固化，id 90_004）；连续失败 3 次才提醒一次、成功清零。

复用 `CanvasImportManager.import()` 全链路（对账保留完成状态、落库自动刷汇总常驻+闹钟）。启动补导：开着+有密钥+白天+距上次成功≥2h→OneTime 兜底（ColorOS force-stop 后 WorkManager 不调度的对策）。开关在设置页 Canvas 卡，`autoEnabled` 存 prefs `"canvas_import"`（Gson 旧 JSON 兼容），另有「立即测试一轮」按钮走完整 Worker 路径。

相关：[[v2-9-8-canvas-import]]、[[v2-9-9-assignment-module]]、[[android-build-environment]]。
