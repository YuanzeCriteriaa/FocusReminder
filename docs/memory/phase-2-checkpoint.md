---
name: phase-2-checkpoint
description: FocusReminder v2 Phase 2 focus stats checkpoint — commit 6d92214, tag phase-2-checkpoint; Room v2, backfill, stats UI, tests pass.
metadata:
  node_type: memory
  type: project
  originSessionId: session_24b2cfee285af22ef8cc70da258a43b9
---

As of 2026-10-31, Phase 2 (focus stats) is implemented and committed at **6d92214**, tag **phase-2-checkpoint**. Phases: `phase-0`, `phase-1-checkpoint`, `phase-2-checkpoint`. Working tree clean.

**Implemented**
- Room v2: `focus_segment`, `focus_daily_usage`, `focus_monthly_agg`; `MIGRATION_1_2` creates tables/indices.
- `FocusStatsRepository`: local segment recording, UsageStats backfill for rule packages, local-over-system daily merge, per-app ranking, heatmap, sessions, 1-year detail + monthly aggregation cleanup.
- Detection integration: `DetectionHelper` records segments on pause/reset/quick-pause/stop; service writes them via app scope.
- Stats UI: 5th tab `统计`; module chips 专注/记账; ranges 7天/30天/本月; total/session/app summary; previous-period comparison; daily bar trend; app ranking; weekday×hour heatmap; session list; system-record note; bookkeeping placeholder.
- Unit tests: 7 pass (RuleJson ×2, NotificationIds, StatsRange ×3, ToolchainSmoke).

**Verified on API 37 emulator**
- Room 1→2 migration retained the migrated `设置` rule.
- A 12s Settings stay generated one LOCAL segment; stats showed 12s, 1 session, 设置 ranking, Saturday 12:00 heat cell, session detail.
- Backfill logs: `stats=293 matched=1`; daily row inserted. Local data wins over system for the same date/app.

**Deviations / known gaps**
- Stats currently covers rule packages only; the agreed “其他应用折叠” is not implemented yet.
- Maintenance (`maintain()`) runs on stats refresh, not a WorkManager daily job.
- System-only visualization wasn't exercised with a non-rule app; backfill path is confirmed by logs.
- AckReceiver resets timing without recording the final segment (undercount on manual ack).
- Existing P1 backlog remains (event storm, heartbeat write frequency, etc.).

**Next**
- Real-device acceptance if phone connected (backup v1 prefs, signature, overlay install).
- Phase 3: bookkeeping core + calendar schema/5th-tab placeholder; calendar decisions in [[calendar-module-decisions]].
- Links: [[phase-1-checkpoint]], [[android-build-environment]].

**Why:** The user asked to continue from checkpoints.
**How to apply:** Resume from `phase-2-checkpoint`; run `git log --oneline`, read this file, then continue with Phase 3 or device verification.
