# Known limitations

- **Scope.** This is Phase 1. Developer workspace, Lifestyle/health, Adventure/motorcycle, Automations, calendar grid views, ICS, subtasks, habits and Advanced AI mode are not included (see FEATURES.md).
- **Not tested on a physical phone.** Verification was done with JVM/Robolectric unit tests and an Android 14 (API 34) x86_64 emulator in GitHub Actions. Behaviour on specific devices (OEM battery managers, speech packs) has not been checked.
- **Speech recognition depends on the phone.** JARVIS uses Android's built-in recogniser and asks for offline recognition, but whether that works offline depends on the installed language pack. If no recogniser is available, typed commands still work. The emulator has no microphone, so voice input was not exercised in CI.
- **Hindi and Kannada.** Dictation and TTS follow device support; the command grammar understands English and only a small set of Hindi/Kannada words. A Hindi sentence with unfamiliar phrasing will usually not be understood.
- **No wake word.** There is no background listening; activation is push-to-talk only.
- **Exact timing.** Reminders are exact only when Android's "Alarms & reminders" permission is granted (Settings → Reminders & permissions shows status). Briefing notifications and the overdue check run through WorkManager and can drift by minutes, more under aggressive OEM battery optimisation.
- **Backups are not encrypted.** Backup and memory export write plain JSON to a location you choose. There is no app lock yet.
- **Debug signing.** The delivered APK is debug-signed. Installing a future release-signed build requires uninstalling this one first (export a backup before doing so).
- **Date understanding** covers common phrasings (today/tomorrow/weekdays/"25 December"/"25/12"/"in 2 hours"/"at 8"). Unusual phrasings may be missed; JARVIS then asks for a time or creates the task without a date.
- **"At 8" without am/pm** is interpreted as the next sensible 8 o'clock (evening if the morning has passed).
- **Notes search** uses SQL `LIKE`, not a full-text index; fine for thousands of notes, slower beyond that.
