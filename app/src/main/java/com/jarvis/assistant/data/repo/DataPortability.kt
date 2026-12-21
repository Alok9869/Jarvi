package com.jarvis.assistant.data.repo

import androidx.room.withTransaction
import com.jarvis.assistant.data.db.BudgetEntity
import com.jarvis.assistant.data.db.CategoryEntity
import com.jarvis.assistant.data.db.JarvisDatabase
import com.jarvis.assistant.data.db.MemoryEntity
import com.jarvis.assistant.data.db.NoteEntity
import com.jarvis.assistant.data.db.SavingsGoalEntity
import com.jarvis.assistant.data.db.TaskEntity
import com.jarvis.assistant.data.db.TransactionEntity
import com.jarvis.assistant.data.prefs.SettingsRepository
import com.jarvis.assistant.system.AlarmScheduler
import com.jarvis.assistant.util.toEpochMillis
import com.jarvis.assistant.util.toLocalDateTime
import org.json.JSONArray
import org.json.JSONObject
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/** CSV parsing/writing with RFC 4180 quoting. */
object Csv {
    fun escape(v: String): String =
        if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\"" else v

    fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { cell.append('"'); i++ } else inQuotes = false
                } else cell.append(c)
            } else when (c) {
                '"' -> inQuotes = true
                ',' -> { row.add(cell.toString()); cell.clear() }
                '\r' -> {}
                '\n' -> { row.add(cell.toString()); cell.clear(); rows.add(row); row = mutableListOf() }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString()); rows.add(row) }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }
}

@Singleton
class DataPortability @Inject constructor(
    private val llm: com.jarvis.assistant.ai.LlmEngine,
    private val models: com.jarvis.assistant.ai.ModelManager,
    private val aiSettings: com.jarvis.assistant.ai.AiSettingsRepository,
    private val db: JarvisDatabase,
    private val settings: SettingsRepository,
    private val alarms: AlarmScheduler,
    private val tasks: TaskRepository,
    private val finance: FinanceRepository,
    private val clock: Clock,
) {
    private val zone get() = clock.zone

    // ------------------------------------------------------------ CSV (transactions)

    suspend fun transactionsCsv(): String {
        val sb = StringBuilder("date,type,amount,category,note\n")
        for (t in db.transactions().all()) {
            sb.append(t.occurredAt.toLocalDateTime(zone).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)).append(',')
                .append(if (t.isIncome) "income" else "expense").append(',')
                .append(t.amount.toBigDecimal().stripTrailingZeros().toPlainString()).append(',')
                .append(Csv.escape(t.category)).append(',')
                .append(Csv.escape(t.note)).append('\n')
        }
        return sb.toString()
    }

    data class ImportResult(val imported: Int, val skipped: Int)

    /** Accepts the app's own export or any CSV with date, amount and category columns. */
    suspend fun importTransactionsCsv(text: String): ImportResult {
        val rows = Csv.parse(text)
        if (rows.isEmpty()) return ImportResult(0, 0)
        val header = rows.first().map { it.trim().lowercase() }
        val hasHeader = header.contains("amount")
        val col = { name: String, fallback: Int -> header.indexOf(name).takeIf { it >= 0 } ?: fallback }
        val iDate = if (hasHeader) col("date", 0) else 0
        val iType = if (hasHeader) header.indexOf("type") else 1
        val iAmount = if (hasHeader) col("amount", 2) else 2
        val iCat = if (hasHeader) col("category", 3) else 3
        val iNote = if (hasHeader) header.indexOf("note") else 4
        val known = finance.categoryNames().toMutableSet()
        val out = mutableListOf<TransactionEntity>()
        var skipped = 0
        for (r in rows.drop(if (hasHeader) 1 else 0)) {
            val amountRaw = r.getOrNull(iAmount)?.replace(Regex("[₹,\\s]"), "")?.toDoubleOrNull()
            val at = r.getOrNull(iDate)?.trim()?.let(::parseDate)
            if (amountRaw == null || at == null) { skipped++; continue }
            val typeCell = iType.takeIf { it >= 0 }?.let { r.getOrNull(it) }?.trim()?.lowercase()
            val isIncome = typeCell == "income" || typeCell == "credit"
            val category = r.getOrNull(iCat)?.trim().orEmpty().ifBlank { if (isIncome) "Income" else "Other" }
            if (!isIncome && category !in known) {
                finance.addCategory(category, FinanceRepository.PALETTE[known.size % FinanceRepository.PALETTE.size])
                known += category
            }
            out += TransactionEntity(
                amount = kotlin.math.abs(amountRaw), isIncome = isIncome,
                category = category, note = iNote.takeIf { it >= 0 }?.let { r.getOrNull(it) }.orEmpty(),
                occurredAt = at.toEpochMillis(zone),
            )
        }
        finance.insertAll(out)
        return ImportResult(out.size, skipped)
    }

    private fun parseDate(s: String): LocalDateTime? =
        runCatching { LocalDateTime.parse(s) }.getOrNull()
            ?: runCatching { LocalDate.parse(s).atTime(12, 0) }.getOrNull()
            ?: runCatching { LocalDate.parse(s, DateTimeFormatter.ofPattern("d/M/yyyy")).atTime(12, 0) }.getOrNull()
            ?: runCatching { LocalDate.parse(s, DateTimeFormatter.ofPattern("d-M-yyyy")).atTime(12, 0) }.getOrNull()

    // ------------------------------------------------------------ memory export

    suspend fun memoriesJson(): String = JSONArray().apply {
        db.memories().all().forEach { m ->
            put(JSONObject().put("text", m.text).put("category", m.category).put("createdAt", m.createdAt).put("updatedAt", m.updatedAt))
        }
    }.toString(2)

    // ------------------------------------------------------------ full backup

    suspend fun backupJson(): String {
        val root = JSONObject()
        root.put("format", "jarvis-backup")
        root.put("version", 1)
        root.put("exportedAt", clock.millis())
        root.put("tasks", JSONArray().apply {
            db.tasks().all().forEach {
                put(JSONObject().put("title", it.title).put("notes", it.notes).put("dueAt", it.dueAt ?: JSONObject.NULL)
                    .put("isReminder", it.isReminder).put("priority", it.priority).put("completed", it.completed)
                    .put("completedAt", it.completedAt ?: JSONObject.NULL).put("category", it.category)
                    .put("recurrence", it.recurrence).put("notify", it.notify).put("createdAt", it.createdAt))
            }
        })
        root.put("transactions", JSONArray().apply {
            db.transactions().all().forEach {
                put(JSONObject().put("amount", it.amount).put("isIncome", it.isIncome).put("category", it.category)
                    .put("note", it.note).put("occurredAt", it.occurredAt))
            }
        })
        root.put("categories", JSONArray().apply {
            db.categories().all().forEach { put(JSONObject().put("name", it.name).put("color", it.colorArgb).put("sortOrder", it.sortOrder)) }
        })
        root.put("budgets", JSONArray().apply {
            db.budgets().all().forEach { put(JSONObject().put("category", it.category).put("limit", it.monthlyLimit)) }
        })
        root.put("savings", JSONArray().apply {
            db.savings().all().forEach {
                put(JSONObject().put("name", it.name).put("target", it.target).put("saved", it.saved).put("deadline", it.deadline ?: JSONObject.NULL))
            }
        })
        root.put("notes", JSONArray().apply {
            db.notes().all().forEach {
                put(JSONObject().put("title", it.title).put("body", it.body).put("tags", it.tags).put("favorite", it.favorite)
                    .put("createdAt", it.createdAt).put("updatedAt", it.updatedAt))
            }
        })
        root.put("memories", JSONArray(memoriesJson()))
        root.put("tables", JSONObject().apply { PHASE2_TABLES.forEach { put(it, dumpTable(it)) } })
        return root.toString(2)
    }

    /** Generic row dump for the Phase 2 tables (ids kept so links between rows survive a restore). */
    private fun dumpTable(table: String): JSONArray {
        val out = JSONArray()
        db.query("SELECT * FROM `$table`", null).use { c ->
            while (c.moveToNext()) {
                val o = JSONObject()
                for (i in 0 until c.columnCount) {
                    val name = c.getColumnName(i)
                    when (c.getType(i)) {
                        android.database.Cursor.FIELD_TYPE_NULL -> o.put(name, JSONObject.NULL)
                        android.database.Cursor.FIELD_TYPE_INTEGER -> o.put(name, c.getLong(i))
                        android.database.Cursor.FIELD_TYPE_FLOAT -> o.put(name, c.getDouble(i))
                        else -> o.put(name, c.getString(i))
                    }
                }
                out.put(o)
            }
        }
        return out
    }

    private fun restoreTable(table: String, rows: JSONArray) {
        val w = db.openHelper.writableDatabase
        for (i in 0 until rows.length()) {
            val o = rows.getJSONObject(i)
            val cv = android.content.ContentValues()
            o.keys().forEach { k ->
                when (val v = o.get(k)) {
                    JSONObject.NULL -> cv.putNull(k)
                    is Int -> cv.put(k, v.toLong())
                    is Long -> cv.put(k, v)
                    is Double -> cv.put(k, v)
                    is Boolean -> cv.put(k, if (v) 1L else 0L)
                    else -> cv.put(k, v.toString())
                }
            }
            w.insert("`$table`", android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE, cv)
        }
    }

    /** Replaces all local data with the backup's contents. */
    suspend fun restoreJson(text: String): Int {
        val root = JSONObject(text)
        require(root.optString("format") == "jarvis-backup") { "This file is not a JARVIS backup." }
        var count = 0
        fun JSONObject.optLongOrNull(k: String) = if (isNull(k) || !has(k)) null else getLong(k)
        db.withTransaction {
            clearTables()
            root.optJSONArray("categories")?.let { a ->
                db.categories().insertAll((0 until a.length()).map { a.getJSONObject(it) }.map { CategoryEntity(it.getString("name"), it.getLong("color"), it.optInt("sortOrder")) })
            }
            root.optJSONArray("tasks")?.let { a ->
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    db.tasks().insert(TaskEntity(title = o.getString("title"), notes = o.optString("notes"), dueAt = o.optLongOrNull("dueAt"),
                        isReminder = o.optBoolean("isReminder"), priority = o.optInt("priority", 1), completed = o.optBoolean("completed"),
                        completedAt = o.optLongOrNull("completedAt"), category = o.optString("category"), recurrence = o.optString("recurrence", "NONE"),
                        notify = o.optBoolean("notify", true), createdAt = o.optLong("createdAt", clock.millis())))
                    count++
                }
            }
            root.optJSONArray("transactions")?.let { a ->
                db.transactions().insertAll((0 until a.length()).map { a.getJSONObject(it) }.map {
                    TransactionEntity(amount = it.getDouble("amount"), isIncome = it.getBoolean("isIncome"), category = it.getString("category"),
                        note = it.optString("note"), occurredAt = it.getLong("occurredAt"))
                })
                count += a.length()
            }
            root.optJSONArray("budgets")?.let { a ->
                for (i in 0 until a.length()) a.getJSONObject(i).let { db.budgets().upsert(BudgetEntity(it.getString("category"), it.getDouble("limit"))) }
            }
            root.optJSONArray("savings")?.let { a ->
                for (i in 0 until a.length()) a.getJSONObject(i).let {
                    db.savings().upsert(SavingsGoalEntity(name = it.getString("name"), target = it.getDouble("target"), saved = it.optDouble("saved", 0.0), deadline = it.optLongOrNull("deadline")))
                }
            }
            root.optJSONArray("notes")?.let { a ->
                for (i in 0 until a.length()) a.getJSONObject(i).let {
                    db.notes().insert(NoteEntity(title = it.getString("title"), body = it.optString("body"), tags = it.optString("tags"),
                        favorite = it.optBoolean("favorite"), createdAt = it.optLong("createdAt"), updatedAt = it.optLong("updatedAt")))
                    count++
                }
            }
            root.optJSONObject("tables")?.let { t -> PHASE2_TABLES.forEach { name -> t.optJSONArray(name)?.let { restoreTable(name, it); count += it.length() } } }
            root.optJSONArray("memories")?.let { a ->
                for (i in 0 until a.length()) a.getJSONObject(i).let {
                    db.memories().insert(MemoryEntity(text = it.getString("text"), category = it.optString("category", "General"),
                        createdAt = it.optLong("createdAt"), updatedAt = it.optLong("updatedAt")))
                    count++
                }
            }
        }
        finance.seedCategoriesIfEmpty()
        tasks.rescheduleAll()
        return count
    }

    private suspend fun clearTables() {
        db.tasks().all().forEach { alarms.cancelTask(it.id) }
        db.tasks().clear(); db.transactions().clear(); db.budgets().clear(); db.savings().clear()
        db.notes().clear(); db.memories().clear(); db.chat().clear(); db.focus().clear()
        db.categories().all().forEach { db.categories().delete(it.name) }
        // Children before parents because of foreign keys.
        PHASE2_TABLES.reversed().forEach { db.openHelper.writableDatabase.execSQL("DELETE FROM `$it`") }
    }

    companion object {
        /** Parents first, so a restore satisfies foreign keys. */
        val PHASE2_TABLES = listOf(
            "projects", "milestones", "learning_items", "snippets", "bookmarks", "api_requests",
            "habits", "habit_logs", "health_logs", "trips", "checklist_items", "trip_journal",
            "vehicle_logs", "automations", "automation_runs",
        )
    }

    /** Permanently deletes every record and setting stored by the app. */
    suspend fun deleteEverything() {
        llm.unload()
        models.deleteAll()
        aiSettings.clear()
        db.withTransaction { clearTables() }
        alarms.cancelFocus()
        settings.clearAll()
        finance.seedCategoriesIfEmpty()
    }
}
