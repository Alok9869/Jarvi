#!/usr/bin/env bash
# Runs inside the emulator: install the delivered APK, launch it, run instrumented tests, capture screens.
set -x
PKG=com.jarvis.assistant.debug
ACT=$PKG/com.jarvis.assistant.MainActivity
mkdir -p emu
adb install -r dist/JARVIS.apk 2>&1 | tee emu/install.txt
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb logcat -c
adb shell am start -W -n $ACT 2>&1 | tee emu/launch.txt
sleep 10
adb exec-out screencap -p > emu/01-assistant.png
if adb shell pidof $PKG; then echo "launch=OK" >> emu/SUMMARY.txt; else echo "launch=CRASHED" >> emu/SUMMARY.txt; fi
adb logcat -d -b crash > emu/crash-after-launch.txt
./gradlew connectedDebugAndroidTest -Pandroid.injected.build.abi=x86_64 -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true > emu/connected.log 2>&1
STATUS=$?
echo "instrumented_tests_exit=$STATUS" >> emu/SUMMARY.txt
grep -nE "^e: |FAILED|Tests on|tests completed|What went wrong|Exception" emu/connected.log | head -100 > emu/connected.errors.txt
tail -150 emu/connected.log > emu/connected.tail.txt
rm emu/connected.log
i=2
for r in center schedule finance knowledge developer lifestyle adventure automations; do
  adb shell am start -n $ACT --es route $r
  sleep 4
  adb exec-out screencap -p > "emu/$(printf %02d $i)-$r.png"
  i=$((i+1))
done
adb shell am start -n $ACT --es route assistant
sleep 3
adb exec-out screencap -p > emu/20-assistant-after.png
adb logcat -d -b crash > emu/crash-final.txt
adb logcat -d -t 400 '*:E' > emu/errors-logcat.txt
adb logcat -d -s JARVIS_TREE:* > emu/failure-screen-tree.txt
adb logcat -d -s JARVIS:* TextToSpeech:* LlmEngine:* JarvisLLM:* > emu/jarvis-steps.txt
exit $STATUS
