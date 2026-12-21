package com.jarvis.assistant.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

// ------------------------------------------------------------------ Developer workspace

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    /** ACTIVE, PAUSED, DONE */
    val status: String = "ACTIVE",
    val repoUrl: String = "",
    val deadline: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "milestones",
    foreignKeys = [ForeignKey(entity = ProjectEntity::class, parentColumns = ["id"], childColumns = ["projectId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("projectId")],
)
data class MilestoneEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val title: String,
    val dueAt: Long? = null,
    val done: Boolean = false,
)

/** One row per item in the Java, Spring Boot, DSA, system design or interview trackers. */
@Entity(tableName = "learning_items", indices = [Index("track")])
data class LearningItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** JAVA, SPRING, DSA, SYSTEM_DESIGN, INTERVIEW */
    val track: String,
    val title: String,
    /** TODO, IN_PROGRESS, DONE, REVISE */
    val status: String = "TODO",
    /** For DSA: EASY, MEDIUM, HARD; otherwise empty. */
    val difficulty: String = "",
    /** DSA topic or interview company. */
    val topic: String = "",
    val link: String = "",
    val notes: String = "",
    val sortOrder: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "snippets")
data class SnippetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val language: String = "",
    val code: String,
    val tags: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    /** GITHUB or WEB */
    val kind: String = "WEB",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

/** REST client history. Sensitive header values are masked before saving. */
@Entity(tableName = "api_requests", indices = [Index("at")])
data class ApiRequestEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val method: String,
    val url: String,
    val headers: String = "",
    val body: String = "",
    val status: Int = 0,
    val durationMs: Long = 0,
    val responsePreview: String = "",
    val at: Long = System.currentTimeMillis(),
)

// ------------------------------------------------------------------ Lifestyle

@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val targetPerWeek: Int = 7,
    val archived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "habit_logs",
    primaryKeys = ["habitId", "epochDay"],
    foreignKeys = [ForeignKey(entity = HabitEntity::class, parentColumns = ["id"], childColumns = ["habitId"], onDelete = ForeignKey.CASCADE)],
)
data class HabitLogEntity(val habitId: Long, val epochDay: Long)

/**
 * Health and lifestyle records. [type] is WORKOUT (value = minutes), SLEEP (hours), GLUCOSE
 * (mg/dL; text = context), INSULIN (units; text = insulin name), SMOKING (cigarettes), NOTE.
 * These are records only; JARVIS never diagnoses or suggests doses.
 */
@Entity(tableName = "health_logs", indices = [Index("type", "at")])
data class HealthLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val at: Long,
    val value: Double? = null,
    val text: String = "",
)

// ------------------------------------------------------------------ Adventure

@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val destination: String = "",
    val startDate: Long? = null,
    val endDate: Long? = null,
    val budget: Double = 0.0,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "checklist_items",
    foreignKeys = [ForeignKey(entity = TripEntity::class, parentColumns = ["id"], childColumns = ["tripId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("tripId")],
)
data class ChecklistItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    val text: String,
    val packed: Boolean = false,
)

@Entity(
    tableName = "trip_journal",
    foreignKeys = [ForeignKey(entity = TripEntity::class, parentColumns = ["id"], childColumns = ["tripId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("tripId")],
)
data class TripJournalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    val at: Long,
    val text: String,
    /** content:// URI of a photo the user picked (persisted permission). */
    val photoUri: String = "",
)

/** Motorcycle log: FUEL, SERVICE, ODOMETER or REPAIR. */
@Entity(tableName = "vehicle_logs", indices = [Index("at")])
data class VehicleLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val at: Long,
    val odometerKm: Double? = null,
    val liters: Double? = null,
    val cost: Double? = null,
    val notes: String = "",
    val nextServiceKm: Double? = null,
    val nextServiceAt: Long? = null,
)

// ------------------------------------------------------------------ Automations

@Entity(tableName = "automations")
data class AutomationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val enabled: Boolean = true,
    /** DAILY_AT, WEEKLY_AT, EXPENSE_ADDED, TASK_COMPLETED, DEADLINE_WITHIN */
    val triggerType: String,
    /** DAILY_AT: "HH:mm"; WEEKLY_AT: "D HH:mm" (1=Mon); DEADLINE_WITHIN: hours. */
    val triggerParam: String = "",
    /** NONE, OPEN_TASKS_TAGGED, SPENT_TODAY_OVER, BUDGET_USED_OVER */
    val conditionType: String = "NONE",
    val conditionParam: String = "",
    /** NOTIFY, MORNING_BRIEFING, EVENING_BRIEFING, FINANCE_SUMMARY, STUDY_REMINDER, CREATE_TASK */
    val actionType: String,
    val actionParam: String = "",
    /** Key of the last period this automation ran for, used to prevent duplicate runs. */
    val lastRunKey: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "automation_runs",
    foreignKeys = [ForeignKey(entity = AutomationEntity::class, parentColumns = ["id"], childColumns = ["automationId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("automationId"), Index("at")],
)
data class AutomationRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val automationId: Long,
    val at: Long,
    /** SUCCESS, SKIPPED, ERROR */
    val status: String,
    val message: String,
)
