---
name: phase-5-checkpoint
description: FocusReminder v2 Phase 5 stopped 2026-11-01 at 5fef27b/tag phase-5-checkpoint; backup/settings/notification drafts/OCR done and emulator-verified; next install latest on real phone and finish polish.
metadata:
  node_type: memory
  type: project
  originSessionId: session_24b2cfee285af22ef8cc70da258a43b9
---

As of 2026-11-01, work stopped on user request at **5fef27b**, tag **phase-5-checkpoint**. Previous: `phase-4-import-checkpoint` (`e0cc971`).

**Implemented in Phase 5**
- Room v6 adds `notification_rule` and `payment_draft` (`MIGRATION_5_6`).
- Backup: `BackupRepository` exports JSON (schemaVersion 1) + UTF-8-BOM transaction CSV + combined ZIP; JSON restore replaces focus rules/stats, bookkeeping accounts/categories/transactions/budgets/import batches, calendar categories/events/tasks/reminders/completion logs, then refreshes rule cache and reschedules calendar alarms. Settings page exposes one-tap ZIP, JSON-only, CSV-only, JSON restore with confirmation; permissions status; diagnostics counts/test notification/test draft; privacy/about.
- Notification listener: `PaymentNotificationListenerService` filters `com.tencent.mm` / `com.eg.android.AlipayGphone`; built-in rules for WeChat/Alipay payment/refund/income and Campus Services spend; amount/merchant/type parsing; 2-minute dedup key; 10-minute in-memory notification-key dedup; drafts stored in Room; `book_draft` notification with ignore action; bookkeeping draft banner + review dialog (confirm/ignore/all); confirm inserts source=NOTIFY with same-amount+merchant+24h dedup; raw text cleanup after 24h; app-level capture switch (default off); custom rule CRUD editor (package/sender/body/amount regex/merchant regex/type/account/category/priority/enabled).
- OCR: ML Kit bundled Chinese OCR (`com.google.mlkit:text-recognition-chinese:16.0.1`); explicitly removed merged INTERNET permission via manifest `tools:node="remove"`; photo picker, thumbnail, editable result, campus-card parser (amount/merchant/serial/time/type/category), save as source=OCR with `OCR:<serial>` dedup and import batch for undo; parser handles full date+time split by OCR.
- Unit tests: `BillParserTest` (5) + prior 7 + `CampusCardOcrParserTest` (3) = 15 passing.

**Emulator verification (2026-11-01)**
- Backup: JSON export 10.7 KB schema 1; deleted October transactions then restored JSON → 2 transactions/rules/event/task restored, refund link intact; CSV has BOM and correct Chinese; ZIP contains `focusbook-backup.json` + `账单流水.csv`.
- Settings shows permission statuses; test notification/draft buttons.
- Notification draft: test draft parsed 测试商户 / ¥12.34 / 微信 / 支出; confirm created NOTIFY transaction; two rapid test drafts deduped to 1; listener access granted via `cmd notification allow_listener` and present in enabled listeners. Real WeChat/Alipay notification not captured (CLI cannot spoof package).
- OCR: synthetic campus-card PNG (`campus_test.png`, 2026-10-25 12:40:53, ¥17.00, serial 22399731) recognized; initial bug lost time (00:00:00) fixed by combining date+time; save created OCR transaction 1700 cents with batch 5; repeat save deduped (still 1 OCR row/batch).
- Custom rule TestRule created via UI (id 8, builtIn=0, priority 100) in emulator DB.

**Draft editing (2026-11-01, v2.1.0)**
- DB v7 adds `payment_draft.note` and `edited` (`MIGRATION_6_7`); versionCode 3 / versionName 2.1.0.
- Draft cards now have 编辑; editor supports type (支出/收入/退款), amount, merchant, time, account, category, note; raw notification text read-only.
- Two save paths: 保存草稿 (marks 已修改, stays pending) and 保存并记账; confirm uses edited values and edited note.
- 全部确认 skips edited drafts and reports “已确认 N 笔，跳过 M 笔已修改草稿”.
- Emulator verified: v6→v7 migration; edited draft id2 to 15.00/TestMerchantEdit/餐饮, saved draft showed 已修改; bulk confirm skipped it; then 保存并记账 created NOTIFY transaction 1500 with edited merchant/category; DB version 7.
- Build + 15 unit tests pass. Commit **b569270**, tag **v2.1.0-draft-edit**.

**Recorded transaction editing + calendar layout (2026-11-01, v2.1.1)**
- Recorded transactions: tapping a row (outside selection mode) opens a prefilled 编辑流水 dialog; type/amount/category/account/time/merchant/note editable; preserves source/dedupKey/importBatch/refund link (link cleared only if type changes away from INCOME).
- Calendar: default shows only the selected week (single row), with 展开/收起 toggle; expanded month uses compact 38dp cells instead of square cells; agenda visible in both modes.
- VersionCode 4 / versionName 2.1.1; docs updated. Emulator verified editing a NOTIFY transaction to 20.00/TxEdited/交通 (dedupKey/source preserved) and calendar compact/expanded screenshots. Commit **d6a644b**, tag **v2.1.1-edit-calendar**.

**Current environment**
- Real phone is connected again and now has **v2.1.1 / versionCode 4 / DB v7** installed. Pre-v7 backup at `build/phone-backup-20261101-2056/` (DB v6 + prefs).
- Migration v6→v7 succeeded with no crash. Data preserved: 3 focus rules, 5 accounts, 18 categories, 1 budget, 7 notification rules, 4 calendar categories, 5 payment drafts (all CONFIRMED), and **5 transactions**: user manual 淘宝闪购 ¥25 (午饭 咖喱蛋包饭) + four real NOTIFY transactions (WeChat ¥22.90/¥3/¥43, Alipay ¥3). Calendar has event 去看鼻炎 and task 买电池. Do not delete any of this.
- Real-device notification listener is therefore PROVEN working for WeChat/Alipay payment notifications; five drafts were generated/confirmed.
- Phone calendar layout could not be screenshotted because OEM accessibility settings overlaid the app; emulator screenshots verified collapsed/expanded layout. Avoid further phone UI automation.
- Emulator has test data (edited/confirmed drafts, edited NOTIFY transaction, OCR transaction, TestRule) and exported backups.

**Next steps**
1. Real-device OCR with a real campus-card screenshot (parse-only first); avoid changing phone data.
2. Phase 5 tail: ACTION_SEND/VIEW image/bill import, theme dark/dynamic-color switches, diagnostics test OCR/import, custom rule test-parse, backup include notification rules/drafts, stats other-apps folding.

Links: [[phase-4-checkpoint]], [[real-device-verification]], [[calendar-module-decisions]].
