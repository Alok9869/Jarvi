# JARVIS — on-device personal assistant for Android

JARVIS is a native Android app (Kotlin, Jetpack Compose) that works entirely on your phone: no account, no server, no paid API. You talk to it (push-to-talk) or type, and a deterministic command engine turns what you say into reminders, tasks, expenses, notes, health logs and more, stored locally in Room. The only network use is the developer REST client, when you press Send.

This is the **Phase 2** build: assistant, Command Center, Schedule (with calendar, subtasks, ICS, Pomodoro), Finance, Developer workspace, Knowledge, Lifestyle, Adventure, Automations and Memory. See [docs/FEATURES.md](docs/FEATURES.md).

## Install the APK

1. Download `JARVIS.apk` from the latest release: https://github.com/Alok9869/Jarvi/releases
2. On the phone, allow installing from your browser/file manager when Android asks.
3. Open JARVIS. On first use, allow the microphone (for voice) and notifications (for reminders). In **Settings → Reminders & permissions**, tap *Fix* next to *Exact alarms* so reminders fire on time.

Requirements: Android 8.0 (API 26) or newer. Tested on an Android 14 emulator in CI; see [docs/BUILD_AND_TEST.md](docs/BUILD_AND_TEST.md).

The APK is a debug-signed build, so it installs directly but can't be updated by a release-signed build later without uninstalling first.

## Things to say

| You say | JARVIS does |
|---|---|
| "Remind me to study Java at 8 PM" | Creates a reminder with a notification at 8 PM |
| "Remind me to pay rent" → "tomorrow at 10" | Asks for a time, then uses your follow-up |
| "Create a task to learn Kafka by Friday, high priority" | Task with deadline and priority |
| "Add 500 rupees for petrol" / "spent ₹250 on lunch yesterday" | Records an expense, reports budget left |
| "And 200 for food" | Follow-up expense |
| "How much have I spent this month?" → "What about last month?" | Deterministic totals, with follow-ups |
| "How much is left in my petrol budget?" | Budget remaining |
| "What's my schedule today?" / "What do I have tomorrow?" | Agenda from your data |
| "Show my upcoming deadlines" | Overdue + next 7 days |
| "Start a 45-minute focus timer" / "Stop the focus timer" | Focus session with end notification |
| "Remember that I have an interview tomorrow" | Saved to Memory (viewable/deletable) |
| "What do you remember about interview?" | Recalls saved memories |
| "Take a note: buy chain lube" / "Search my notes for Kafka" | Notes |
| "Mark learn Kafka as done" | Completes a task |
| "Give me my morning briefing" / "How was my day?" | Briefings built from real data |
| "Start a pomodoro" | 4 × 25-minute rounds with automatic breaks |
| "I worked out for 30 minutes" / "I slept 7 hours" / "blood sugar 110 fasting" | Health journal entries |
| "Mark habit meditation done" | Ticks today's habit |
| "Log fuel 500 rupees 4 litres at 12400 km" | Motorcycle log + Petrol expense, mileage, service warning |
| "Add DSA problem two sum easy" | DSA tracker |
| "Show my projects" / "Weekly finance summary" | Summaries from your data |
| "Undo" | Reverses the last thing JARVIS created |

Hindi and Kannada: speech recognition and speech output use those languages when your phone has them installed. The command grammar is English, with a small set of Hindi/Kannada keywords (e.g. "पेट्रोल के लिए 300 रुपये जोड़ो").

## Build from source

```bash
./gradlew testDebugUnitTest   # engine + Room tests
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

Needs JDK 17 and the Android SDK (API 35). Release builds read signing details from `keystore.properties` or `JARVIS_KEYSTORE_*` environment variables; nothing secret is committed. Without them, `assembleRelease` produces an unsigned, R8-minified APK.

GitHub Actions (`.github/workflows/android.yml`) runs unit tests, builds debug and release APKs, verifies the APK (aapt2, apksigner, zipalign), then installs it on an Android 14 emulator, launches it, runs the instrumented tests and captures screenshots.

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [Feature checklist](docs/FEATURES.md)
- [Known limitations](docs/LIMITATIONS.md)
- [Build and test results](docs/BUILD_AND_TEST.md)
