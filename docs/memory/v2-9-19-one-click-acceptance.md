---
name: v2-9-19-one-click-acceptance
description: 2026-12-08 v2.9.19 一键验收（B 档）+ 验收清单折叠已实现，单测 130 全过，待装机验收；热区仅箭头与设置页整卡热区是有意差异
metadata:
  node_type: memory
  type: project
  originSessionId: sess_4de84f93-ccc7-40e7-8a01-5c2bbde6365d
---

v2.9.19（code 45）已实现**已提交已装机、待验收**（2026-12-08）：一键验收 B 档 + 验收清单折叠。提交 `124cdb3`（主体）+ `5b83357`（手动触发器区整区移除，用户拍板——安全触发器由一键替代，runTrigger/runTriggerJob/finishTrigger 删除，强提醒试弹/TTS 无手动入口，链路由 CHECK_NEXT_STRONG+smoke 验证；报告「触发器上次结果」节保留）。

- **一键验收**：`runOneClickAcceptance()` = 快照 + smoke + 6 个安全触发器串行（各隔 1s）+ 报告自动进剪贴板 + 汇总存 Prefs（oneclick_at/oneclick_summary）。安全集 = `TriggerDef.oneClickSafe` 标记（strong_demo/strong_tts 排除，单测断言）。
- **触发器重构**：when 体抽成 `triggerBody(id)`，手动/一键共用；canvas_run_once 统一走 runTriggerJob。
- **分区折叠**：默认仅最新版展开、不持久化、**热区仅箭头**（与 SettingsCard 整卡热区 v2.9.18 定稿是有意差异，勿混用）；条目 `if (expanded) items(...)` 条件发射。
- **勾后收起**：`beginSession()` 开弹窗快照进 `UiState.initiallyDone`，会话内打勾不收、重进才收成单行（✓+标题 alpha 0.55，点行反勾）。
- **验收**：单测 130 全过、assembleDebug 通过；装机后用一键验收自举验收本版（清单 v45 节：1 AUTO + 6 MANUAL，含「手动区已移除」项）。坑同前：AcceptanceConfigTest 硬编码 versionCode 已同步 45。
- 可行性三档结论与 C 档（事件埋点表）未做部分见 [[one-click-acceptance-feasibility]]；验收流程定稿见 [[v2-9-16-acceptance-assistant]]。
