---
name: p0-reminder-fixes
description: 需求池 P0 两项已修（5029995）：划掉强提醒按族重建+健康检查补发、提醒通知恢复三按钮；待真机验收
metadata:
  node_type: memory
  type: project
  originSessionId: sess_9406782e-f392-4d6f-a71e-2d21d79ed1d9
---

需求池 [[backlog-2026-11-13]] 的 P0-1/P0-2 已于 2026-11-13 修复并提交 `5029995`（HANDOFF 更新 `a8a6d8f`），compileDebugKotlin + 单测通过，**真机验收未做**。

## 关键决策

- **P0-1 划掉恢复**：`StickyRepostReceiver` 的 deleteIntent 只带最小 ID（旧实现塞整个 Notification 进 PendingIntent，TransactionTooLargeException 导致划掉不恢复），receiver 按通知族从 DB/状态重建：通用提醒（查 pending occurrence 重发；MISSED→FINAL 也恢复）、日程/截止（提醒行发出后即删，凭 itemType/itemId 回查实体）、代办（已删/完成/停用不恢复）、专注规则（仅「已提醒未确认」状态，重发不带 grace 倒计时文案）、健康（重跑 runCheck）。新签名 `deleteIntent(context, action, notificationId) {}`，requestCode=通知 ID。
- **双保险**：HealthCheckReceiver 60s runCheck 兼职补发不在场的活跃强提醒（pending 提醒 occurrence、未 ack 专注规则、时间点/时间段强代办）；`ComposeShellActivity.isForeground`（onResume/onPause 维护）为真时跳过，避免进 APP 清理后弹回。覆盖不到：日程/截止、重复间隔代办（只靠 deleteIntent）；监控关闭期间健康检查闹钟不跑，补发同样只有 deleteIntent。
- **P0-2 按钮**：ReminderNotification.post 恢复 完成/延后 X 分钟(非 FINAL)/跳过本次（v2.5.0 代码回归），直接复用 ReminderReceiver 一直保留的 ACTION_COMPLETE/SNOOZE/SKIP，receiver 零改动，未新建 ReminderActionReceiver。
- 顺带：HealthCheckReceiver 改 goAsync 协程 + try/catch（消掉体检备选清单的「ReminderReceiver 协程无 ExceptionHandler」一项的同类隐患）。

## 真机验收清单（装新 APK 后）

1. 强提醒通知划掉后立即恢复（通用提醒/日程/截止/代办/专注五族各测一个）；
2. 通知按钮直接 完成/延后/跳过 生效；
3. 进 APP 后通知清掉且不弹回；
4. 专注强提醒划掉恢复、无倒计时文案。

**How to apply:** 验收前先 /compact（新会话读 HANDOFF 顶部 P0 小节即可，勿重读代码）。构建与真机操作见 [[android-build-environment]]（logcat -b events 查通知 enqueue/cancel；勿盲点）。

Links: [[backlog-2026-11-13]], [[v2-8-3-optimizations]].
