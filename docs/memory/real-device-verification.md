---
name: real-device-verification
description: OPPO PLJ110 Android 16 real-device upgrade — v2.0.0 overlay installed, 3 v1 rules migrated, legacy alarm cleared; UI unlock/notification test pending.
metadata:
  node_type: memory
  type: project
  originSessionId: session_24b2cfee285af22ef8cc70da258a43b9
---

As of 2026-10-31, the real phone is connected and the v2 build was overlay-installed.

**Device**
- OPPO PLJ110, Android 16 (SDK 36), adb serial `3B163300JX500000`.
- v1 was debug build (versionCode 1, targetSdk 34), `run-as` worked.

**Backup**
- Local backup: `build/v1-backup-20261031-211337/`
  - `focusreminder-v1-installed.apk`
  - `shared_prefs.tar` (3 v1 rules)
  - `databases.tar`
  - `focusreminder-v2-phase2.apk`
- Do not commit `build/`; backup is local-only.

**Upgrade result**
- `adb install -r` succeeded; installed versionCode 2 / 2.0.0.
- Migration: `v1Inserted=3`, `v1Duplicates=0`, `v1ParseErrors=0`, raw rules backed up in `focusbook_prefs`.
- Old rules: 哔哩哔哩 (20 min, repeat 5 min), 网易 BUFF (5 min), QQ (10 min, repeat 5 min); `monitor_enabled=true` preserved.
- No v2 crash in current logs. The old 10-30 fatal log shown by `logcat -d` was from v1 `StartupReceiver` (already fixed in v2).
- Legacy v1 `ACTION_MONITOR_ALARM` remained after update; `force-stop` + relaunch cleared it (dumpsys shows `Reason=alarm_cancelled`). Added `FocusBookApplication.cancelLegacyV1Alarm()` and committed as `fix: cancel legacy v1 alarm after upgrade` (not tagged).
- New `ACTION_HEALTH_CHECK` alarm is pending.

**Pending**
- Live notification was not force-triggered on the user's daily phone (existing rules need 5/10/20 min and adding a temporary rule would disturb the setup). Emulator already verified notification/actions.
- Phone UI verified after unlock: `运行中`, heartbeat green 1–3s, `权限已就绪`; 哔哩哔哩/QQ rules visible, third (网易 BUFF) below the fold; migration flags confirm 3 inserted.
- App is left running on the phone with the user's 3 original rules and monitoring enabled.
- Next: Phase 3 bookkeeping core + calendar schema.

**Why:** Document the exact real-device state and backup location for safe resumption.
**How to apply:** Read this before further phone tests; the backup path is the recovery source if anything goes wrong. Links: [[phase-2-checkpoint]], [[v1-installed-from-local-android-studio]].
