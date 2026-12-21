package com.jarvis.assistant.engine

import java.time.LocalDate
import java.time.LocalDateTime

/** Every command the deterministic engine understands. No language model is involved. */
sealed interface AssistantIntent {
    data class AddReminder(val text: String, val at: LocalDateTime?) : AssistantIntent
    data class CreateTask(val title: String, val due: LocalDateTime?, val priority: Int) : AssistantIntent
    data class AddExpense(
        val amount: Double,
        val category: String?,
        val note: String?,
        val date: LocalDate? = null,
    ) : AssistantIntent
    data class AddIncome(val amount: Double, val source: String?) : AssistantIntent
    data class SpendingQuery(val period: Period, val category: String?) : AssistantIntent
    data class BudgetRemaining(val category: String?) : AssistantIntent
    data class ShowSchedule(val date: LocalDate) : AssistantIntent
    data object UpcomingDeadlines : AssistantIntent
    data class StartFocus(val minutes: Int, val label: String?, val pomodoro: Boolean = false) : AssistantIntent
    data object StopFocus : AssistantIntent
    data class Remember(val fact: String) : AssistantIntent
    data class Recall(val query: String?) : AssistantIntent
    data class Briefing(val kind: BriefingKind) : AssistantIntent
    data class OpenSection(val section: Section) : AssistantIntent
    data class CompleteTask(val query: String) : AssistantIntent
    data class CreateNote(val text: String) : AssistantIntent
    data class SearchNotes(val query: String) : AssistantIntent
    data object TellTime : AssistantIntent
    data object TellDate : AssistantIntent
    data object Greeting : AssistantIntent
    data object Help : AssistantIntent
    data object Thanks : AssistantIntent
    data object Undo : AssistantIntent
    data class LogHealth(val type: HealthType, val value: Double?, val text: String) : AssistantIntent
    data class HabitDone(val name: String) : AssistantIntent
    data class LogFuel(val amount: Double?, val liters: Double?, val odometerKm: Double?) : AssistantIntent
    data class LogOdometer(val km: Double) : AssistantIntent
    data class AddLearning(val track: LearningTrack, val title: String, val difficulty: String) : AssistantIntent
    data object GenerateUuid : AssistantIntent
    data object FinanceSummary : AssistantIntent
    data object ProjectStatus : AssistantIntent
    data class Unknown(val text: String) : AssistantIntent
}

enum class Period(val label: String) {
    TODAY("today"),
    YESTERDAY("yesterday"),
    THIS_WEEK("this week"),
    LAST_WEEK("last week"),
    THIS_MONTH("this month"),
    LAST_MONTH("last month"),
}

enum class BriefingKind { MORNING, EVENING }

enum class HealthType(val label: String, val unit: String) {
    WORKOUT("Workout", "min"), SLEEP("Sleep", "h"), GLUCOSE("Blood glucose", "mg/dL"),
    INSULIN("Insulin", "units"), SMOKING("Cigarettes", ""), NOTE("Health note", ""),
}

enum class LearningTrack(val label: String) {
    JAVA("Java"), SPRING("Spring Boot"), DSA("DSA"), SYSTEM_DESIGN("System design"), INTERVIEW("Interview prep"),
}

/** App sections. [available] is false for sections planned for a later phase. */
enum class Section(val title: String, val available: Boolean) {
    ASSISTANT("JARVIS", true),
    COMMAND_CENTER("Command Center", true),
    SCHEDULE("Schedule", true),
    FINANCE("Finance", true),
    KNOWLEDGE("Knowledge", true),
    MEMORY("Memory", true),
    SETTINGS("Settings", true),
    DEVELOPER("Developer workspace", true),
    LIFESTYLE("Lifestyle", true),
    ADVENTURE("Adventure", true),
    AUTOMATIONS("Automations", true),
}

/** Remembers what was last said so follow-ups like "what about last month?" work. */
data class ConversationContext(
    val lastIntent: AssistantIntent? = null,
    val lastUndo: UndoAction? = null,
)

sealed interface UndoAction {
    data class Task(val id: Long) : UndoAction
    data class Transaction(val id: Long) : UndoAction
    data class Memory(val id: Long) : UndoAction
    data class Note(val id: Long) : UndoAction
    data class Health(val id: Long) : UndoAction
    data class Vehicle(val id: Long) : UndoAction
    data class Learning(val id: Long) : UndoAction
}
