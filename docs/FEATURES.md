# Feature checklist

✅ implemented in this build · ◐ partial (see note) · ⏳ planned for a later phase

## Phases 1 and 2

| Area | Feature | Status |
|---|---|---|
| Platform | Native Kotlin + Compose, Material 3 custom theme, Room, Flow, Hilt, MVVM, DataStore, WorkManager, AlarmManager | ✅ |
| Platform | Works offline, data on device, no sign-in, no paid APIs | ✅ |
| Platform | Database v1 → v2 upgrade keeps existing data (Room AutoMigration, tested on emulator) | ✅ |
| Visuals | Black OLED UI, 4 themes, animated 3-D orb with idle/listening/processing/speaking/success/error states | ✅ |
| Visuals | Mic-reactive waves, speech waveform, online/offline chip, intensity slider, low-power mode, pause in background | ✅ |
| Visuals | Haptics, synthesised start-up chime, immersive mode | ✅ |
| Navigation | JARVIS · Center · Schedule · Finance · More (Developer, Knowledge, Lifestyle, Adventure, Automations, Memory, Settings) | ✅ |
| Voice | Push-to-talk, speech-to-text, TTS, typed commands, voice/speed/pitch, history, follow-ups, undo | ✅ |
| Voice | English, Hindi, Kannada | ◐ Recognition/TTS use device language packs; grammar is English plus some Hindi/Kannada keywords |
| Voice | Phase 2 commands: health logs, habits, fuel/odometer, DSA/learning items, Pomodoro, project status, finance summary, UUID | ✅ |
| Voice | Wake word; Vosk / whisper.cpp offline STT | ⏳ |
| AI | Standard mode (deterministic engine) | ✅ |
| AI | Advanced mode: on-device llama.cpp (pinned b13568) via the NDK, CPU-only, best ARM CPU variant picked at runtime | ✅ |
| AI | Import any compatible GGUF (0.5–3B recommended) or download Qwen2.5 0.5B/1.5B, Llama 3.2 1B/3B (SHA-256 verified) | ✅ |
| AI | Model details from the GGUF header (architecture, parameters, quantisation, trained context) and RAM estimate before loading | ✅ |
| AI | Streaming replies with Stop; configurable context length, reply length, temperature, top-p, threads, idle unload | ✅ |
| AI | Conversation context (recent turns kept within the context window) | ✅ |
| AI | Local retrieval: BM25 over your notes and memories, sources listed under each answer | ✅ |
| AI | Model actions only via a validated tool registry (17 tools mapped onto the deterministic intents); no SQL/shell/file/app access | ✅ |
| AI | Free-RAM check, unload on memory pressure, pause on severe thermal status, automatic fallback to Standard mode | ✅ |
| Dashboard | Clock, greeting, agenda, reminders, tasks, expenses vs budgets, savings, notes, focus/Pomodoro, quick actions, habit progress, active projects | ✅ |
| Dashboard | Reorder/hide cards, choose quick actions | ✅ |
| Dashboard | Weather | ⏳ (would need a network weather source) |
| Schedule | Tasks, reminders, priorities, deadlines, recurrence, notifications with Done/Snooze, overdue alerts | ✅ |
| Schedule | List, day, week and month views (recurring items shown on every occurrence) | ✅ |
| Schedule | Subtasks, tags with tag filter | ✅ |
| Schedule | ICS export and import | ✅ |
| Schedule | Focus timer and Pomodoro (4 × 25 min with 5/15 min breaks, automatic) | ✅ |
| Schedule | Reminders restored after reboot, update, time/zone change; permission status with fixes | ✅ |
| Finance | Income/expenses, ₹ with Indian grouping, categories, budgets, savings goals, charts, comparisons, search, CSV import/export | ✅ |
| Finance | Trip expenses linked to trips; fuel/service costs recorded from the motorcycle log | ✅ |
| Finance | Recurring expenses, EMI tracking | ⏳ |
| Developer | Projects with deadlines and milestones | ✅ |
| Developer | Java, Spring Boot, DSA (with difficulty stats), system design and interview trackers, with starter roadmaps | ✅ |
| Developer | Code snippet manager with highlighting and copy | ✅ |
| Developer | JSON format/minify/validate/compare, XML formatter, Base64, UUID, cron explainer with next runs (all offline) | ✅ |
| Developer | REST client: methods, headers, body, formatted response, history with credentials masked | ✅ |
| Developer | GitHub repository and link bookmarks (opened only after confirmation) | ✅ |
| Knowledge | Markdown notes, preview, code highlighting, tags, favourites, search, note links | ✅ |
| Knowledge | Folders, journal, attachments, FTS index | ⏳ |
| Memory | Explicit remember/recall, inspect/edit/export/delete | ✅ |
| Lifestyle | Habits with weekly targets, 7-day grid and streaks | ✅ |
| Lifestyle | Workout, sleep, blood glucose, insulin, smoking and health-note logs with charts and trends (records only, no medical advice) | ✅ |
| Adventure | Trips with dates, budget vs spend, auto riding checklist, journal with photos | ✅ |
| Adventure | Motorcycle log: fuel, service, repair, odometer; mileage, monthly fuel spend, next-service warnings and reminders | ✅ |
| Adventure | Location-based trip recording | ⏳ |
| Automations | Triggers (daily, weekly, expense added, task completed, deadline approaching), conditions, validated actions | ✅ |
| Automations | Visual builder, 6 templates, enable/disable, test run, execution history, duplicate-run prevention | ✅ |
| Briefings | Morning/evening briefings with habits and study; choose sections; optional notifications | ✅ |
| Privacy | Confirm destructive actions; backup/restore includes all modules; delete all data; excluded from cloud backup | ✅ |
| Privacy | PIN/biometric lock, Keystore encryption, encrypted backups | ⏳ |

## Still to do

App lock (PIN/biometric) with Keystore-backed encryption and encrypted backups; wake word; Vosk/whisper.cpp offline speech; recurring expenses/EMI; GPS trip recording; weather.
