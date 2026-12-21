# Feature checklist

✅ implemented in this build · ◐ partial (see note) · ⏳ planned for a later phase

## Core (Phase 1)

| Area | Feature | Status |
|---|---|---|
| Platform | Native Kotlin + Compose, Material 3 custom theme, Room, Flow, Hilt, MVVM, DataStore, WorkManager, AlarmManager | ✅ |
| Platform | Works offline, data on device, no sign-in, no paid APIs, no INTERNET permission | ✅ |
| Visuals | Black OLED background, blue/cyan/violet accents, 4 selectable themes | ✅ |
| Visuals | Animated 3-D orb, rotating rings, particles; idle/listening/processing/speaking/success/error states | ✅ |
| Visuals | Listening waves follow microphone level; speaking waveform pulses on TTS word boundaries | ✅ |
| Visuals | Online/offline status chip | ✅ |
| Visuals | Animation intensity slider, low-power mode, auto low-power with Battery Saver, pause in background | ✅ |
| Visuals | Haptics toggle, synthesised start-up chime, immersive full-screen toggle | ✅ |
| Voice | Push-to-talk, speech-to-text, text-to-speech, typed commands | ✅ |
| Voice | Voice selection, speed and pitch | ✅ |
| Voice | Conversation history (stored locally, clearable) | ✅ |
| Voice | Context-aware follow-ups | ✅ |
| Voice | English, Hindi, Kannada | ◐ Recognition/TTS use the device's language packs; command grammar is English plus some Hindi/Kannada keywords |
| Voice | Wake word | ⏳ Not implemented (no always-on mic) |
| Voice | Vosk / whisper.cpp offline STT | ⏳ |
| Engine | Deterministic intent engine, date/time parsing, amount/category extraction, undo | ✅ (37 JVM unit tests) |
| AI | Standard mode (rule-based) | ✅ |
| AI | Advanced mode (llama.cpp, GGUF import, streaming) | ⏳ Phase 3 |
| Dashboard | Clock, greeting, agenda, reminders, tasks, monthly expenses vs budgets, savings, notes, focus timer, quick actions | ✅ |
| Dashboard | Reorder/hide cards, choose quick actions | ✅ |
| Dashboard | Active projects, habit progress, weather | ⏳ (modules not in this phase; weather would need network) |
| Schedule | Tasks and reminders, priorities, deadlines, recurrence (daily/weekly/monthly), notifications with Done/Snooze | ✅ |
| Schedule | Today / Upcoming / Overdue / All / Done views, overdue notification | ✅ |
| Schedule | Exact-alarm, notification and battery-optimisation status with fix links | ✅ |
| Schedule | Reminders restored after reboot, update, time/zone change | ✅ |
| Schedule | Focus timer with completion notification | ✅ |
| Schedule | Subtasks, tags, day/week/month calendar views, ICS import/export, full Pomodoro cycles | ⏳ Phase 2 |
| Finance | Income and expenses, ₹ default with Indian digit grouping | ✅ |
| Finance | Default + custom categories, monthly budgets, savings goals | ✅ |
| Finance | Category donut, 6-month trend, month-over-month comparison, search | ✅ |
| Finance | CSV import and export | ✅ |
| Finance | Recurring expenses, EMI tracking | ⏳ Phase 2 |
| Knowledge | Markdown notes with preview, code highlighting, tags, favourites, search, [[note links]] | ✅ |
| Knowledge | Assistant can create and search notes | ✅ |
| Knowledge | Folders, journal, bookmarks, attachments, FTS index | ⏳ |
| Memory | Explicit "remember that…", recall, inspect/edit/export/delete UI | ✅ |
| Briefings | Morning/evening briefings from real data (spoken + visual); optional daily notifications | ✅ (notifications are approximate-time) |
| Privacy | Confirm destructive actions, JSON backup/restore, delete all data, excluded from cloud backup | ✅ |
| Privacy | PIN/biometric lock, Keystore encryption, encrypted backups | ⏳ |

## Later phases

| Phase | Module |
|---|---|
| 2 | Developer workspace (projects, trackers, snippets, JSON/XML/Base64/UUID/cron tools, REST client, GitHub bookmarks) |
| 2 | Calendar views, ICS, subtasks, habits, Lifestyle/health journal, Travel & motorcycle, Automation engine |
| 3 | llama.cpp native inference, model manager, local document retrieval, streaming responses, thermal monitoring |

Asking JARVIS to open a later-phase section (e.g. "Open my developer workspace") gets an honest "not in this build yet" reply; there are no placeholder screens or dead buttons for them.
