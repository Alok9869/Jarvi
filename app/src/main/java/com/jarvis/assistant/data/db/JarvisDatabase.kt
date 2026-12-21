package com.jarvis.assistant.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        TaskEntity::class, TransactionEntity::class, CategoryEntity::class, BudgetEntity::class,
        SavingsGoalEntity::class, NoteEntity::class, MemoryEntity::class, ChatMessageEntity::class,
        FocusSessionEntity::class,
    ],
    version = 1,
    exportSchema = true,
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

    companion object {
        const val NAME = "jarvis.db"
        /**
         * Migrations are registered here as the schema evolves (schemas are exported to
         * app/schemas so each version can be tested with MigrationTestHelper).
         */
        val MIGRATIONS = emptyArray<androidx.room.migration.Migration>()
    }
}
