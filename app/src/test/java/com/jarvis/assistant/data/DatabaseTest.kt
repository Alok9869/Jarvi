package com.jarvis.assistant.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.data.db.JarvisDatabase
import com.jarvis.assistant.data.db.MemoryEntity
import com.jarvis.assistant.data.db.NoteEntity
import com.jarvis.assistant.data.db.TaskEntity
import com.jarvis.assistant.data.db.TransactionEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DatabaseTest {
    private lateinit var db: JarvisDatabase

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, JarvisDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun tearDown() = db.close()

    @Test fun expenseTotalsAreDeterministic() = runBlocking {
        val t = db.transactions()
        t.insert(TransactionEntity(amount = 500.0, isIncome = false, category = "Petrol", occurredAt = 1_000))
        t.insert(TransactionEntity(amount = 250.5, isIncome = false, category = "Food", occurredAt = 2_000))
        t.insert(TransactionEntity(amount = 40000.0, isIncome = true, category = "Income", occurredAt = 2_500))
        t.insert(TransactionEntity(amount = 99.0, isIncome = false, category = "Food", occurredAt = 9_000)) // outside range
        assertEquals(750.5, t.expenseTotal(0, 5_000), 0.0001)
        assertEquals(500.0, t.expenseTotalFor("Petrol", 0, 5_000), 0.0001)
        assertEquals(40000.0, t.incomeTotal(0, 5_000), 0.0001)
        val cats = t.observeCategoryTotals(0, 10_000).first()
        assertEquals(listOf("Petrol", "Food"), cats.map { it.category })
        assertEquals(349.5, cats.first { it.category == "Food" }.total, 0.0001)
    }

    @Test fun taskQueries() = runBlocking {
        val d = db.tasks()
        d.insert(TaskEntity(title = "Learn Kafka", dueAt = 1_000))
        d.insert(TaskEntity(title = "Pay rent", dueAt = 50_000, isReminder = true))
        d.insert(TaskEntity(title = "Old done", dueAt = 500, completed = true, completedAt = 600))
        assertEquals(listOf("Learn Kafka"), d.overdue(10_000).map { it.title })
        assertEquals(listOf("Pay rent"), d.futureNotifiable(10_000).map { it.title })
        assertEquals(1, d.searchOpen("kafka").size)
        assertEquals(listOf("Old done"), d.completedBetween(0, 1_000).map { it.title })
    }

    @Test fun notesAndMemorySearch() = runBlocking {
        db.notes().insert(NoteEntity(title = "Kafka basics", body = "Topics and partitions", tags = "dev,kafka"))
        db.notes().insert(NoteEntity(title = "Groceries", body = "Milk"))
        assertEquals(1, db.notes().search("partition").size)
        db.memories().insert(MemoryEntity(text = "Interview with Acme on Friday", category = "Career"))
        assertEquals(1, db.memories().search("interview").size)
    }
}
