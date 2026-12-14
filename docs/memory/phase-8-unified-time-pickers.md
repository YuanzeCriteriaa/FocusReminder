---
name: phase-8-unified-time-pickers
description: v2.4.x unified time/date pickers (84d7ce1) and v2.4.1 collapsible sessions (2d42fde); phone data intact, UI checked on emulator.
metadata:
  node_type: memory
  type: project
  originSessionId: session_24b2cfee285af22ef8cc70da258a43b9
---

As of 2026-11-03, all date/time and duration inputs are unified in **v2.4.0**, commit **84d7ce1**, tag **v2.4.0-unified-time-pickers**. Previous: `v2.3.5-preset-cross-app` (84c8bee).

**What changed**
- Added `core/ui/TimePickers.kt`: `DateTimePickerField` (system DatePicker → 24-hour minute-precision TimePicker), `DurationPickerField` and `DurationPickerDialog` (hour/minute/second wheels + scene quick chips + optional special values), plus `formatDurationLabel`.
- Duration entries now share the wheel: rule threshold/repeat/grace, transaction editor, OCR draft, notification draft, calendar event/task, preset timed activation, quick pause, overlay grace/countdown. Pause uses quick 30m/1h plus “到明天”; preset timed uses 30m/1h/2h plus “到明天/一直”; overlay uses 30/60/120s and 5/10/15/30/60s quick labels.
- Overlay rest picker stays a service-window wheel (no Activity), but now supports 1–60 minutes with 5/10/20/30/45/60 quick buttons; settings text updated.
- VersionCode 12 / versionName 2.4.0. DESIGN.md and PLAN.md version references updated; DESIGN §4.6 documents the unified picker rules.

**Verification**
- Build + unit tests pass, including new `DurationFormatTest` (16 tests total).
- Emulator verified: pause dialog 30m/1h/到明天; rule threshold 40s→30s; transaction date → 24h time picker; overlay settings grace/countdown fields; preset timed picker with special options; overlay rest picker 1–60m with chips.
- Phone upgraded via `adb install -r`. Pre-upgrade backup: `build/phone-backup-20261103-1112`. Post-upgrade counts identical: 3 focus rules, 9 transactions, 5 accounts, 18 categories, 7 notification rules, 2 events, 4 tasks; DB user_version 8; accessibility and notification listener still enabled.
- Phone was locked for the upgrade, so no phone UI interaction was performed (lock not bypassed). UI acceptance is from the emulator.

**v2.4.1 collapsible sessions (2d42fde, tag v2.4.1-collapsible-sessions)**
- `SessionListCard` in `StatsScreen.kt` now defaults to collapsed and shows a summary (`X 天 · N 条，另有 M 段短会话`); the header has 收起/展开 using `rememberSaveable`.
- VersionCode 13 / versionName 2.4.1; DESIGN §4.7 and docs updated. Build + 16 tests pass; emulator verified collapse/expand with short-only data; phone upgraded with identical counts (3 rules, 1007 segments, 9 transactions, 5 accounts, 18 categories, 7 notification rules, 2 events, 4 tasks; DB v8), accessibility still enabled. Backup: `build/phone-backup-20261103-1123`.

**v2.4.2 Chinese weekday fix (2334619, tag v2.4.2-calendar-weekdays)**
- User screenshot showed Material3 date-picker weekday row as seven identical “星” labels on a Chinese phone.
- Root cause: on affected Android versions, Material3 CalendarModel uses `TextStyle.NARROW_STANDALONE`; the app’s `zh-CN` config/`Locale.forLanguageTag("zh-CN")` returns “星” for every weekday. `Locale.CHINA` also resolved to “星” in the app process. `Locale.TAIWAN` returns 日/一/二/三/四/五/六 (Sunday-first), so `DateTimePickerField` now builds `DatePickerState(locale = Locale.TAIWAN)` for any Chinese configuration and keeps `rememberDatePickerState` behavior otherwise.
- Tried and rejected: platform `android.app.DatePickerDialog` (correct labels/Monday-first, but teal M2 header clashed with the app); forced `zh-TW-u-fw-mon` (Unicode `fw` extension did not preserve 一 in the app).
- Emulator with per-app locale zh-CN verified: header now 日 一 二 三 四 五 六, selected date and two-step time flow work. Build + 16 tests pass. VersionCode 14 / versionName 2.4.2.
- Phone was disconnected before the first install attempt. After reconnect, v2.4.2 was installed successfully (versionCode 14). Backup: `build/phone-backup-20261103-1248`. Post-install data intact: 3 rules, 1043 segments (usage kept accruing), 9 transactions, 5 accounts, 18 categories, 7 notification rules, 2 events, 4 tasks; DB v8; accessibility service and notification listener still enabled. Phone UI not retested after install; emulator verification stands.

Links: [[phase-7-presets-stats]], [[android-build-environment]], [[real-device-verification]].
