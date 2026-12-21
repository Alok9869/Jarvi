package com.jarvis.assistant.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "jarvis_settings")

enum class AccentTheme(val label: String) { ARC("Arc Reactor"), CYAN("Cyan Pulse"), VIOLET("Violet Nebula"), EMBER("Ember") }

/** Dashboard cards. The order and visibility are user-configurable. */
enum class DashboardWidget(val label: String) {
    AGENDA("Today's agenda"),
    REMINDERS("Upcoming reminders"),
    TASKS("Pending tasks"),
    EXPENSES("Monthly expenses"),
    SAVINGS("Savings progress"),
    NOTES("Quick notes"),
    FOCUS("Focus timer"),
    QUICK_ACTIONS("Quick actions"),
    HABITS("Habit progress"),
    PROJECTS("Active projects"),
}

enum class QuickAction(val label: String, val command: String) {
    MORNING_BRIEFING("Morning briefing", "give me my morning briefing"),
    EVENING_BRIEFING("Evening summary", "give me my evening briefing"),
    FOCUS_25("Focus 25 min", "start a 25 minute focus timer"),
    FOCUS_45("Focus 45 min", "start a 45 minute focus timer"),
    SPENDING("Spending this month", "how much have i spent this month"),
    BUDGETS("Budget status", "show my budget status"),
    DEADLINES("Deadlines", "show my upcoming deadlines"),
    SCHEDULE("Today's schedule", "what's my schedule today"),
}

data class Settings(
    val userName: String = "",
    val speechLanguage: String = "en-IN",
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val voiceName: String = "",
    val speakReplies: Boolean = true,
    val accent: AccentTheme = AccentTheme.ARC,
    val animationIntensity: Float = 0.8f,
    val lowPowerMode: Boolean = false,
    val autoLowPower: Boolean = true,
    val haptics: Boolean = true,
    val startupSound: Boolean = true,
    val immersive: Boolean = false,
    val dashboardOrder: List<DashboardWidget> = DashboardWidget.entries,
    val dashboardHidden: Set<DashboardWidget> = emptySet(),
    val quickActions: List<QuickAction> = listOf(QuickAction.MORNING_BRIEFING, QuickAction.FOCUS_25, QuickAction.SPENDING, QuickAction.DEADLINES),
    val morningBriefing: Boolean = false,
    val morningTime: String = "07:30",
    val eveningBriefing: Boolean = false,
    val eveningTime: String = "21:00",
    val focusEndAt: Long = 0L,
    val focusLabel: String = "",
    val focusSessionId: Long = 0L,
    val focusMinutes: Int = 0,
    val pomodoroRound: Int = 0,
    val pomodoroOnBreak: Boolean = false,
    val briefingSections: Set<String> = com.jarvis.assistant.engine.BriefingSections.ALL,
)

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private object K {
        val userName = stringPreferencesKey("user_name")
        val speechLanguage = stringPreferencesKey("speech_language")
        val speechRate = floatPreferencesKey("speech_rate")
        val speechPitch = floatPreferencesKey("speech_pitch")
        val voiceName = stringPreferencesKey("voice_name")
        val speakReplies = booleanPreferencesKey("speak_replies")
        val accent = stringPreferencesKey("accent")
        val animationIntensity = floatPreferencesKey("animation_intensity")
        val lowPower = booleanPreferencesKey("low_power")
        val autoLowPower = booleanPreferencesKey("auto_low_power")
        val haptics = booleanPreferencesKey("haptics")
        val startupSound = booleanPreferencesKey("startup_sound")
        val immersive = booleanPreferencesKey("immersive")
        val dashboardOrder = stringPreferencesKey("dashboard_order")
        val dashboardHidden = stringPreferencesKey("dashboard_hidden")
        val quickActions = stringPreferencesKey("quick_actions")
        val morningBriefing = booleanPreferencesKey("morning_briefing")
        val morningTime = stringPreferencesKey("morning_time")
        val eveningBriefing = booleanPreferencesKey("evening_briefing")
        val eveningTime = stringPreferencesKey("evening_time")
        val focusEndAt = longPreferencesKey("focus_end_at")
        val focusLabel = stringPreferencesKey("focus_label")
        val focusSessionId = longPreferencesKey("focus_session_id")
        val focusMinutes = longPreferencesKey("focus_minutes")
        val pomodoroRound = longPreferencesKey("pomodoro_round")
        val pomodoroOnBreak = booleanPreferencesKey("pomodoro_on_break")
        val briefingSections = stringPreferencesKey("briefing_sections")
    }

    private inline fun <reified E : Enum<E>> parseList(raw: String?, default: List<E>): List<E> {
        if (raw == null) return default
        if (raw.isEmpty()) return emptyList()
        return raw.split(',').mapNotNull { n -> enumValues<E>().firstOrNull { it.name == n } }
    }

    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        val d = Settings()
        val order = parseList(p[K.dashboardOrder], d.dashboardOrder).let { saved ->
            saved + DashboardWidget.entries.filter { it !in saved } // new widgets appear at the end
        }
        Settings(
            userName = p[K.userName] ?: d.userName,
            speechLanguage = p[K.speechLanguage] ?: d.speechLanguage,
            speechRate = p[K.speechRate] ?: d.speechRate,
            speechPitch = p[K.speechPitch] ?: d.speechPitch,
            voiceName = p[K.voiceName] ?: d.voiceName,
            speakReplies = p[K.speakReplies] ?: d.speakReplies,
            accent = AccentTheme.entries.firstOrNull { it.name == p[K.accent] } ?: d.accent,
            animationIntensity = p[K.animationIntensity] ?: d.animationIntensity,
            lowPowerMode = p[K.lowPower] ?: d.lowPowerMode,
            autoLowPower = p[K.autoLowPower] ?: d.autoLowPower,
            haptics = p[K.haptics] ?: d.haptics,
            startupSound = p[K.startupSound] ?: d.startupSound,
            immersive = p[K.immersive] ?: d.immersive,
            dashboardOrder = order,
            dashboardHidden = parseList<DashboardWidget>(p[K.dashboardHidden], emptyList()).toSet(),
            quickActions = parseList(p[K.quickActions], d.quickActions),
            morningBriefing = p[K.morningBriefing] ?: d.morningBriefing,
            morningTime = p[K.morningTime] ?: d.morningTime,
            eveningBriefing = p[K.eveningBriefing] ?: d.eveningBriefing,
            eveningTime = p[K.eveningTime] ?: d.eveningTime,
            focusEndAt = p[K.focusEndAt] ?: 0L,
            focusLabel = p[K.focusLabel] ?: "",
            focusSessionId = p[K.focusSessionId] ?: 0L,
            focusMinutes = (p[K.focusMinutes] ?: 0L).toInt(),
            pomodoroRound = (p[K.pomodoroRound] ?: 0L).toInt(),
            pomodoroOnBreak = p[K.pomodoroOnBreak] ?: false,
            briefingSections = p[K.briefingSections]?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: d.briefingSections,
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun setUserName(v: String) = context.dataStore.edit { it[K.userName] = v.trim() }
    suspend fun setSpeechLanguage(v: String) = context.dataStore.edit { it[K.speechLanguage] = v }
    suspend fun setSpeechRate(v: Float) = context.dataStore.edit { it[K.speechRate] = v }
    suspend fun setSpeechPitch(v: Float) = context.dataStore.edit { it[K.speechPitch] = v }
    suspend fun setVoiceName(v: String) = context.dataStore.edit { it[K.voiceName] = v }
    suspend fun setSpeakReplies(v: Boolean) = context.dataStore.edit { it[K.speakReplies] = v }
    suspend fun setAccent(v: AccentTheme) = context.dataStore.edit { it[K.accent] = v.name }
    suspend fun setAnimationIntensity(v: Float) = context.dataStore.edit { it[K.animationIntensity] = v }
    suspend fun setLowPower(v: Boolean) = context.dataStore.edit { it[K.lowPower] = v }
    suspend fun setAutoLowPower(v: Boolean) = context.dataStore.edit { it[K.autoLowPower] = v }
    suspend fun setHaptics(v: Boolean) = context.dataStore.edit { it[K.haptics] = v }
    suspend fun setStartupSound(v: Boolean) = context.dataStore.edit { it[K.startupSound] = v }
    suspend fun setImmersive(v: Boolean) = context.dataStore.edit { it[K.immersive] = v }
    suspend fun setDashboardOrder(v: List<DashboardWidget>) = context.dataStore.edit { it[K.dashboardOrder] = v.joinToString(",") { w -> w.name } }
    suspend fun setDashboardHidden(v: Set<DashboardWidget>) = context.dataStore.edit { it[K.dashboardHidden] = v.joinToString(",") { w -> w.name } }
    suspend fun setQuickActions(v: List<QuickAction>) = context.dataStore.edit { it[K.quickActions] = v.joinToString(",") { a -> a.name } }
    suspend fun setMorningBriefing(enabled: Boolean, time: String) = context.dataStore.edit { it[K.morningBriefing] = enabled; it[K.morningTime] = time }
    suspend fun setEveningBriefing(enabled: Boolean, time: String) = context.dataStore.edit { it[K.eveningBriefing] = enabled; it[K.eveningTime] = time }

    suspend fun setFocus(endAt: Long, label: String, sessionId: Long, minutes: Int, pomodoroRound: Int = 0, onBreak: Boolean = false) = context.dataStore.edit {
        it[K.focusEndAt] = endAt; it[K.focusLabel] = label; it[K.focusSessionId] = sessionId; it[K.focusMinutes] = minutes.toLong()
        it[K.pomodoroRound] = pomodoroRound.toLong(); it[K.pomodoroOnBreak] = onBreak
    }
    suspend fun clearFocus() = context.dataStore.edit {
        it[K.focusEndAt] = 0L; it[K.focusLabel] = ""; it[K.focusSessionId] = 0L; it[K.focusMinutes] = 0L
        it[K.pomodoroRound] = 0L; it[K.pomodoroOnBreak] = false
    }
    suspend fun setBriefingSections(v: Set<String>) = context.dataStore.edit { it[K.briefingSections] = v.joinToString(",") }

    suspend fun clearAll() = context.dataStore.edit { it.clear() }
}
