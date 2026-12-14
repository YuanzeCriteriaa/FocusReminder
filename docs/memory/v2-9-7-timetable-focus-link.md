---
name: v2-9-7-timetable-focus-link
description: v2.9.7 课表联动专注已实现+单测过（5402715，code 33 未装机未验收）；设计定稿与架构结论；验收清单在 HANDOFF
metadata:
  node_type: memory
  type: project
  originSessionId: sess_1144584b-044b-4632-b2a9-f6abf65867c7
---

**v2.9.7 课表联动专注**（2026-11-14，commit `5402715` tag `v2.9.7-timetable-focus`，code 33 已装机）：按 ICS 课表自动开启/结束「上课模式」专注。**真机验收主体通过（7 项✅），剩 2 项**（课中手开收编、连堂实测）；用户自配了「上课」预设并开着联动；真实课表 8 天内无课，闹钟只剩午夜链，有课自然生效。

**设计定稿（grilling 三轮，全按推荐项）**：有课自动开启；全局上课模式=从现有预设选 1 个；强制覆盖手动会话、下课切回默认不恢复；提前 5 分钟开（0~10 可调）；课中手开收编为上课预设至下课；划掉与手动一致；发轻通知；免打扰互不影响；入口专注页；总开关默认关。

**架构结论（复用要点）**：本 app 专注会话=预设会话（`FocusPresetManager.switchPreset` 规则快照整体替换 + `activeUntil`，`checkExpiry` 2s 轮询兜底切回默认）——接管/划掉一致免费，新增代码只有调度+对账+轻通知。调度仿 C 卡闹钟链（reconcile 幂等 + 午夜兜底 + 8 天滚动窗），`sessionActive` 标记区分课表驱动/手动会话（下课只回收前者）。无 DB 迁移。

**待办**：剩 2 项验收（课中手开收编：窗口内切预设应被强制回上课预设+toast；连堂合并实测——单测已覆盖纯函数层）；之后 [[focusreminder-revived]] 的 B/C 卡验收、v2.9.2 收尾、备份演练两小发现照旧。

Links: [[focusreminder-revived]], [[android-build-environment]], [[design-grilling-workflow]].
