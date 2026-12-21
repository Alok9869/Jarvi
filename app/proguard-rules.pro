# Room entities and generated code are kept by Room's own consumer rules.
# Hilt ships consumer rules. Keep enum names used for persistence.
-keepclassmembers enum com.jarvis.assistant.** { *; }
-keep class com.jarvis.assistant.data.db.** { *; }

# JNI: native methods and the token callback are looked up by name from C++.
-keep class com.jarvis.assistant.ai.LlamaBridge { *; }
-keep interface com.jarvis.assistant.ai.LlamaBridge$TokenCallback { *; }
-keep class * implements com.jarvis.assistant.ai.LlamaBridge$TokenCallback { *; }
