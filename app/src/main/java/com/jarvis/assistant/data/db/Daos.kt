package com.jarvis.assistant.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Insert suspend fun insert(task: TaskEntity): Long
    @Update suspend fun update(task: TaskEntity)
    @Delete suspend fun delete(task: TaskEntity)
    @Query("DELETE FROM tasks WHERE id = :id") suspend fun deleteById(id: Long): Int
    @Query("SELECT * FROM tasks WHERE id = :id") suspend fun get(id: Long): TaskEntity?

    @Query("SELECT * FROM tasks ORDER BY completed ASC, CASE WHEN dueAt IS NULL THEN 1 ELSE 0 END, dueAt ASC, priority DESC, createdAt DESC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE dueAt >= :from AND dueAt < :to ORDER BY dueAt ASC")
    fun observeBetween(from: Long, to: Long): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE completed = 0 ORDER BY CASE WHEN dueAt IS NULL THEN 1 ELSE 0 END, dueAt ASC, priority DESC LIMIT :limit")
    fun observeOpen(limit: Int): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE dueAt >= :from AND dueAt < :to ORDER BY dueAt ASC")
    suspend fun between(from: Long, to: Long): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE completed = 0 AND isReminder = 0 AND dueAt IS NOT NULL AND dueAt < :now ORDER BY dueAt ASC")
    suspend fun overdue(now: Long): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE completed = 0 ORDER BY CASE WHEN dueAt IS NULL THEN 1 ELSE 0 END, dueAt ASC, priority DESC LIMIT :limit")
    suspend fun open(limit: Int): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE completed = 1 AND completedAt >= :from AND completedAt < :to")
    suspend fun completedBetween(from: Long, to: Long): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE completed = 0 AND title LIKE '%' || :q || '%' ORDER BY dueAt ASC LIMIT 20")
    suspend fun searchOpen(q: String): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE completed = 0 AND notify = 1 AND dueAt IS NOT NULL AND dueAt > :now")
    suspend fun futureNotifiable(now: Long): List<TaskEntity>

    @Query("SELECT * FROM tasks") suspend fun all(): List<TaskEntity>
    @Query("DELETE FROM tasks") suspend fun clear()
}

data class CategoryTotal(val category: String, val total: Double)

@Dao
interface TransactionDao {
    @Insert suspend fun insert(tx: TransactionEntity): Long
    @Insert suspend fun insertAll(txs: List<TransactionEntity>)
    @Update suspend fun update(tx: TransactionEntity)
    @Query("DELETE FROM transactions WHERE id = :id") suspend fun deleteById(id: Long): Int

    @Query("SELECT * FROM transactions WHERE occurredAt >= :from AND occurredAt < :to ORDER BY occurredAt DESC")
    fun observeBetween(from: Long, to: Long): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE note LIKE '%' || :q || '%' OR category LIKE '%' || :q || '%' ORDER BY occurredAt DESC LIMIT 200")
    fun search(q: String): Flow<List<TransactionEntity>>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE isIncome = 0 AND occurredAt >= :from AND occurredAt < :to")
    suspend fun expenseTotal(from: Long, to: Long): Double

    @Query("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE isIncome = 0 AND category = :category AND occurredAt >= :from AND occurredAt < :to")
    suspend fun expenseTotalFor(category: String, from: Long, to: Long): Double

    @Query("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE isIncome = 1 AND occurredAt >= :from AND occurredAt < :to")
    suspend fun incomeTotal(from: Long, to: Long): Double

    @Query("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE isIncome = 0 AND occurredAt >= :from AND occurredAt < :to")
    fun observeExpenseTotal(from: Long, to: Long): Flow<Double>

    @Query("SELECT category, SUM(amount) AS total FROM transactions WHERE isIncome = 0 AND occurredAt >= :from AND occurredAt < :to GROUP BY category ORDER BY total DESC")
    fun observeCategoryTotals(from: Long, to: Long): Flow<List<CategoryTotal>>

    @Query("SELECT * FROM transactions ORDER BY occurredAt ASC") suspend fun all(): List<TransactionEntity>
    @Query("DELETE FROM transactions") suspend fun clear()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder, name") fun observeAll(): Flow<List<CategoryEntity>>
    @Query("SELECT * FROM categories ORDER BY sortOrder, name") suspend fun all(): List<CategoryEntity>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertAll(items: List<CategoryEntity>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(item: CategoryEntity): Long
    @Query("DELETE FROM categories WHERE name = :name") suspend fun delete(name: String)
    @Query("SELECT COUNT(*) FROM categories") suspend fun count(): Int
}

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets ORDER BY category") fun observeAll(): Flow<List<BudgetEntity>>
    @Query("SELECT * FROM budgets") suspend fun all(): List<BudgetEntity>
    @Query("SELECT * FROM budgets WHERE category = :category") suspend fun get(category: String): BudgetEntity?
    @Upsert suspend fun upsert(b: BudgetEntity)
    @Query("DELETE FROM budgets WHERE category = :category") suspend fun delete(category: String)
    @Query("DELETE FROM budgets") suspend fun clear()
}

@Dao
interface SavingsDao {
    @Query("SELECT * FROM savings_goals ORDER BY createdAt") fun observeAll(): Flow<List<SavingsGoalEntity>>
    @Query("SELECT * FROM savings_goals") suspend fun all(): List<SavingsGoalEntity>
    @Upsert suspend fun upsert(g: SavingsGoalEntity): Long
    @Query("DELETE FROM savings_goals WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM savings_goals") suspend fun clear()
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes ORDER BY favorite DESC, updatedAt DESC") fun observeAll(): Flow<List<NoteEntity>>
    @Query("SELECT * FROM notes WHERE id = :id") suspend fun get(id: Long): NoteEntity?
    @Query("SELECT * FROM notes WHERE title LIKE '%' || :q || '%' OR body LIKE '%' || :q || '%' OR tags LIKE '%' || :q || '%' ORDER BY favorite DESC, updatedAt DESC")
    fun observeSearch(q: String): Flow<List<NoteEntity>>
    @Query("SELECT * FROM notes WHERE title LIKE '%' || :q || '%' OR body LIKE '%' || :q || '%' OR tags LIKE '%' || :q || '%' ORDER BY updatedAt DESC LIMIT 20")
    suspend fun search(q: String): List<NoteEntity>
    @Insert suspend fun insert(n: NoteEntity): Long
    @Update suspend fun update(n: NoteEntity)
    @Query("DELETE FROM notes WHERE id = :id") suspend fun delete(id: Long): Int
    @Query("SELECT * FROM notes") suspend fun all(): List<NoteEntity>
    @Query("DELETE FROM notes") suspend fun clear()
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories ORDER BY updatedAt DESC") fun observeAll(): Flow<List<MemoryEntity>>
    @Query("SELECT * FROM memories ORDER BY updatedAt DESC") suspend fun all(): List<MemoryEntity>
    @Query("SELECT * FROM memories WHERE text LIKE '%' || :q || '%' OR category LIKE '%' || :q || '%' ORDER BY updatedAt DESC")
    suspend fun search(q: String): List<MemoryEntity>
    @Insert suspend fun insert(m: MemoryEntity): Long
    @Update suspend fun update(m: MemoryEntity)
    @Query("DELETE FROM memories WHERE id = :id") suspend fun delete(id: Long): Int
    @Query("DELETE FROM memories") suspend fun clear()
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM (SELECT * FROM chat_messages ORDER BY at DESC, id DESC LIMIT :limit) ORDER BY at ASC, id ASC")
    fun observeRecent(limit: Int): Flow<List<ChatMessageEntity>>
    @Insert suspend fun insert(m: ChatMessageEntity): Long
    @Query("DELETE FROM chat_messages") suspend fun clear()
}

@Dao
interface FocusDao {
    @Insert suspend fun insert(s: FocusSessionEntity): Long
    @Query("SELECT * FROM focus_sessions WHERE id = :id") suspend fun get(id: Long): FocusSessionEntity?
    @Update suspend fun update(s: FocusSessionEntity)
    @Query("SELECT * FROM focus_sessions WHERE startedAt >= :from AND startedAt < :to")
    suspend fun between(from: Long, to: Long): List<FocusSessionEntity>
    @Query("DELETE FROM focus_sessions") suspend fun clear()
}
