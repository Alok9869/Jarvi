# Architecture

Single-module Android app, MVVM, Hilt DI, Kotlin coroutines/Flow throughout.

```
UI (Compose screens) ──► ViewModels ──► Repositories ──► Room / DataStore
        ▲                    │                 ▲
        │                    ▼                 │
   Orb, voice UI      IntentParser ──► CommandExecutor ──► AssistantBackend (tool registry)
                       (pure Kotlin)      (pure Kotlin)        implemented by AssistantBackendImpl
```

## Packages

| Package | Contents |
|---|---|
| `engine` | **Pure Kotlin, no Android imports.** `IntentParser` (normalisation, keyword/regex matching, follow-up context), `TimeParser` (dates/times/relative times), `AmountParser`/`NumberWords`/`Money` (₹ with Indian grouping), `Categories`, `CommandExecutor` (deterministic replies and calculations), `AssistantBackend` (the validated tool registry). Unit-tested on the JVM. |
| `data.db` | Room entities, DAOs, `JarvisDatabase` (schema exported to `app/schemas`). |
| `data.repo` | Repositories (tasks, finance, notes, memory, chat, focus), `AssistantBackendImpl`, `DataPortability` (CSV import/export, JSON backup/restore, full wipe). |
| `data.prefs` | `SettingsRepository` on DataStore Preferences. |
| `system` | `AlarmScheduler` (exact alarms when permitted, inexact fallback), `AlarmReceiver` (reminder/focus notifications, Done/Snooze actions), `BootReceiver` (restore alarms after reboot, update, time or time-zone change), `BriefingScheduler` + WorkManager workers, notification channels, connectivity and battery-saver status. |
| `voice` | `SpeechController` (Android `SpeechRecognizer`, push-to-talk, offline preferred, RMS level for the orb), `TtsController` (Android TTS, word-boundary ticks for the waveform), `SoundSynth` (start-up chime synthesised at runtime). |
| `tools` | **Pure Kotlin.** JSON parser/formatter/diff, XML formatter, Base64/UUID, cron parser with next-run calculation, ICS export/import, and the HTTP client for the REST tester (credential masking). JVM unit-tested. |
| `system/Automations.kt` | `AutomationEngine`: trigger → condition → action, with a 15-minute WorkManager check, duplicate-run keys, a mutex against overlap, run history, and event hooks via `AppEvents`. |
| `ui` | Theme, the animated `JarvisOrb`, charts, and screens: assistant, Command Center, Schedule (list/day/week/month), Finance, More hub, Developer, Knowledge, Lifestyle, Adventure (+ trip detail), Automations, Memory, Settings. |

## Command flow

1. Speech result or typed text reaches `AssistantViewModel.submit`.
2. `IntentParser.parse(text, context, categories)` returns a typed `AssistantIntent`. Context carries the previous intent, enabling follow-ups ("what about last month?", "and 200 for food", supplying a missing reminder time).
3. `CommandExecutor.execute` calls only the narrow functions on `AssistantBackend` (add reminder, add transaction, spending between dates, etc.). It never builds SQL or touches files. All totals are computed by SQL `SUM` or Kotlin arithmetic on stored values.
4. The reply (text, outcome, details, optional navigation and undo token) is stored in `chat_messages`, spoken by TTS and drives the orb state (success = green pulse, error = red).

The same `AssistantBackend` interface is the intended boundary for the Phase 3 on-device model: model output would be parsed into these typed calls and validated, never executed as free-form code or queries.

## Orb rendering

`JarvisOrb` draws everything on a Compose `Canvas` from a frame clock (`withFrameNanos`): shaded sphere with rotating meridians and a swirl, three counter-rotating dashed rings, up to ~120 projected 3-D particles, listening waves scaled by microphone RMS, and a speech waveform pulsed by TTS word boundaries. The frame loop only runs while the screen is at least `STARTED`, so it stops in the background. Low-power mode (manual, or automatic with Battery Saver) removes particles and extra rings; the intensity slider scales particle count.

## Scheduling

- Reminders and task due times: `AlarmManager.setExactAndAllowWhileIdle` when exact alarms are allowed, otherwise `setAndAllowWhileIdle` (Android may delay these). Settings shows which applies.
- Recurring reminders roll forward after they fire; completing a recurring task stores a completed copy and advances the original.
- Briefing notifications and the overdue check use WorkManager and are explicitly approximate.
- On boot/update/time change, `BootReceiver` reschedules every future notifiable item and the focus timer.

## Privacy

- `INTERNET` is used only by the REST client on Send; `ACCESS_NETWORK_STATE` drives the status chip. No analytics or background network calls.
- `allowBackup=false` and data-extraction rules exclude all app data from cloud backup and device transfer.
- Microphone is used only between tapping the mic and the end of the utterance.
- Memories are stored only on explicit request and can be inspected, edited, exported or deleted.
- Destructive actions (delete item, clear history, delete memories, restore, wipe all data) require confirmation.

## Database

Room version 2. Schemas are exported to `app/schemas` by the Room Gradle plugin and committed. v1 → v2 is a Room `AutoMigration` (new tables plus nullable/defaulted columns: `tasks.parentId`, `tasks.tags`, `transactions.tripId`), verified by `MigrationTest` on the CI emulator with real v1 data. Backups include every table; Phase 2 tables are dumped generically with their ids so relationships survive a restore.

## Network

The only network code is `tools/ApiClient` (HttpURLConnection), called from the REST client screen when the user presses Send. Header values that look like credentials (Authorization, Cookie, API keys, tokens, secrets) are masked before history is saved, and masked values aren't restored when a request is reloaded.
