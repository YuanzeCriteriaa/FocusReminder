---
name: one-click-acceptance-feasibility
description: 一键验收可行性结论（2026-12-08）：素材八成现成，A/B/C 三层方案，用户本轮只讨论未拍板
metadata:
  node_type: memory
  type: project
  originSessionId: sess_4de84f93-ccc7-40e7-8a01-5c2bbde6365d
---

2026-12-08 讨论「一键验收（点击自动验收、不控制屏幕）」可行性。**后续更新：用户当天拍板 B 档并已实现于 v2.9.19，见 [[v2-9-19-one-click-acceptance]]；C 档（事件埋点表）仍未做。** 原始结论：

**定位口径**：一键 = 机器能判的一键判完 + 机器能演示的一键演完 + 自动出「自动结论+待人工清单」报告。不承诺全 PASS——现有 4 版清单 34 项里 AUTO 仅 6 项（≈18%），纯 UI 项仍全靠人。

**可复用件**（acceptance 模块）：CheckItem 已有 AUTO/MANUAL 标记、collectState() 状态快照（DB/权限/16 渠道/Worker/强提醒链）、runSmoke、buildReport Markdown 导出（剪贴板+SAF）、AcceptancePrefs 持久化。

**三缺口**：① 无行为观测（通知已发出/闹钟已触发/TTS 播过不落库）；② 已排程闹钟查不到（只有查库近似）；③ MANUAL 项无机器可读期望值。

**三层方案**：A 最小版=快照+AUTO+smoke+自动出报告（半天级）；B 推荐=A+安全触发器批跑（强提醒全屏/TTS 默认排除）；C 完全体=B+验收事件表（DB v19+notify 点埋点，行为类可自动判）。

**坑**：状态自检 PASS≠行为验收通过（报告措辞要分列）；渠道惰性创建=提示非 FAIL；触发器批跑需串行+间隔；WorkManager .get(5s) 留 IO 线程。

关联：[[v2-9-16-acceptance-assistant]]（验收流程定稿：每版都走验收助手）。
