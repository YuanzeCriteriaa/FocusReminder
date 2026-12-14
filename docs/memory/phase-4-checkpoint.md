---
name: phase-4-checkpoint
description: FocusReminder v2 Phase 4 complete at e0cc971/tag phase-4-import-checkpoint; wechat/alipay ZIP/CSV/XLSX import, dedup, refund match, batch undo verified; next Phase 5 OCR/notification/backup.
metadata:
  node_type: memory
  type: project
  originSessionId: session_24b2cfee285af22ef8cc70da258a43b9
---

As of 2026-10-31, Phase 4 bill import is complete and committed at **e0cc971**, tag **phase-4-import-checkpoint**. Previous: `phase-3-calendar-checkpoint` (`016e871`).

**Implemented**
- Room v5 adds `book_import_batch`; `MIGRATION_4_5`; transaction DAO adds batch delete, dedup-key lookup, on-conflict-ignore insert, refund order/merchant candidate queries, clear-refund-links-on-undo.
- `BillFileReader`: content-URI copy limit 30 MB, ZIP magic detection, zip4j encrypted ZIP (password prompt, wrong-password errors), XLSX-vs-bill-ZIP detection, old XLS rejection, UTF-8 BOM/GB18030 fallback.
- `CsvParser` RFC4180-ish (quotes/commas/newlines), `XlsxParser` minimal DOM reader (shared strings, inline strings, cell refs, Excel serial dates), `BillParser` header detection by marker/column names, WeChat/Alipay column maps, amount cleaning to cents, status skip, 不计收支 skip, refund detection, full-refund netting, account guess, built-in category keyword rules, stable dedup keys, raw JSON.
- Import UI: header import icon; SAF file picker; password screen; preview (new/duplicate/skipped/invalid counts, expense/income totals, first 20 rows, invalid and skipped samples); confirm; done with batch undo; import history with per-batch undo; progress states.
- Refund matching: by merchant order/external ID then merchant+amount within 90 days; matchStatus MATCHED/PENDING; reports show net expense (`netExpenseCents`, net by category/day) and budget uses net; pending-refund card in bookkeeping report.
- Unit tests: `BillParserTest` covers WeChat quotes/¥, Alipay GBK + full refund skip, amount/time variants, dedup stability, minimal XLSX (12 total unit tests pass).

**Verified on emulator**
- CSV import: 3 new, 1 skipped (不计收支); amounts/categories correct; re-import same file → 3 duplicates; batch undo restores totals.
- Encrypted ZIP: password prompt, wrong password message, correct password preview.
- XLSX: initial bug treated XLSX as bill ZIP; fixed by detecting `[Content_Types].xml`/`xl/`; then 2 rows imported and undone.
- 1200-row CSV: preview ~4.4 s, import ~4.2 s, undo ~4 s (including uiautomator polling); no ANR.
- Refund CSV: original 30 + refund 30 same merchant order → refund `MATCHED`, original id linked; 支出 30 / 收入 30 / 结余 0 / 预算已用 0, report 净支出 0.
- DB v5 migration and batch counts verified.

**Known gaps**
- No ACTION_SEND/ACTION_VIEW share-to-import, no manual encoding switch, no source-file retention for "re-import history", no manual refund linking UI (pending list only), no user-defined classification rules/learning, import batch UI not on real phone yet.

**Next:** Phase 5 — screenshot OCR (ML Kit Chinese bundled), notification listener drafts, JSON/CSV backup + restore, settings/diagnostics polish. Links: [[phase-3-checkpoint]], [[real-device-verification]].
