---
name: web-port-handoff-decision
description: 2026-11-14 定向：给外部 AI 的移植交接包改为网页端（账密登录+记账全功能），预留多用户/日历扩展位；专注模块永久不做。
metadata:
  node_type: memory
  type: project
  originSessionId: sess_f17376af-a783-479b-abba-9c8b0b52ed17
---

2026-11-14 用户决定把移植目标从 iOS 改为**网页端**：账密登录 + 记账模块全功能。交付物 `FocusReminder_v2.9.5_Web_Handoff.zip`（源码基线 92a3245 = v2.9.5/code 28），指南为包内 `WEB_PORT_GUIDE.md`。

关键决策（已写死在指南里，后续会话不要推翻）：
- **专注模块永久不做**（无障碍检测+遮罩在网页端无对应语义）；iOS 包（FocusReminder_v2.9.5_iOS_Handoff.zip）是先前中间产物，已被网页包取代。
- **预留扩展三条是验收项**：所有表带 user_id 行级隔离（多用户）；导航模块注册式（后续加日历/待办）；数据入口统一「导入服务层」（后续接自动同步复用查重）。
- 降级项：每日汇总→站内昨日汇总卡；OCR→文本粘贴+预留接口；微信/支付宝捕获→不做，入口收敛待同步服务。
- 建议栈 Next.js+TS+PostgreSQL+Prisma，绿色主题 tokens（primary #2E7D32 系，见 Theme.kt）。

相关：[[v2-9-2-bookkeeping-batch]]（记账功能语义）、[[android-build-environment]]。
