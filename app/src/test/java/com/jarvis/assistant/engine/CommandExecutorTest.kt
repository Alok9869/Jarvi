package com.jarvis.assistant.engine

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

/** In-memory backend used to test the executor's deterministic logic. */
class FakeBackend(private val clock: Clock) : AssistantBackend {
    data class Tx(val id: Long, val amount: Double, val income: Boolean, val category: String, val note: String?, val at: LocalDateTime)
    val tasks = mutableListOf<TaskInfo>()
    val txs = mutableListOf<Tx>()
    val memories = mutableListOf<Pair<Long, String>>()
    val budgets = mutableMapOf<String, Double>()
    var focusEnd: LocalDateTime? = null
    private var nextId = 1L

    override suspend fun addReminder(title: String, at: LocalDateTime) = nextId++.also { tasks += TaskInfo(it, title, at, true, 1, false) }
    override suspend fun addTask(title: String, due: LocalDateTime?, priority: Int) = nextId++.also { tasks += TaskInfo(it, title, due, false, priority, false) }
    override suspend fun addTransaction(amount: Double, isIncome: Boolean, category: String, note: String?, at: LocalDateTime) =
        nextId++.also { txs += Tx(it, amount, isIncome, category, note, at) }
    override suspend fun categories() = Categories.defaults
    override suspend fun spending(from: LocalDateTime, to: LocalDateTime, category: String?) =
        txs.filter { !it.income && !it.at.isBefore(from) && it.at.isBefore(to) && (category == null || it.category == category) }.sumOf { it.amount }
    override suspend fun income(from: LocalDateTime, to: LocalDateTime) = txs.filter { it.income }.sumOf { it.amount }
    override suspend fun budgetFor(category: String, month: YearMonth) = budgets[category]
    override suspend fun budgets(month: YearMonth) = budgets.toMap()
    override suspend fun itemsOn(date: LocalDate) = tasks.filter { it.due?.toLocalDate() == date }
    override suspend fun upcoming(from: LocalDateTime, to: LocalDateTime) = tasks.filter { !it.completed && it.due != null && !it.due.isBefore(from) && it.due.isBefore(to) }
    override suspend fun overdue(now: LocalDateTime) = tasks.filter { !it.completed && !it.isReminder && it.due != null && it.due.isBefore(now) }
    override suspend fun openTasks(limit: Int) = tasks.filter { !it.completed }.take(limit)
    override suspend fun completedOn(date: LocalDate) = tasks.filter { it.completed }
    override suspend fun findOpenTasks(query: String) = tasks.filter { !it.completed && it.title.contains(query, true) }
    override suspend fun completeTask(id: Long) { tasks.replaceAll { if (it.id == id) it.copy(completed = true) else it } }
    override suspend fun startFocus(minutes: Int, label: String?) = LocalDateTime.now(clock).plusMinutes(minutes.toLong()).also { focusEnd = it }
    override suspend fun stopFocus() = (focusEnd != null).also { focusEnd = null }
    override suspend fun focusMinutesOn(date: LocalDate) = 0
    override suspend fun remember(fact: String) = nextId++.also { memories += it to fact }
    override suspend fun recall(query: String?) = memories.map { it.second }.filter { query == null || it.contains(query, true) }
    override suspend fun addNote(text: String) = nextId++
    override suspend fun searchNotes(query: String) = emptyList<NoteInfo>()
    override suspend fun undo(action: UndoAction): Boolean = when (action) {
        is UndoAction.Task -> tasks.removeIf { it.id == action.id }
        is UndoAction.Transaction -> txs.removeIf { it.id == action.id }
        is UndoAction.Memory -> memories.removeIf { it.first == action.id }
        is UndoAction.Note -> true
    }
    override suspend fun userName() = "Arjun"
}

class CommandExecutorTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 21, 10, 0).atZone(zone).toInstant(), zone)
    private val parser = IntentParser(clock)
    private val backend = FakeBackend(clock)
    private val exec = CommandExecutor(backend, clock)
    private var ctx = ConversationContext()

    private fun say(s: String): AssistantReply = runBlocking {
        val intent = parser.parse(s, ctx)
        val reply = exec.execute(intent, ctx)
        ctx = ConversationContext(intent, reply.undo ?: ctx.lastUndo)
        reply
    }

    @Test fun expenseAndBudgetMath() {
        backend.budgets["Petrol"] = 3000.0
        val r = say("add 500 rupees for petrol")
        assertEquals(Outcome.SUCCESS, r.outcome)
        assertTrue(r.text, r.text.contains("₹2,500 left"))
        say("spent 700 on fuel")
        val b = say("how much is left in my petrol budget")
        assertTrue(b.text, b.text.startsWith("₹1,800 is left"))
        val total = say("how much have I spent this month")
        assertTrue(total.text, total.text.contains("₹1,200"))
    }

    @Test fun undoRemovesLastExpense() {
        say("add 350 rupees for food")
        assertEquals(1, backend.txs.size)
        say("undo")
        assertEquals(0, backend.txs.size)
    }

    @Test fun reminderFlowAndSchedule() {
        val ask = say("remind me to study java")
        assertTrue(ask.text.startsWith("When should I remind you"))
        val ok = say("at 8 pm")
        assertEquals(Outcome.SUCCESS, ok.outcome)
        val s = say("what's my schedule today")
        assertTrue(s.text, s.text.contains("1 item"))
        assertTrue(s.details.first(), s.details.first().contains("8:00 PM"))
    }

    @Test fun pastReminderRejected() {
        val r = say("remind me to wake up at 9 am today")
        assertEquals(Outcome.ERROR, r.outcome)
    }

    @Test fun completeTaskByVoice() {
        say("create a task to learn kafka")
        val r = say("mark learn kafka as done")
        assertEquals(Outcome.SUCCESS, r.outcome)
        assertTrue(backend.tasks.single().completed)
    }

    @Test fun morningBriefingUsesRealData() {
        say("remind me to call the bank at 4 pm")
        val r = say("give me my morning briefing")
        assertTrue(r.text, r.text.startsWith("Good morning, Arjun"))
        assertTrue(r.text, r.text.contains("1 item today"))
    }

    @Test fun unavailableSectionIsHonest() {
        val r = say("open my developer workspace")
        assertTrue(r.text.contains("isn't part of this build"))
        assertEquals(null, r.navigateTo)
    }
}
