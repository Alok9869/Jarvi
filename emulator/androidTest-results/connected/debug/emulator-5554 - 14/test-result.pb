

emulator-5554primaryà
o
AiEngineTestcom.jarvis.assistantinitializationError2é“§Ÿ¿éÓ±:é“§ŸÄ°˘ŒB
emulator-5554primaryë
Ò
java.lang.RuntimeException: Failed to instantiate test runner class androidx.test.internal.runner.junit4.AndroidJUnit4ClassRunner


at androidx.test.ext.junit.runners.AndroidJUnit4.throwInitializationError(AndroidJUnit4.java:129)
at androidx.test.ext.junit.runners.AndroidJUnit4.loadRunner(AndroidJUnit4.java:121)
at androidx.test.ext.junit.runners.AndroidJUnit4.loadRunner(AndroidJUnit4.java:82)
at androidx.test.ext.junit.runners.AndroidJUnit4.<init>(AndroidJUnit4.java:56)
... 13 trimmed
Caused by: java.lang.reflect.InvocationTargetException
at java.lang.reflect.Constructor.newInstance0(Native Method)
at java.lang.reflect.Constructor.newInstance(Constructor.java:343)
at androidx.test.ext.junit.runners.AndroidJUnit4.loadRunner(AndroidJUnit4.java:112)
... 16 more
Caused by: org.junit.runners.model.InvalidTestClassError: Invalid test class 'com.jarvis.assistant.AiEngineTest':
1. Method reset() should be void
2. Method installModel() should be void
at org.junit.runners.ParentRunner.validate(ParentRunner.java:525)
at org.junit.runners.ParentRunner.<init>(ParentRunner.java:92)
at org.junit.runners.BlockJUnit4ClassRunner.<init>(BlockJUnit4ClassRunner.java:74)
at androidx.test.internal.runner.junit4.AndroidJUnit4ClassRunner.<init>(AndroidJUnit4ClassRunner.java:50)
at androidx.test.internal.runner.junit4.AndroidJUnit4ClassRunner.<init>(AndroidJUnit4ClassRunner.java:55)
... 19 more
¶java.lang.reflect.InvocationTargetException
at java.lang.reflect.Constructor.newInstance0(Native Method)
at java.lang.reflect.Constructor.newInstance(Constructor.javaÒ
java.lang.RuntimeException: Failed to instantiate test runner class androidx.test.internal.runner.junit4.AndroidJUnit4ClassRunner


at androidx.test.ext.junit.runners.AndroidJUnit4.throwInitializationError(AndroidJUnit4.java:129)
at androidx.test.ext.junit.runners.AndroidJUnit4.loadRunner(AndroidJUnit4.java:121)
at androidx.test.ext.junit.runners.AndroidJUnit4.loadRunner(AndroidJUnit4.java:82)
at androidx.test.ext.junit.runners.AndroidJUnit4.<init>(AndroidJUnit4.java:56)
... 13 trimmed
Caused by: java.lang.reflect.InvocationTargetException
at java.lang.reflect.Constructor.newInstance0(Native Method)
at java.lang.reflect.Constructor.newInstance(Constructor.java:343)
at androidx.test.ext.junit.runners.AndroidJUnit4.loadRunner(AndroidJUnit4.java:112)
... 16 more
Caused by: org.junit.runners.model.InvalidTestClassError: Invalid test class 'com.jarvis.assistant.AiEngineTest':
1. Method reset() should be void
2. Method installModel() should be void
at org.junit.runners.ParentRunner.validate(ParentRunner.java:525)
at org.junit.runners.ParentRunner.<init>(ParentRunner.java:92)
at org.junit.runners.BlockJUnit4ClassRunner.<init>(BlockJUnit4ClassRunner.java:74)
at androidx.test.internal.runner.junit4.AndroidJUnit4ClassRunner.<init>(AndroidJUnit4ClassRunner.java:50)
at androidx.test.internal.runner.junit4.AndroidJUnit4ClassRunner.<init>(AndroidJUnit4ClassRunner.java:55)
... 19 more
"¿

logcatandroid™
ß/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/logcat-com.jarvis.assistant.AiEngineTest-initializationError.txt"ë

device-infoandroidw
u/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/device-info.pb"í

device-info.meminfoandroidp
n/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/meminfo"í

device-info.cpuinfoandroidp
n/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/cpuinfoÓ
l
MigrationTestcom.jarvis.assistantv1ToV2KeepsData2é“§ŸÄñ¨€:é“§Ÿ¿≤ﬂØB
emulator-5554primary"Ω

logcatandroidß
§/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/logcat-com.jarvis.assistant.MigrationTest-v1ToV2KeepsData.txt"ë

device-infoandroidw
u/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/device-info.pb"í

device-info.meminfoandroidp
n/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/meminfo"í

device-info.cpuinfoandroidp
n/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/cpuinfoÓ
l
	SmokeTestcom.jarvis.assistantphase2VoiceCommands2é“§Ÿ¿ƒ”±:†“§ŸÄ˛µáB
emulator-5554primary"Ω

logcatandroidß
§/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/logcat-com.jarvis.assistant.SmokeTest-phase2VoiceCommands.txt"ë

device-infoandroidw
u/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/device-info.pb"í

device-info.meminfoandroidp
n/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/meminfo"í

device-info.cpuinfoandroidp
n/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/cpuinfoÙ
o
	SmokeTestcom.jarvis.assistantdeveloperJsonFormatter2†“§ŸÄ¢ûã:ß“§ŸÄòë¬B
emulator-5554primary"¿

logcatandroid™
ß/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/logcat-com.jarvis.assistant.SmokeTest-developerJsonFormatter.txt"ë

device-infoandroidw
u/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/device-info.pb"í

device-info.meminfoandroidp
n/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/meminfo"í

device-info.cpuinfoandroidp
n/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/cpuinfoÄ
t
	SmokeTestcom.jarvis.assistanttypedExpenseCommandIsRecorded2®“§Ÿ¿Õª>:Æ“§Ÿ¿˚ÀyB
emulator-5554primary"«

logcatandroid±
Æ/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/logcat-com.jarvis.assistant.SmokeTest-typedExpenseCommandIsRecorded.txt"ë

device-infoandroidw
u/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/device-info.pb"í

device-info.meminfoandroidp
n/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/meminfo"í

device-info.cpuinfoandroidp
n/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/cpuinfoà
y
	SmokeTestcom.jarvis.assistant reminderNeedsTimeThenIsScheduled2Æ“§ŸÄıªÜ:¥“§Ÿ¿ùÍÑB
emulator-5554primary" 

logcatandroid¥
±/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/logcat-com.jarvis.assistant.SmokeTest-reminderNeedsTimeThenIsScheduled.txt"ë

device-infoandroidw
u/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/device-info.pb"í

device-info.meminfoandroidp
n/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/meminfo"í

device-info.cpuinfoandroidp
n/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/cpuinfo*˜
c
test-results.logOcom.google.testing.platform.runtime.android.driver.AndroidInstrumentationDriverÅ
/home/runner/work/Jarvi/Jarvi/app/build/outputs/androidTest-results/connected/debug/emulator-5554 - 14/testlog/test-results.log 2
text/plain