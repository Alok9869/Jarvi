# Room entities and generated code are kept by Room's own consumer rules.
# Hilt ships consumer rules. Keep enum names used for persistence.
-keepclassmembers enum com.jarvis.assistant.** { *; }
-keep class com.jarvis.assistant.data.db.** { *; }
