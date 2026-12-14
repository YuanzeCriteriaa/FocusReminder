---
name: calendar-module-decisions
description: Calendar module agreed 2026-10-31 — local Room, events+tasks, full views, recurrence exceptions, exact alarms; auto-focus/ICS deferred.
metadata:
  node_type: memory
  type: project
  originSessionId: session_24b2cfee285af22ef8cc70da258a43b9
---

As of 2026-10-31, the user approved adding a third calendar module to FocusBook. These decisions are **not yet written into DESIGN.md/PLAN.md** and no code has been written.

**Product/shape**
- 5 bottom tabs: 专注 / 记账 / 日历 / 统计 / 设置.
- Local Room only, no system CalendarProvider, no `INTERNET`, no cloud sync.
- Shared data layer; calendar schema + 5th tab placeholder should land with bookkeeping, calendar UI delivered one phase later.
- Full scope accepted; rough total project estimate ~55–77 person-days.

**Core**
- Events + deadline tasks; day/week/month/agenda views; search + filters.
- Tasks grouped 逾期/今天/明天/本周/以后/已完成 (collapsed); priority, completion, overdue, category/color/tags.
- Month view: dots + selected-day agenda. Week view default: 7-column time axis, tap a day to open day view (user did not answer the week-view question; this is a best-judgment default, changeable). Day view: custom 24h timeline.
- Events: title, all-day, start/end, location, notes, category, tags, up to 3 reminders.
- Six default categories: 工作/学习/生活/账单/专注/其他.

**Recurrence semantics**
- Daily/weekly/monthly/yearly with interval N; end never/until/count; weekly weekday selection.
- Month-end/leap-day rules skip months without the date (e.g., monthly 31st skips Feb/Apr/Jun/Sep/Nov).
- Event edit/delete asks 「仅本次 / 全部」; single occurrence uses an exception table (SKIP/OVERRIDE); no series splitting, no 「本次及以后」 in v1.
- Recurring task edit/delete affects only the current occurrence; full menu needed: 编辑本次 / 编辑系列 / 跳过本次 / 结束重复.
- Recurring tasks skip missed occurrences automatically; keep a skipped log but hide it from the main list; catch-up cap 100 records.

**Reminders**
- One global `calendar_reminder` channel with sound + vibration; max 3 reminders per item.
- Defaults: events at start + 10 min before; tasks at due + 1 day/1 hour before; all-day events 09:00.
- Exact alarms with inexact fallback; rolling window of next 24h/max 5 alarms; top up on alarm fire, boot, app open, timezone/time change, exact-alarm permission change; missed reminders merged into one notification.
- Snooze action opens a picker: 5/10/15/30/60 min + custom.
- Lock screen shows calendar event titles; money amounts stay hidden.
- Daily summary includes today's remaining + tomorrow's events/tasks; notification uses InboxStyle system expand, in-app sections default collapsed.
- Android limit accepted: force-stopping the app cancels all alarms until reopened.

**Technical choices**
- Month/week UI: `com.kizitonwose.calendar:compose:2.10.1`; day timeline custom.
- Room tables: calendar_event, calendar_task, calendar_reminder, calendar_exception, calendar_completion_log, calendar_tag + joins.
- Global notification/alarm ID allocator across focus/calendar/bookkeeping; search via LIKE + indices; JSON backup includes calendar data and reschedules alarms on import.
- Permissions: `SCHEDULE_EXACT_ALARM`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `VIBRATE`; no `INTERNET`.

**Deferred to v2.1/future**
- Auto-start focus from calendar events; ICS import/export; system calendar sync; full-screen alarm; subtasks/attachments; widgets; calendar stats; 「本次及以后」 series split.
