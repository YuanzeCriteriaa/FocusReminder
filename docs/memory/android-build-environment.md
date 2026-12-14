---
name: android-build-environment
description: Build env — no java/gradle/adb on PATH; use Android Studio JBR 25 and D:\Sdk; Gradle 9.8.2 wrapper; KSP needs a compatibility flag.
metadata:
  node_type: memory
  type: project
  originSessionId: session_24b2cfee285af22ef8cc70da258a43b9
---

As of 2026-10-31, on this Windows machine Git Bash has no `java`, `gradle`, or `adb` on PATH.

- Java: `D:\Android Studio\jbr` (JDK 25). Set `JAVA_HOME="D:/Android Studio/jbr"`.
- Android SDK: `D:\Sdk`; adb at `D:\Sdk\platform-tools\adb.exe`; platforms 34 and 37.0; build-tools 34.0.0/36.0.0; no cmdline-tools/sdkmanager.
- Emulator AVD: `Medium_Phone_API_37.0`; it boots headless with `-no-window -gpu off`. No physical phone connected as of 2026-10-31.
- The project now has a Gradle 9.8.2 wrapper. Working build: `JAVA_HOME="D:/Android Studio/jbr" ./gradlew assembleDebug`.
- Current stack: AGP 9.4.1, Gradle 9.8.2, AGP built-in Kotlin 2.2.10, Compose BOM 2026.09.00, Room 2.8.5, KSP 2.2.10-2.0.2, compileSdk/targetSdk 37, minSdk 24.
- `android.disallowKotlinSourceSets=false` in `gradle.properties` is required for KSP with AGP 9 built-in Kotlin; revisit on AGP upgrades.
- The old stack (AGP 8.2.2 + Kotlin 1.9.22) cannot build on JDK 25; Kotlin fails parsing `25.0.3`.

**Real device & on-device verification (added 2026-11-09)**
- OPPO phone serial `3B163300JX500000` (emulator-5554 may also be attached — always pass `-s`). Screen 1080x2374; screenshots render ~910 px wide in Read, so tap coords ≈ displayed × 1.187.
- App launcher activity is `ComposeShellActivity` — there is **no** `.MainActivity`; use `monkey -p com.example.focusreminder 1` to launch.
- To confirm a notification fired/cleared, `dumpsys notification` zen log only retains ~12 h — use `logcat -d -b events -t 'MM-DD HH:MM:SS.000'` and grep `notification_enqueue|notification_clicked|notification_canceled` for the app package; AUTO_CANCEL shows in the enqueue flags. `dumpsys alarm` shows registered alarms with `origWhen`/window.
- **Never send `input tap` blind**: check `dumpsys window | grep mCurrentFocus` first — the user may be actively using the phone (blind taps once landed in their QQ chat). Read-only dumpsys/logcat checks are always safe.
- Test todos have used titles DelTest / PointTest / TestTodo2 / TestTodo3; DelTest (19:45 point) still on device as of 2026-11-09 evening.

**API inspection technique (added 2026-11-14)**
- javap is at `D:\Android Studio\jbr\bin\javap` (Git Bash: `"/d/Android Studio/jbr/bin/javap"`); no java/javap anywhere on PATH.
- To inspect an AAR's real API (e.g. confirmed Glance 1.2.0 `actionSendBroadcast(Intent)` passes the Intent as-is into `PendingIntent.getBroadcast`, and that its `goAsync` extension is internal): unzip `classes.jar` from the AAR under `~/.gradle/caches/modules-2/files-2.1/androidx.glance/...`, then `javap -c -p -classpath classes.jar <fqcn>`.
- Don't `find / -name javap.exe` from Git Bash — full-disk find times out (>120s). Use the known JBR path.

**On-device DB inspection (added 2026-11-16, v2.9.8 acceptance)**
- No sqlite3 on the phone (`run-as … sqlite3` fails); `python` on PATH is the WindowsApps stub (exit 49). Working toolchain: pull DB via `adb exec-out` then inspect locally with **`node --experimental-sqlite`** (node 24, built-in `node:sqlite`, DatabaseSync). **Update 2026-11-30: managed `zcode-python` exists** at `/c/Users/admin/.zcode/preinstalled-tools/production/bin/zcode-python` with openpyxl 3.1.5 + sqlite3 — use it for xlsx parsing and DB queries (see [[wechat-bill-reconcile-2026-11]]).
- **`adb shell run-as … cat > file` CORRUPTS binaries** (CRLF translation) → sqlite "database disk image is malformed". Always use **`adb exec-out run-as … cat file > file`** (binary-safe).
- The DB is WAL-mode: recent inserts live in `focusbook.db-wal` until checkpoint. `am force-stop` is SIGKILL and does NOT checkpoint — after force-stop you must pull **both** `focusbook.db` and `focusbook.db-wal` (exec-out) into the same local directory and open them together, or the just-written rows appear missing.
- PRAGMA user_version readable at db-file offset 60 (big-endian u4): `od -A d -t u4 -j 60 -N 4 focusbook.db`; schema/column presence via `grep -a "columnName" focusbook.db`.
