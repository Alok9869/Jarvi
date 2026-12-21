package com.jarvis.assistant

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jarvis.assistant.data.db.JarvisDatabase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Verifies that a Phase 1 (v1) database upgrades to v2 without losing data. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val name = "migration-test.db"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), JarvisDatabase::class.java)

    @Test fun v1ToV2KeepsData() {
        helper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO tasks (id, title, notes, dueAt, isReminder, priority, completed, completedAt, category, recurrence, notify, createdAt) VALUES (1, 'Learn Kafka', '', NULL, 0, 1, 0, NULL, '', 'NONE', 1, 0)")
            execSQL("INSERT INTO transactions (id, amount, isIncome, category, note, occurredAt, createdAt) VALUES (1, 500.0, 0, 'Petrol', '', 1000, 1000)")
            execSQL("INSERT INTO memories (id, text, category, createdAt, updatedAt) VALUES (1, 'Interview on Friday', 'Career', 0, 0)")
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 2, true)
        db.query("SELECT title, tags, parentId FROM tasks").use { c ->
            c.moveToFirst()
            assertEquals("Learn Kafka", c.getString(0))
            assertEquals("", c.getString(1))
            assertEquals(true, c.isNull(2))
        }
        db.query("SELECT amount, tripId FROM transactions").use { c ->
            c.moveToFirst()
            assertEquals(500.0, c.getDouble(0), 0.0)
            assertEquals(true, c.isNull(1))
        }
        db.query("SELECT COUNT(*) FROM memories").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
        db.query("SELECT COUNT(*) FROM habits").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
    }
}
