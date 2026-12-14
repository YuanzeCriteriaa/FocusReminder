---
name: phase-9-reminders-search
description: v2.5.0 persistent reminders, calendar overview/search and focus
  sticky notifications at 0e7b0b8; phone on code 15 with DB v9 and data intact.
metadata:
  node_type: memory
  type: project
  originSessionId: session_24b2cfee285af22ef8cc70da258a43b9
---

As of 2026-11-04, the generic reminder and calendar search release is checkpointed at **0e7b0b8**, tag **v2.5.0-reminders-search**. Previous: `v2.4.2-calendar-weekdays` (2334619).

**What was added**
- New calendar item type 「提醒」 alongside events/tasks. Reminder date modes: single day, date range, or recurrence (daily, weekly weekdays, every N days, every N weeks with multiple weekdays, optional end date).
- Time plans: 1–5 fixed times, interval window (start/end + interval), or display-only (calendar note, no notification). Interval mode does not use the advance offset.
- Per-reminder advance minutes, snooze minutes, max snooze count (-1 unlimited), dismiss mode (sticky vs swipe-as-snooze). Actions: 完成 / 延后 N 分钟 / 跳过本次. After finite snoozes, a dismissible silent final “未确认” notification is posted. A new occurrence supersedes a still-pending old occurrence (old marked MISSED).
- Exact AlarmManager scheduling, one alarm per reminder, persisted `reminder_occurrence` state, reschedule on app launch, boot/package replace, and backup restore. New `reminder_alert` HIGH channel with sound+vibration; new notification ID range 30xxx. Notification tap routes to the calendar date via `CalendarNavigation` + `ShellNavigation` (including onNewIntent).
- Calendar page: search bar (cross-events/tasks/reminders, all dates, type/status/date filters, upcoming-first sorting), collapsible reminder overview grouped 待确认/今天/未来/历史/已停用, month marker, day list statuses, notification/exact-alarm permission banners.
- Focus rules: per-rule `notificationSticky` (default true) + `swipeSnoozeMinutes` (default 10) on DB v9. Sticky notifications use ONGOING; swipe mode uses a deleteIntent and `SessionStore.snoozeUntil` to re-notify later. Strong-mode notifications remain fixed sticky and the rule editor explains this. Old rules and old preset snapshots normalize to sticky/10.

**Database/backup**
- Room v9: `reminder_item`, `reminder_occurrence`; `focus_rule.notificationSticky`, `focus_rule.swipeSnoozeMinutes`. Migration `MIGRATION_8_9` verified on emulator and phone.
- Backup payload includes reminder items/occurrences and the focus rule columns. Old focus-rule JSON missing the new fields is normalized to sticky/10 on import. `FocusPresetState.schemaVersion` upgrades old preset snapshots to sticky/10.

**Verification**
- Build + 25 unit tests pass.
- Emulator v8→v9 migration ran without Room errors. Verified: reminder creation/save, 17:26 notification (ONGOING, high channel, sound/vibration, 3 actions), swipe/delay rescheduled 10 minutes later, repeat notification (#1) rendered, 完成 marked occurrence DONE and removed the alarm, finite-snooze final notification rendered silent/dismissible/no ONGOING and marked MISSED, overview statuses/counts, search all three types and filters, focus strong notification ONGOING.
- Phone upgraded to versionCode 15 / 2.5.0. Data intact: 3 focus rules, 1410 segments, 12 transactions, 5 accounts, 18 categories, 7 notification rules, 2 events, 4 tasks; DB user_version 9; focus rules migrated to sticky=1/10; accessibility and notification listener enabled. Backups: `build/phone-backup-20261104-0143` (latest), `-0141`.
- Phone UI was only launched to confirm no crash; detailed interaction testing was on emulator.

**Known gaps/notes**
- Test reminder inserted directly into emulator SQLite had garbled title bytes from the host CLI; this was test-data encoding only, not an app bug.
- No real medication reminder was created on the phone yet.
- Calendar search currently loads all items in memory (appropriate for local small data); no full-text index.

Links: [[phase-8-unified-time-pickers]], [[android-build-environment]], [[real-device-verification]].
