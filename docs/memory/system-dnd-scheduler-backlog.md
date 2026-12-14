---
name: system-dnd-scheduler-backlog
description: 系统免打扰定时开关——已记 backlog（2026-11-30），可行性结论在此；后续版本候选（简单每日定时 or 课表联动）
metadata:
  node_type: memory
  type: project
  originSessionId: sess_e108a5bb-3653-487f-91f8-c1f3f24d7b65
---

2026-11-30 用户问「系统能否定时开关免打扰」，拍板**记 backlog 后续做**（不并入 v2.9.14，该版本已 2 节点体量）。

可行性结论（当日调研，后续直接用）：
- 权限：`ACCESS_NOTIFICATION_POLICY`「勿扰使用权」，系统设置页一次性手动授权（`ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS`），不可静默授予。
- 开关：`NotificationManager.setInterruptionFilter(...)`（NONE/PRIORITY/ALARMS/ALL 四档）；`getCurrentInterruptionFilter()` 读状态。
- 定时：复用 exact-alarm 链式模板（同课表联动专注/强提醒），新 requestCode 段。
- 真机验证点：ColorOS Android 16 是否放行第三方切换免扰；用户手动改免扰与定时点的冲突规则需设计。
- 系统自带定时免打扰（ColorOS 声音设置），app 版价值在条件触发：**课表联动（上课自动开/下课自动关）价值最高**，与强提醒闭环（免扰里强提醒卡照弹、TTS 默认不播）。
- 可选方向：专注开启时自动开系统免扰（未与用户讨论过）。

**How to apply:** 后续版本做时先按「简单每日定时 / 课表联动」两种做法 grilling 定稿再动手。关联 [[wakeup-class-reminder-feasibility]]。
