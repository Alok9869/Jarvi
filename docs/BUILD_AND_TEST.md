# Build and test results

## Phase 2 — build-9 (commit 2ecf9ab), GitHub Actions run 50789963677 — passed

APK: https://github.com/Alok9869/Jarvi/releases/tag/build-9

| Check | Result |
|---|---|
| Kotlin compile (debug + release, R8 minified) | ✅ |
| JVM unit tests: intent engine incl. Phase 2 commands, parsing, executor, JSON/XML/Base64/cron tools, ICS, CSV, recurrence, Robolectric Room tests | ✅ 53 tests, 0 failures |
| APK | ✅ `JARVIS.apk` 19.3 MB (debug); release (unsigned, R8) 1.9 MB |
| `aapt2` badging | ✅ `com.jarvis.assistant.debug`, minSdk 26, targetSdk 35 |
| `apksigner verify` / `zipalign -c 4` | ✅ v2 signature with the shared JARVIS debug key (installs as an update over build-4) |
| Permissions | RECORD_AUDIO, POST_NOTIFICATIONS, SCHEDULE_EXACT_ALARM, RECEIVE_BOOT_COMPLETED, VIBRATE, ACCESS_NETWORK_STATE, **INTERNET** (used only by the REST client you run yourself), WAKE_LOCK/FOREGROUND_SERVICE (WorkManager) |
| Emulator (Android 14, API 34, x86_64) install + launch | ✅ no crash |
| Instrumented: Room v1 → v2 migration keeps tasks, transactions, memories | ✅ |
| Instrumented: Phase 2 voice commands (sleep log, DSA item, fuel log, Pomodoro start/stop) | ✅ |
| Instrumented: "Open my developer workspace" → Tools → JSON formatter | ✅ |
| Instrumented: expense recorded and shown in Finance; reminder follow-up | ✅ |
| Screenshots of every section | ✅ attached to the release |

Bugs found by the device tests and fixed in this phase:
- New chat replies could be scrolled out of view while the keyboard was open; the conversation is now bottom-anchored and the orb shrinks while typing.
- A text-to-speech call on cold start is now skipped unless JARVIS is speaking, and commands have a 15-second safety timeout.

Not tested: physical devices, microphone input, notification timing on real hardware, REST calls to real servers.

## Phase 1 — build-4

Passed: 42 unit tests, APK verification, emulator install/launch, 2 instrumented tests.

CI logs, test XML and screenshots for every run are on the `ci-results` branch.
