---
name: v1-installed-from-local-android-studio
description: v1 FocusReminder was installed from this PC's Android Studio, so
  its debug signing key should allow v2 overlay install without losing rules.
metadata:
  node_type: memory
  type: project
  originSessionId: session_24b2cfee285af22ef8cc70da258a43b9
---

As of 2026-10-31, the existing v1 "专注提醒" app was confirmed as installed from Android Studio on this Windows machine. It therefore uses the local debug keystore at `C:\Users\admin\.android\debug.keystore` by default. v2 keeps `applicationId com.example.focusreminder`, and the Phase 0 v2 APK (`versionCode 2`, `versionName 2.0.0`) is signed with that same debug certificate (SHA-256 `f31899ef...ede924`), so a debug-signed v2 APK should overlay-install and preserve v1 rules. The phone was still not connected as of 2026-10-31; before installing, verify the installed APK signature (`pm path` + `apksigner`) and back up v1 SharedPreferences via `run-as` before any uninstall.
