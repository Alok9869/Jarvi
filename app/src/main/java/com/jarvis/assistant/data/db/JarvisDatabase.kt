package com.jarvis.assistant.data.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        TaskEntity::class, TransactionEntity::class, CategoryEntity::class, BudgetEntity::class,
        SavingsGoalEntity::class, NoteEntity::class, MemoryEntity::class, ChatMessageEntity::class,
        FocusSessionEntity::class,
        // v2
        ProjectEntity::class, MilestoneEntity::class, LearningItemEntity::class, SnippetEntity::class,
        BookmarkEntity::class, ApiRequestEntity::class, HabitEntity::class, HabitLogEntity::class,
        HealthLogEntity::class, TripEntity::class, ChecklistItemEntity::class, TripJournalEntity::class,
        VehicleLogEntity::class, AutomationEntity::class, AutomationRunEntity::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class JarvisDatabase : RoomDatabase() {
    abstract fun tasks(): TaskDao
    abstract fun transactions(): TransactionDao
    abstract fun categories(): CategoryDao
    abstract fun budgets(): BudgetDao
    abstract fun savings(): SavingsDao
    abstract fun notes(): NoteDao
    abstract fun memories(): MemoryDao
    abstract fun chat(): ChatDao
    abstract fun focus(): FocusDao
    abstract fun dev(): DevDao
    abstract fun lifestyle(): LifestyleDao
    abstract fun adventure(): AdventureDao
    abstract fun automations(): AutomationDao
    abstract fun taskExtras(): TaskExtrasDao

    companion object {
        const val NAME = "jarvis.db"
        /**
         * Manual migrations go here. v1 -> v2 only adds tables and nullable/defaulted columns,
         * so it is a Room AutoMigration verified against the exported schemas.
         */
        val MIGRATIONS = emptyArray<androidx.room.migration.Migration>()
    }
}
