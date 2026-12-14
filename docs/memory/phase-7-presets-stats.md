---
name: phase-7-presets-stats
description: v2.3.0 presets + statistics readability checkpoint at 52a1a50; emulator verified, phone install pending reconnect.
metadata:
  node_type: memory
  type: project
  originSessionId: session_24b2cfee285af22ef8cc70da258a43b9
---

As of 2026-11-02, reminder presets and statistics improvements are checkpointed at **52a1a50**, tag **v2.3.0-presets-stats**. Previous: `v2.2.0-strong-overlay` (`757d3fa`).

**Presets**
- Full rule snapshots stored in `focusbook_prefs` (`focus_preset_state` JSON), not a new Room table. Existing canonical focus_rule IDs and notification IDs are preserved by mapping snapshots to rules by packageName, so session counters and stats IDs do not break on switch.
- Default preset initialized from current rules on first use; default cannot be deleted. Full management: create blank, copy active, rename, delete non-default/non-active.
- Switch durations: 一直 / 30 分钟 / 1 小时 / 2 小时 / 到明天; timed preset expiry returns to default. Manual + timed; user chose "保留累计" on switch.
- Each preset has an independent app/rule set; switching enables snapshot rules and disables canonical rules not in the preset.
- Rule edits/deletes/enables update the active preset snapshot. Inactive presets are edited by switching to them.
- Entry: `当前预设` card on Focus page between monitoring status and reminder rules; `PresetSwitchDialog`.
- Timed expiry checked by FocusViewModel polling and by MonitorAccessibilityService every 10s.
- Note: presets are not yet included in JSON backup.

**Statistics**
- Sessions merged per app when gap ≤5 minutes; durations sum active segments; default display only merged sessions ≥3 minutes, with per-day groups and short-session summaries. Days with only short sessions collapsed into one footer line.
- Heatmap kept 7×24; added 0/6/12/18/23 hour labels, low/high legend, peak-cell border, note "仅本地精确会话", and peak summary (weekday/hour/duration).
- Summary now shows 日均 and compares range total to 昨日 (per user choice, all ranges); "较上期" removed.
- Overlay time no longer counts as usage: session is paused/recorded when overlay appears.
- `sessionCount` now counts merged stays instead of raw segments.

**Verification**
- Build + 15 unit tests pass.
- Emulator: default preset created with 1 rule; copied to 新预设; switched with 30 minutes; Focus card showed `新预设 · 限时启用中 · 1 条规则`; edited rule threshold 20s→30s and prefs JSON showed default snapshot 20s / new preset 30s, proving per-preset snapshots and rule sync.
- Stats: 总览 showed 总时长/会话/应用/日均/较昨日; heatmap labels/legend/peak rendered; sessions grouped by date with short-session summaries.
- Phone: installed v2.3.0/versionCode 6 over v2.2.0; DB v8 unchanged and data intact (8 transactions, 3 focus rules, 5 accounts, 18 categories, 7 notification rules, 1 event, 4 tasks). Default preset was created with the 3 existing rules (哔哩哔哩 20m, QQ 20m,网易BUFF 5m), activeUntil=0, active=default. Accessibility service and monitoring remain enabled. Backup before install: `build/phone-backup-20261102-2010`.

**Statistics double-counting fix (v2.3.1, 3ebbbb0, tag v2.3.1-stats-dedup)**
- User saw average 49 hours/day. Root cause: `SessionStore.enter` short-leave continuation set `start = now - accum` and cleared accum; the next pause recorded the entire accumulated time in the new segment, duplicating prior segments each time the user re-entered within the 10-minute grace. Phone had 802 raw segments summing 313h; union of overlapping intervals was only 23.9h (QQ raw 294.7h vs union 21.6h).
- Fixed `SessionStore.enter`: keep accumulated value, set start=now for the new segment; pause now records only the new segment.
- Fixed stats query: `normalizeIntervals` unions overlapping intervals per package, clips to range, splits at local midnight for daily totals, and uses the union for heatmap, app totals, sessions, daily totals, totalMillis. This repairs historical data without deleting rows.
- Added `FocusStatsData.anomaly` when range total > days×24h; summary shows an error line if it still occurs.
- Verified on phone after 2.3.1: total 57h02m over 7 days, average 8h08m/day (was 49h/day), versionCode 7, data intact. Backup before this install: `build/phone-backup-20261102-2020`.
- Note: daily/system backfill can still add legitimate usage on days without local data; the anomaly guard is the final safety net.

**Comparison and chart scale fix (v2.3.2, tag v2.3.2-stats-scale)**
- User questioned “较昨日 +457%”. Verified data: 7-day total 57.05h, yesterday 10.24h; +457% was mathematically 7-day total vs one day, not a valid comparison.
- UI now shows “日均 X” and “昨日 Y” separately, plus “日均较昨日 ±N%”. Phone after 2.3.2: 日均 8h09m, 昨日 10h14m, 日均较昨日 −20%.
- Daily trend chart now has a 0 / half / max vertical scale, gridlines, local-vs-system legend, and note “柱高 = 当日总时长”.
- VersionCode 8 / versionName 2.3.2; backup before install `build/phone-backup-20261102-2030`.

**Clickable exact-time details (v2.3.3, tag v2.3.3-stats-details)**
- Daily bars are tappable; dialog shows exact date, total duration, and source (local/system backfill).
- Heatmap non-zero cells are tappable; dialog shows weekday/hour label (e.g. 周日 13–14 时) and exact accumulated duration with “all Sundays in range” wording.
- Emulator verified both dialogs (daily: 11月2日 5分 system; heatmap: 周日13–14时 2分).
- VersionCode 9 / versionName 2.3.3; phone installed and running 2.3.3.

**Inline details (v2.3.4, tag v2.3.4-stats-inline)**
- User rejected modal dialogs and asked for beside/inline display. Removed both AlertDialogs; selected details now render inline inside the cards.
- Daily chart: tapped bar gets a border and a line under the chart: “已选 11月2日：5 分 · 系统回填”.
- Heatmap: tapped cell gets a 2dp border and a line under the peak summary: “已选：周日 13–14 时 · 累计 2 分（范围内所有该时段）”.
- Emulator verified both inline lines, no dialog.
- VersionCode 10 / versionName 2.3.4; phone installed and running 2.3.4.

**Cross-preset same-app fix (v2.3.5, tag v2.3.5-preset-cross-app)**
- Bug: adding an app that already existed in another preset was rejected as DuplicatePackage because canonical focus_rule is globally unique by packageName, even though the app was absent from the active preset.
- FocusViewModel.saveRule now handles DuplicatePackage: if the app is not in the active preset, it reuses the existing canonical rule id/notificationId/syncId, saves the new settings to the canonical rule, and adds the snapshot to the active preset. If it is already in the active preset, it still asks the user to edit.
- Emulator verified: same Settings app now exists in 默认 20s, 新预设 30s, BlankTest 40s, all from the same canonical rule id; snapshots in prefs are independent.
- VersionCode 11 / versionName 2.3.5; phone installed. Phone presets: 默认 3 rules, 上课 0 rules, active=上课.

Links: [[phase-6-strong-enforcement]], [[phase-5-checkpoint]].
