---
name: phase-10-todos-quiet-hours
description: v2.8.1 committed a14411e/tag v2.8.1-todo-quiet-fixes (local-time quiet hours, todo robustness, wheel interval picker); all device-verified; next = done-todo overview or Phase 6.
metadata:
  node_type: memory
  type: project
  originSessionId: session_current
---

v2.8.1 closed 2026-11-09: commit **a14411e**, tag **v2.8.1-todo-quiet-fixes**, clean tree. OPPO phone runs 2.8.1 (code 21) + wheel interval picker, data intact.

**Fixes**: quiet hours UTC→device local zone (`QuietHours` takes `ZoneId`, Asia/Shanghai regression tests); backup JSON includes `todoItems` (old backups without it don't wipe local todos; restore reschedules); `StartupReceiver` reschedules on boot/package-replace; disabled todos get 已停用 section with 启用 entry, editing them no longer notifies; time-window todos use 42xxx IDs exempt from app-entry cleanup; normal todo notifications AUTO_CANCEL; editor rejects past time-point/ended window; search covers todos; 任务→截止 wording leftovers fixed.

**Added (user request this session)**: delete-todo closes the editor dialog; interval selection as wheel — `core/ui/TimePickers.kt` new `IntervalPickerDialog`/`IntervalPickerField`, `WheelColumn` now `internal`; quick chips (每 1/2/6/12 小时、1/3/7 天) + narrowed wheels (hours ≤48, days ≤30, clamp on unit switch). `TodoEditorDialog` uses `INTERVAL_UNIT_LABELS/MAX_COUNTS/QUICK_OPTIONS` (unit index 0→UNIT_HOUR "HOUR", 1→UNIT_DAY "DAY").

**Device verification evidence**: DelTest @19:45 alarm (`todo.ACTION_FIRE` 19:45:00) posted notification id 41006 channel `todo_normal` flags AUTO_CANCEL at 19:45:13 (13 s OPPO batch delay), user tap 19:46:48 → canceled. Delete-dialog close verified via PointTest editor (PointTest deleted). Verify via `logcat -b events` — zen log rolls after ~1 h (see [[android-build-environment]]). Backup export/restore still not exercised on device.

**Next**
1. Done-todo overview: list completed/pending todos per-item alongside reminder overview + re-layout overview page (old request, see [[focusreminder-revived]]).
2. Phase 6: test matrix, battery/perf, release-signed APK.
3. Session hygiene: new session per stage, /compact at milestones.

Links: [[focusreminder-revived]], [[phase-9-reminders-search]], [[android-build-environment]].
