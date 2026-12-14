---
name: v2-9-18-settings-collapse
description: 2026-12-08 设置页分区折叠已提交（823f30c，code
  44）待装机验收；用户定稿默认全收起/带摘要/独立展开；坑：AcceptanceConfigTest 硬编码 versionCode 要随版本同步。
metadata:
  node_type: memory
  type: project
  originSessionId: sess_f11b3b64-6fd9-46f9-aee4-a49824e54dbb
---

2026-12-08 设置页分区折叠 v2.9.18 已提交（823f30c，versionCode 44，DB 仍 v18），单测 129 全过，待装机验收（清单已入 AcceptanceConfig v2.9.18 节：1 AUTO + 6 MANUAL）。

**用户拍板的设计决策**：①每次进入设置页**全收起、不持久化**（rememberSaveable 的 Set，旋转不丢、冷启动全收起）；②收起标题行**带状态摘要**；③**独立展开**非手风琴。

**实现要点**：单文件 `settings/SettingsScreen.kt`——11 个分区统一走 `SettingsCard(title, expanded, onToggle, summary=null)`，头部行可点 + ExpandMore 箭头转 180° + `animateContentSize()`；摘要全部从已有 state 推导（权限 N/5 计数、免扰/每日提醒带时间段、Canvas 按 token、小组件按已选数），纯动作卡无摘要。

**坑**：①强提醒卡的 config remember 从内容 lambda 提到 item 层（收起后内容不重组，摘要仍要读总开关）；②`AcceptanceConfigTest` 硬编码当前 versionCode（43→44），同 [[v2-9-17-bookkeeping-attachments]] 里「测试 dbVersion 要跟 EXPECTED 同步」一类——**每次 bump 版本记得同步这个测试**。

**两轮验收修复（均已装机）**：①热区——`clickable` 必须在 padding **之前**，热区才覆盖整张收起卡（含 20dp 边距）；②波纹——grilling 拍板的限半径 32dp（`ripple(bounded, radius)` + interactionSource 重载）用户真机试用后**否掉已回退**（3a84647），折叠卡头部保持 M3 默认整卡波纹；**结论：此卡波纹勿再改小**。热区与波纹是两回事，分开调。

相关：[[v2-9-16-acceptance-assistant]]（验收走验收助手的定稿流程）。
