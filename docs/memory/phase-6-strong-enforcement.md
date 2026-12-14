---
name: phase-6-strong-enforcement
description: Strong focus enforcement checkpoint at 368eb89/tag v2.2.0-strong-overlay-wip; overlay/settings/state machine implemented, preview verified, end-to-end overlay tests and phone v8 install pending.
metadata:
  node_type: memory
  type: project
  originSessionId: session_24b2cfee285af22ef8cc70da258a43b9
---

As of 2026-11-02, strong enforcement is implemented and checkpointed at **757d3fa**, tag **v2.2.0-strong-overlay** (initial WIP was 368eb89). Previous: `v2.1.1-edit-calendar` (`d6a644b`).

**Designed behavior (user-approved via grilling)**
- Strong mode default for all existing rules; per-rule switch back to notification-only.
- Threshold → notification; grace 30/60/120s (default 60); if still in target app → full-screen accessibility overlay; countdown 5–60s (default 15) → auto home.
- Overlay buttons: leave, delay 5 min (one per 30 min), rest wheel 5/10/20/30/45/60 min (pause rule, free use during rest), hidden 2-second long-press emergency 60s. Auto-home/leave resets cumulative; leaving during grace cancels+resets; leaving during overlay = emergency 60s; delay/rest/emergency expiry → notify+grace; overlay sound+vibration; works without notification permission.
- Existing rules default strong; global template + per-rule text overrides; fixed layout. Customizable: background/card/text/button colors (16-color palette), background opacity, countdown seconds, button visibility/text, grace; per-rule title/body/leave/delay/rest text.
- Rest/extension/emergency timers are in-memory only (not persisted across service restart).

**Implemented**
- DB v8: focus_rule adds nullable `interventionMode`, `overlayTitle`, `overlayMessage`, `overlayLeaveText`, `overlayDelayText`, `overlayRestText`; `MIGRATION_7_8`; versionCode 5 / versionName 2.2.0.
- Rule/RuleEntity/repository mapping and RuleEditorDialog strong-mode switch + text overrides.
- `FocusOverlayConfig` + `FocusOverlayConfigStore` (Gson in `focusbook_prefs`) with 16-color palette and REST_MINUTES.
- `FocusOverlayController`: programmatic TYPE_ACCESSIBILITY_OVERLAY view, colors/opacity, title/app/elapsed/body, countdown, leave/delay/rest buttons, rest NumberPicker panel, emergency 2s long-press, vibration + notification sound.
- DetectionHelper rewritten with enforcement state map: notification→grace→overlay; delay/rest/emergency timers; leave/reset handling; sound; strong notification (ongoing, only close action).
- Settings: "强拦截" card + `FocusOverlaySettingsDialog` (grace chips, countdown slider, palette/opacity, text/buttons, feedback, preview overlay button).
- Service wiring; VIBRATE permission.
- Fixes discovered during testing:
  - Periodic ticks used stale lastEventPkg (SystemUI) → now use last non-transient `lastAppPkg`.
  - UsageStats 60s window returns null on long stays → 5-min window + `lastKnownForeground` cache.
  - Ignore accessibility events from own overlay while shown.

**Verified**
- Build and 15 unit tests pass.
- Overlay preview visually verified on emulator; countdown, three buttons and emergency hint render; preview now uses 60s countdown so it can be inspected.
- Real threshold flow: strong notification “迁移测试；60 秒后将全屏强制休息” posted; grace countdown logs; overlay shown and 15s countdown auto-homed (log `遮罩操作：立即离开`, launcher foreground). Actual overlay frame was not captured before auto-home.
- Rest picker: opening pauses countdown (bug fixed), cancel resumes with remaining seconds, start rest logs `遮罩操作：休息 10 分钟` and hides overlay.
- Emergency 2-second long-press logs `遮罩操作：紧急使用 60 秒` and hides overlay.
- Foreground detection fixes validated: periodic ticks keep `com.android.settings` after notification/SystemUI events; 5-min UsageStats window + last-known cache prevents null on long stays.
- Phone: installed v2.2.0/versionCode 5, DB migrated v7→v8 with no crash; data intact (8 transactions, 3 focus rules, 5 accounts, 18 categories, 7 notification rules, 1 event, 4 tasks); accessibility service and monitoring remain enabled. Backup at `build/phone-backup-20261102-1125`.

**Current environment**
- Emulator: v2.2.0 installed, accessibility enabled for testing; test rule `com.android.settings` (20s), strong mode.
- Phone: v2.2.0/DB v8, user data intact; do not delete user entries.
- Pending low-priority verification: real-device actual overlay, delay/rest expiry returning to notify+grace, notification-only mode, per-rule text overrides in real UI.

Links: [[phase-5-checkpoint]], [[real-device-verification]].
