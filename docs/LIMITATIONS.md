# Known limitations

- **Scope.** Phases 1 and 2 are built. Advanced AI mode (on-device LLM), app lock/encrypted backups, location trip recording, recurring expenses/EMI, weather and wake word are not included yet (see FEATURES.md).
- **Network.** Since Phase 2 the app holds the INTERNET permission, used only by the REST client when you press Send. Plain http is allowed so local dev servers can be tested; the client warns when a URL is http.
- **Automations timing.** Timed automations are checked every ~15 minutes by WorkManager, so they fire within roughly 15 minutes of the set time (longer under heavy battery optimisation). Event automations (expense added, task completed) run immediately while the app process is alive.
- **Health data** is stored unencrypted in the app's private database, like everything else. JARVIS records glucose/insulin values but never interprets them or suggests doses.
- **Trip photos** are references to images in your gallery. If you delete the photo from the gallery, the journal shows "Photo unavailable". Backups don't include the photos themselves.
- **ICS import** brings events in as reminders; time zones in the file are converted to the phone's zone, and only DAILY/WEEKLY/MONTHLY repeat rules are kept.
- **Not tested on a physical phone.** Verification was done with JVM/Robolectric unit tests and an Android 14 (API 34) x86_64 emulator in GitHub Actions. Behaviour on specific devices (OEM battery managers, speech packs) has not been checked.
- **Speech recognition depends on the phone.** JARVIS uses Android's built-in recogniser and asks for offline recognition, but whether that works offline depends on the installed language pack. If no recogniser is available, typed commands still work. The emulator has no microphone, so voice input was not exercised in CI.
- **Hindi and Kannada.** Dictation and TTS follow device support; the command grammar understands English and only a small set of Hindi/Kannada words. A Hindi sentence with unfamiliar phrasing will usually not be understood.
- **No wake word.** There is no background listening; activation is push-to-talk only.
- **Exact timing.** Reminders are exact only when Android's "Alarms & reminders" permission is granted (Settings → Reminders & permissions shows status). Briefing notifications and the overdue check run through WorkManager and can drift by minutes, more under aggressive OEM battery optimisation.
- **Backups are not encrypted.** Backup and memory export write plain JSON (including health records) to a location you choose. There is no app lock yet.
- **Debug signing.** The delivered APK is debug-signed. Installing a future release-signed build requires uninstalling this one first (export a backup before doing so).
- **Date understanding** covers common phrasings (today/tomorrow/weekdays/"25 December"/"25/12"/"in 2 hours"/"at 8"). Unusual phrasings may be missed; JARVIS then asks for a time or creates the task without a date.
- **"At 8" without am/pm** is interpreted as the next sensible 8 o'clock (evening if the morning has passed).
- **Notes search** uses SQL `LIKE`, not a full-text index; fine for thousands of notes, slower beyond that.
