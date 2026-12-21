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

## Advanced AI (Phase 3)

```
user text ─► IntentParser ──recognised──► CommandExecutor (unchanged deterministic path)
                 │ Unknown + Advanced mode
                 ▼
          AdvancedAssistant ─► Retriever (BM25 over notes/memories)
                 │            ─► PromptBuilder (system + tools + context + history within n_ctx)
                 ▼
             LlmEngine ── single "jarvis-llm" thread ──► LlamaBridge (JNI) ──► llama.cpp
                 │ streamed tokens
                 ▼
          ToolCallParser ─► ToolRegistry.validate ─► AssistantIntent ─► CommandExecutor
                 │ (no tool)            (invalid → rejected, explained)
                 ▼
             text answer (+ sources, tokens/s)          any failure → Standard-mode reply
```

| Piece | Notes |
|---|---|
| `app/src/main/cpp/jarvis_llm.cpp` | JNI bridge against llama.cpp **b13568** (pinned in CMakeLists). Model load (CPU only, memory-mapped), chat template via `llama_chat_apply_template` (ChatML fallback), tokenise, batched prompt decode, sampler chain (repeat penalty, top-k, top-p, min-p, temperature or greedy), UTF-8-safe token streaming to Kotlin, atomic cancel checked per token and via llama.cpp's abort callback. Strings cross JNI as real UTF-8 (emoji-safe). |
| CMake / packaging | arm64-v8a builds every ggml ARM CPU variant as separate libraries (`GGML_BACKEND_DL` + `GGML_CPU_ALL_VARIANTS`); `ggml_backend_load_all_from_path(nativeLibraryDir)` picks the best one for the phone at runtime. Native libs are extracted (`useLegacyPackaging`) so that lookup works. x86_64 is built for emulator tests only. |
| `ai/Gguf.kt` | Pure-Kotlin GGUF v2/v3 header reader (metadata + tensor shapes, never tensor data) and RAM estimator (weights + f16 KV cache + compute buffers). |
| `ai/ModelManager.kt` | Models live in app-private `files/models`. Import copies a SAF-picked file and validates it; downloads use DownloadManager, then GGUF + pinned SHA-256 verification before the file is usable. |
| `ai/LlmEngine.kt` | One model at a time, all native calls on one thread, mutex-serialised. Refuses to load when the estimate exceeds 90% of free RAM; unloads on `onTrimMemory(RUNNING_CRITICAL+)`/`onLowMemory`; cancels and unloads at thermal status SEVERE (API 29+); unloads after configurable idle time. |
| `ai/Tools.kt` | 17 tools (reminder, task, expense, income, spending, budget, schedule, deadlines, focus, remember, recall, note, search notes, complete task, health log, briefing, open section). Arguments are type- and range-checked; times go through the deterministic `TimeParser`; unknown tools/arguments are rejected. |
| `ai/AdvancedAssistant.kt` | Orchestration; hides tool markup while streaming; emits Answer / Action / Fallback events to `AssistantViewModel`. |

The model is never given SQL, shell, file-system, network or other-app access: the only effect it can have is producing one of the validated intents that the Standard engine already handles.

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
