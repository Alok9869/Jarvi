package com.jarvis.assistant.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Times are stored as epoch milliseconds in the device's time zone context. */

@Entity(tableName = "tasks", indices = [Index("dueAt"), Index("completed"), Index("parentId")])
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String = "",
    val dueAt: Long? = null,
    /** True for reminders (notify at time), false for tasks (deadline). */
    val isReminder: Boolean = false,
    /** 0 low, 1 normal, 2 high. */
    val priority: Int = 1,
    val completed: Boolean = false,
    val completedAt: Long? = null,
    val category: String = "",
    /** NONE, DAILY, WEEKLY, MONTHLY */
    val recurrence: String = "NONE",
    /** Whether to post a notification at [dueAt]. */
    val notify: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    /** Parent task for subtasks (added in schema v2). */
    val parentId: Long? = null,
    /** Comma-separated lower-case tags (added in schema v2). */
    @ColumnInfo(defaultValue = "") val tags: String = "",
)

@Entity(tableName = "transactions", indices = [Index("occurredAt"), Index("category")])
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Double,
    val isIncome: Boolean,
    val category: String,
    val note: String = "",
    val occurredAt: Long,
    val createdAt: Long = System.currentTimeMillis(),
    /** Trip this expense belongs to (added in schema v2). */
    val tripId: Long? = null,
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val name: String,
    val colorArgb: Long,
    val sortOrder: Int = 0,
)

/** A monthly spending limit for one category. Applies to every month. */
@Entity(tableName = "budgets")
data class BudgetEntity(
    @PrimaryKey val category: String,
    val monthlyLimit: Double,
)

@Entity(tableName = "savings_goals")
data class SavingsGoalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val target: Double,
    val saved: Double = 0.0,
    val deadline: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "notes", indices = [Index("updatedAt")])
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String,
    /** Comma-separated, lower-case tags. */
    val tags: String = "",
    val favorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/** Facts the user explicitly asked JARVIS to remember. */
@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val category: String = "General",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "chat_messages", indices = [Index("at")])
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fromUser: Boolean,
    val text: String,
    /** Detail lines joined with '\n'. */
    val details: String = "",
    /** SUCCESS, INFO, ERROR */
    val outcome: String = "INFO",
    val at: Long = System.currentTimeMillis(),
)

@Entity(tableName = "focus_sessions", indices = [Index("startedAt")])
data class FocusSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String = "",
    val startedAt: Long,
    val plannedMinutes: Int,
    val endedAt: Long? = null,
    val completed: Boolean = false,
)
