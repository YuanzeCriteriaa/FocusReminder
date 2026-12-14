---
name: v2-9-8-canvas-import
description: v2.9.8 课程作业导入（Canvas API→待办）真机验收 4/8 过后被 v2.9.9 独立作业模块取代；App 首次联网
metadata:
  node_type: memory
  type: project
  originSessionId: sess_e0b74fa3-16d0-4618-ad98-9a1bd1c8e78b
---

> **2026-11-16 更新**：装机验收中途用户改设计——作业升级为独立模块（见
> [[v2-9-9-assignment-module]]，提交 `336c76c`）。剩余验收项（勾选保留/NORMAL
> 开关/恢复备份）并入 2.9.9；MIGRATION_14_15 已把这 7 条 canvas 代办迁入
> assignment 表。本条 Canvas API 调研与联网决策仍有效。

v2.9.8「课程作业导入」（2026-11-16）：从西湖大学 Canvas LMS（canvas.westlake.edu.cn，Bearer Token 于网页端生成）手动导入未截止作业为代办（TIME_POINT+强提醒），按 `externalKey="canvas:<id>"` 对账、保留完成状态。提交 `66dc3f3`（14 文件 +671 行）；无关文件（Web_Handoff.zip/web-icon/.zcode/plans）未纳入。

**真机验收（方式 A：用户点 UI，我 dumpsys/logcat/拉库核对）——4/8 过：**
- ✅ 覆盖安装 2.9.8/code 34 启动不崩；DB v13→14 迁移实锤（user_version=14，todo 含 externalKey 列）
- ✅ 错 token →「导入失败：API 密钥无效或已过期（401）」
- ✅ 飞行模式 →「网络请求失败（获取课程列表）」
- ✅ 真实 token 导入：7 作业（新增 7·更新 0），DB 实锤 7 条 STRONG/TIME_POINT、externalKey=canvas:82xx，课程名（大学化学实验Ⅰ/生物学导论等）在 notes；**7 条精确闹钟 origWhen 与截止时刻一一对应**（dumpsys alarm）。最早 11-18 23:59 自然实测强提醒。
- 进行中：勾选「Presentation slides」完成→再导入（预期 新增 0·更新 7，completedAt 保留）
- 待测：强提醒开关切 NORMAL；恢复旧备份不崩

关键决策：
- **App 首次联网**：用户确认打破完全离线——恢复 INTERNET 权限+OkHttp 4.12.0，仅手动导入时联网，无后台同步；「隐私与关于」文案已改。
- DB v13→14：todo 表加可空 `externalKey`。
- 相关：[[v2-9-7-timetable-focus-link]]（前一个版本）、[[android-build-environment]]（拉库验库技巧）、[[web-port-handoff-decision]]。
