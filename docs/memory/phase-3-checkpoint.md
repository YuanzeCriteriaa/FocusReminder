---
name: phase-3-checkpoint
description: FocusReminder v2 Phase 3 complete at 016e871/tag phase-3-calendar-checkpoint; bookkeeping management/bulk/onboarding + calendar UI/reminders done; next is Phase 4 import.
metadata:
  node_type: memory
  type: project
  originSessionId: session_24b2cfee285af22ef8cc70da258a43b9
---

As of 2026-10-31, Phase 3 is complete and committed at **016e871**, tag **phase-3-calendar-checkpoint**. Checkpoints: `phase-3-manage-bulk-checkpoint` (`ea04e28`), `phase-3-onboarding-checkpoint` (bookkeeping wizard), `phase-3-search-calendar-checkpoint` (`aa33c2d`), `phase-3-reports-checkpoint` (`712b06b`), `phase-3-core-checkpoint` (`111e02e`).

**Implemented**
- Bookkeeping: accounts/categories management dialog (add/edit/archive/restore, custom account types), bulk long-press selection with select-all, bulk category change (same-kind only, transfers excluded), bulk delete with confirmation.
- First-run bookkeeping wizard: 3 steps (intro, optional monthly total budget, first transaction); completion persisted in `focusbook_prefs` key `bookkeeping_onboarded`; verified it does not reappear after relaunch.
- Calendar data: DAOs for event/task/reminder/category; seeded 4 categories (工作/学习/生活/重要); `CalendarRepository` CRUD, one-shot reminder sync, snooze, reschedule-on-boot.
- Calendar UI: month grid (Monday start, event/task dots, today/selected states), day agenda, new-type chooser, event editor (all-day, start/end, category, reminder offsets 0/5/10/30/60, location, notes, delete), task editor (all-day, due, priority, category, reminder, completion, delete).
- Reminders: AlarmManager exact when permitted, inexact fallback; `calendar_reminder` HIGH channel; notification actions 完成 (tasks) and 稍后 10 分钟; `CalendarReminderReceiver`; StartupReceiver reschedules on BOOT_COMPLETED and MY_PACKAGE_REPLACED; exact-alarm banner in calendar; SCHEDULE_EXACT_ALARM permission added.
- Shell 日历 tab now hosts `CalendarScreen`.

**Verified**
- Emulator: management add account (TestCard) + archive/restore, add income category (TestCat); bulk selection/category change/delete; onboarding steps + budget ¥300 persisted; calendar grid; event CalTest 14:30–15:30 with on-time reminder produced exact RTC_WAKEUP at 14:30:00 (`exactAllowReason=permission`) and posted notification ID 10001 with 稍后 action; task TaskTest due 18:00 HIGH completed via checkbox.
- DB pull: calendar_event/task rows correct, reminder row removed after firing, completion timestamp set.
- Build + 7 unit tests pass.
- Real phone still has earlier v2 build; calendar UI not yet installed/visually verified there (phone unauthorized/locked at this time).

**Pending**
- Calendar recurrence UI, calendar category management, week/day views, date/time pickers (current editors use text fields).
- Phase 4: WeChat/Alipay ZIP/CSV/XLSX import (password, preview, dedup, batch undo, auto-classification), screenshot OCR (ML Kit), notification listener rules, backup JSON/CSV, diagnostics, settings UI.
- Real-device install/verify for calendar/bookkeeping UI.
- Low priority: stats other-apps folding, live real-device focus notification test.

Links: [[phase-2-checkpoint]], [[real-device-verification]], [[calendar-module-decisions]].
