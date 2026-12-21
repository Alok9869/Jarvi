# Build and test results

Build `build-4`, commit `6c333cb`+orb fix, GitHub Actions run 50757417391 — **passed**.
APK: https://github.com/Alok9869/Jarvi/releases/tag/build-4

| Check | Result |
|---|---|
| Kotlin compile (debug + release, R8 minified) | ✅ |
| JVM unit tests (intent engine, parsing, executor, CSV, recurrence) + Robolectric Room tests | ✅ 42 tests, 0 failures |
| APK exists and is non-empty | ✅ `JARVIS.apk`, 18.7 MB (debug); release (unsigned, R8) 1.7 MB |
| `aapt2 dump badging` | ✅ package `com.jarvis.assistant.debug`, minSdk 26, targetSdk 35 |
| `apksigner verify` | ✅ v2 signature, shared JARVIS debug key |
| `zipalign -c 4` | ✅ |
| Permissions | RECORD_AUDIO, POST_NOTIFICATIONS, SCHEDULE_EXACT_ALARM, RECEIVE_BOOT_COMPLETED, VIBRATE, ACCESS_NETWORK_STATE (+ WAKE_LOCK, FOREGROUND_SERVICE added by WorkManager). No INTERNET. |
| Emulator install (Android 14, API 34, x86_64, Pixel 6 profile) | ✅ |
| Launch, no crash | ✅ |
| Instrumented tests: typed expense → reply → visible in Finance; reminder without time → follow-up time → scheduled | ✅ 2/2 |
| Screenshots of every tab | ✅ attached to the release |
| Android Lint | Advisory only; lint crashes on test sources (known lint/K2 issue), test sources excluded |

Not tested: physical devices, microphone input (the CI emulator has no mic), notification delivery timing, OEM battery managers.

CI logs, test XML and screenshots for every run are written to the `ci-results` branch.
