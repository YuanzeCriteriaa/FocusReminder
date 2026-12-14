---
name: phase-1-checkpoint
description: FocusReminder v2 Phase 1 focus module checkpoint — commit 2aaee67, tag phase-1-checkpoint; build/tests pass, real-device acceptance pending.
metadata:
  node_type: memory
  type: project
  originSessionId: session_24b2cfee285af22ef8cc70da258a43b9
---

As of 2026-10-31, Phase 1 (focus module) is implemented and committed at **2aaee67**, tag **phase-1-checkpoint**. Phase 0 is tag `phase-0`. The working tree is clean.

**Implemented**
- Room `focus_rule` with unique `packageName` + unique `notificationId`; `FocusRuleRepository` with duplicate-package check and ID allocation; v1 SharedPreferences migration with raw backup, duplicate dedupe and parse-error flags.
- Compose focus home + rule editor + in-editor Compose app picker; 5 bottom tabs (专注/记账/日历/统计/设置). Launcher is now `ComposeShellActivity`.
- Detection: notification ID mapping, screen-off guard, stale-session heartbeat repair, quick pause (`pausedUntil`), health-check receiver/scheduler (`monitor_health` after 70s stale heartbeat), boot receiver only restores state.
- Removed `MonitorService`, `MonitorWorker`, `AlarmReceiver`, old v1 `MainActivity`/`AppPickerActivity`/adapters/layouts; removed `QUERY_ALL_PACKAGES` and added `<queries>` LAUNCHER+HOME.
- Build: Gradle 9.8.2, AGP 9.4.1, JDK 25, built-in Kotlin 2.2.10, Compose BOM 2026.09.00, Room 2.8.5, KSP 2.2.10-2.0.2, compileSdk/targetSdk 37, minSdk 24. See [[android-build-environment]].

**Verified on API 37 emulator**
- UI renders with 5 tabs; add rule saved; app picker shows Pixel Launcher label; 20s rule posts a `focus_alert` notification with two actions; quick pause stops ticks; health alert appears after accessibility disabled and clears on reconnect; injected v1 JSON migrated one rule with backup flags.
- Unit tests: 4 tests pass (`RuleJsonTest` ×2, `NotificationIdsTest`, `ToolchainSmokeTest`).

**Pending / next**
- Real device not connected. v1 was installed from this machine's Android Studio (same debug keystore, see [[v1-installed-from-local-android-studio]]). Next: connect phone, `run-as` backup `shared_prefs`, verify installed APK signature, overlay-install `app-debug.apk`, verify old rules + monitoring/notification.
- Next implementation: Phase 2 focus stats, then Phase 3 bookkeeping core + calendar schema/5th-tab placeholder. Calendar decisions are in [[calendar-module-decisions]].

**Known backlog / deviations**
- P1: event-driven ticks on every `TYPE_WINDOW_CONTENT_CHANGED` (observed ~100ms storm), heartbeat writes every tick, `canRetrieveWindowContent=true`, 2s UI ticker, `goHome` silent failure, session residue on rule delete.
- Rule editor uses numeric text fields instead of wheels; app picker is now Compose but old Activity removed.
- Room `exportSchema`/migrations not enabled; DB version 1. `FOREGROUND_SERVICE` permission still merged from WorkManager, though no FGS code.
- `SCHEDULE_EXACT_ALARM` not declared yet (needed by calendar); no `INTERNET`.
- Final emulator smoke after dead-code cleanup was not repeated; build/tests pass.

**Why:** The user asked to stop and resume from this point later.
**How to apply:** Start by reading this file and `git log --oneline`; resume at real-device verification if the phone is connected, otherwise Phase 2. Do not start calendar code before the bookkeeping core/calendar schema phase.
