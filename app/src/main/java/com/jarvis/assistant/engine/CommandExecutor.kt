package com.jarvis.assistant.engine

import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

data class TaskInfo(
    val id: Long,
    val title: String,
    val due: LocalDateTime?,
    val isReminder: Boolean,
    val priority: Int,
    val completed: Boolean,
)

data class NoteInfo(val id: Long, val title: String, val snippet: String)

/**
 * The validated tool registry. These are the only actions the assistant (and, in a later phase,
 * an on-device model) can take. Each is a narrow, typed operation; there is no raw SQL,
 * shell, file or external-app access.
 */
interface AssistantBackend {
    suspend fun addReminder(title: String, at: LocalDateTime): Long
    suspend fun addTask(title: String, due: LocalDateTime?, priority: Int): Long
    suspend fun addTransaction(amount: Double, isIncome: Boolean, category: String, note: String?, at: LocalDateTime): Long
    suspend fun categories(): List<String>
    suspend fun spending(from: LocalDateTime, to: LocalDateTime, category: String?): Double
    suspend fun income(from: LocalDateTime, to: LocalDateTime): Double
    suspend fun budgetFor(category: String, month: YearMonth): Double?
    suspend fun budgets(month: YearMonth): Map<String, Double>
    suspend fun itemsOn(date: LocalDate): List<TaskInfo>
    suspend fun upcoming(from: LocalDateTime, to: LocalDateTime): List<TaskInfo>
    suspend fun overdue(now: LocalDateTime): List<TaskInfo>
    suspend fun openTasks(limit: Int): List<TaskInfo>
    suspend fun completedOn(date: LocalDate): List<TaskInfo>
    suspend fun findOpenTasks(query: String): List<TaskInfo>
    suspend fun completeTask(id: Long)
    suspend fun startFocus(minutes: Int, label: String?): LocalDateTime
    suspend fun stopFocus(): Boolean
    suspend fun focusMinutesOn(date: LocalDate): Int
    suspend fun remember(fact: String): Long
    suspend fun recall(query: String?): List<String>
    suspend fun addNote(text: String): Long
    suspend fun searchNotes(query: String): List<NoteInfo>
    suspend fun undo(action: UndoAction): Boolean
    suspend fun userName(): String?
}

enum class Outcome { SUCCESS, INFO, ERROR }

data class AssistantReply(
    val text: String,
    val outcome: Outcome = Outcome.INFO,
    val navigateTo: Section? = null,
    val undo: UndoAction? = null,
    /** Lines shown as a list under the reply (schedule items, search results, ...). */
    val details: List<String> = emptyList(),
)

class CommandExecutor(
    private val backend: AssistantBackend,
    private val clock: Clock,
) {
    private val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val dayFmt = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)
    private val shortDayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

    private fun now(): LocalDateTime = LocalDateTime.now(clock)

    suspend fun execute(intent: AssistantIntent, context: ConversationContext): AssistantReply = try {
        run(intent, context)
    } catch (e: Exception) {
        AssistantReply("Something went wrong while doing that: ${e.message ?: e.javaClass.simpleName}.", Outcome.ERROR)
    }

    private suspend fun run(intent: AssistantIntent, context: ConversationContext): AssistantReply = when (intent) {
        is AssistantIntent.AddReminder -> addReminder(intent)
        is AssistantIntent.CreateTask -> {
            val id = backend.addTask(intent.title, intent.due, intent.priority)
            val due = intent.due?.let { " due ${describe(it)}" } ?: ""
            val pr = when (intent.priority) { 2 -> " High priority."; 0 -> " Low priority."; else -> "" }
            AssistantReply("Task created: ${intent.title}$due.$pr", Outcome.SUCCESS, undo = UndoAction.Task(id))
        }
        is AssistantIntent.AddExpense -> addExpense(intent)
        is AssistantIntent.AddIncome -> {
            val at = now()
            val id = backend.addTransaction(intent.amount, true, "Income", intent.source, at)
            AssistantReply("Recorded income of ${Money.format(intent.amount)}${intent.source?.let { " from $it" } ?: ""}.", Outcome.SUCCESS, undo = UndoAction.Transaction(id))
        }
        is AssistantIntent.SpendingQuery -> spending(intent)
        is AssistantIntent.BudgetRemaining -> budget(intent)
        is AssistantIntent.ShowSchedule -> schedule(intent.date)
        AssistantIntent.UpcomingDeadlines -> deadlines()
        is AssistantIntent.StartFocus -> {
            val end = backend.startFocus(intent.minutes, intent.label)
            AssistantReply("Focus timer started for ${intent.minutes} minutes${intent.label?.let { " on $it" } ?: ""}. I'll notify you at ${end.format(timeFmt)}.", Outcome.SUCCESS)
        }
        AssistantIntent.StopFocus ->
            if (backend.stopFocus()) AssistantReply("Focus timer stopped.", Outcome.SUCCESS)
            else AssistantReply("There's no focus timer running.")
        is AssistantIntent.Remember -> {
            val id = backend.remember(intent.fact)
            AssistantReply("I'll remember that: ${intent.fact}. You can review or delete it in Memory.", Outcome.SUCCESS, undo = UndoAction.Memory(id))
        }
        is AssistantIntent.Recall -> recall(intent)
        is AssistantIntent.Briefing -> if (intent.kind == BriefingKind.MORNING) morningBriefing() else eveningBriefing()
        is AssistantIntent.OpenSection ->
            if (intent.section.available) AssistantReply("Opening ${intent.section.title}.", navigateTo = intent.section)
            else AssistantReply("The ${intent.section.title} isn't part of this build yet. It's planned for the next phase.")
        is AssistantIntent.CompleteTask -> completeTask(intent)
        is AssistantIntent.CreateNote -> {
            val id = backend.addNote(intent.text)
            AssistantReply("Note saved.", Outcome.SUCCESS, undo = UndoAction.Note(id))
        }
        is AssistantIntent.SearchNotes -> {
            val hits = backend.searchNotes(intent.query)
            if (hits.isEmpty()) AssistantReply("I found no notes matching \"${intent.query}\".")
            else AssistantReply("I found ${plural(hits.size, "note")} matching \"${intent.query}\".", details = hits.take(8).map { "${it.title} — ${it.snippet}" })
        }
        AssistantIntent.TellTime -> AssistantReply("It's ${now().format(timeFmt)}.")
        AssistantIntent.TellDate -> AssistantReply("Today is ${now().format(dayFmt)}, ${now().year}.")
        AssistantIntent.Greeting -> AssistantReply("${greeting()}. How can I help? You can ask for your morning briefing.")
        AssistantIntent.Help -> AssistantReply(
            "Here are some things you can say.",
            details = listOf(
                "Remind me to study Java at 8 PM",
                "Create a task to learn Kafka by Friday",
                "Add 500 rupees for petrol",
                "How much have I spent this month?",
                "How much is left in my petrol budget?",
                "What's my schedule today?",
                "Start a 45 minute focus timer",
                "Remember that I have an interview tomorrow",
                "Take a note: buy chain lube",
                "Give me my morning briefing",
                "Undo",
            ),
        )
        AssistantIntent.Thanks -> AssistantReply("You're welcome.")
        AssistantIntent.Undo -> {
            val u = context.lastUndo
            if (u == null) AssistantReply("There's nothing I can undo right now.")
            else if (backend.undo(u)) AssistantReply("Done, I've undone that.", Outcome.SUCCESS)
            else AssistantReply("I couldn't undo that; it may already be gone.", Outcome.ERROR)
        }
        is AssistantIntent.Unknown -> AssistantReply(
            "I didn't catch a command in that. Try \"remind me to…\", \"add 200 rupees for food\", or say \"help\".",
            Outcome.ERROR,
        )
    }

    private suspend fun addReminder(i: AssistantIntent.AddReminder): AssistantReply {
        val at = i.at ?: return AssistantReply("When should I remind you to ${i.text.replaceFirstChar { it.lowercase() }}?")
        if (!at.isAfter(now())) return AssistantReply("That time has already passed. When should I remind you?", Outcome.ERROR)
        val id = backend.addReminder(i.text, at)
        return AssistantReply("Reminder set: ${i.text}, ${describe(at)}.", Outcome.SUCCESS, undo = UndoAction.Task(id))
    }

    private suspend fun addExpense(i: AssistantIntent.AddExpense): AssistantReply {
        val cats = backend.categories()
        val category = i.category?.let { c -> cats.firstOrNull { it.equals(c, true) } } ?: "Other"
        val date = i.date ?: now().toLocalDate()
        val at = if (date == now().toLocalDate()) now() else LocalDateTime.of(date, LocalTime.NOON)
        val id = backend.addTransaction(i.amount, false, category, i.note, at)
        val sb = StringBuilder("Added ${Money.format(i.amount)} for ${category.lowercase()}")
        if (i.date != null && i.date != now().toLocalDate()) sb.append(" on ${date.format(shortDayFmt)}")
        sb.append('.')
        val month = YearMonth.from(date)
        backend.budgetFor(category, month)?.let { limit ->
            val spent = backend.spending(month.atDay(1).atStartOfDay(), month.plusMonths(1).atDay(1).atStartOfDay(), category)
            val left = limit - spent
            if (left >= 0) sb.append(" ${Money.format(left)} left in your ${category.lowercase()} budget.")
            else sb.append(" You're ${Money.format(-left)} over your ${category.lowercase()} budget.")
        }
        return AssistantReply(sb.toString(), Outcome.SUCCESS, undo = UndoAction.Transaction(id))
    }

    fun range(period: Period): Pair<LocalDateTime, LocalDateTime> {
        val today = now().toLocalDate()
        val (from, to) = when (period) {
            Period.TODAY -> today to today.plusDays(1)
            Period.YESTERDAY -> today.minusDays(1) to today
            Period.THIS_WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { it to it.plusWeeks(1) }
            Period.LAST_WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1).let { it to it.plusWeeks(1) }
            Period.THIS_MONTH -> today.withDayOfMonth(1).let { it to it.plusMonths(1) }
            Period.LAST_MONTH -> today.withDayOfMonth(1).minusMonths(1).let { it to it.plusMonths(1) }
        }
        return from.atStartOfDay() to to.atStartOfDay()
    }

    private suspend fun spending(i: AssistantIntent.SpendingQuery): AssistantReply {
        val (from, to) = range(i.period)
        val total = backend.spending(from, to, i.category)
        val what = i.category?.let { " on ${it.lowercase()}" } ?: ""
        if (total == 0.0) return AssistantReply("You haven't recorded any spending$what ${i.period.label}.")
        val sb = StringBuilder("You've spent ${Money.format(total)}$what ${i.period.label}.")
        if (i.period == Period.THIS_MONTH && i.category == null) {
            val (lf, lt) = range(Period.LAST_MONTH)
            val dayOfMonth = now().dayOfMonth
            val lastSamePoint = backend.spending(lf, minOf(lf.plusDays(dayOfMonth.toLong()), lt), null)
            if (lastSamePoint > 0) {
                val diff = total - lastSamePoint
                sb.append(if (diff >= 0) " That's ${Money.format(diff)} more than at this point last month." else " That's ${Money.format(-diff)} less than at this point last month.")
            }
        }
        return AssistantReply(sb.toString())
    }

    private suspend fun budget(i: AssistantIntent.BudgetRemaining): AssistantReply {
        val month = YearMonth.from(now())
        val from = month.atDay(1).atStartOfDay()
        val to = month.plusMonths(1).atDay(1).atStartOfDay()
        if (i.category != null) {
            val limit = backend.budgetFor(i.category, month)
                ?: return AssistantReply("You haven't set a ${i.category.lowercase()} budget for this month. You can set one in Finance.", navigateTo = null)
            val spent = backend.spending(from, to, i.category)
            val left = limit - spent
            return if (left >= 0) AssistantReply("${Money.format(left)} is left in your ${i.category.lowercase()} budget. You've used ${Money.format(spent)} of ${Money.format(limit)}.")
            else AssistantReply("You're ${Money.format(-left)} over your ${i.category.lowercase()} budget of ${Money.format(limit)}.", Outcome.ERROR)
        }
        val all = backend.budgets(month)
        if (all.isEmpty()) return AssistantReply("You haven't set any budgets for this month yet. You can add them in Finance.")
        val lines = all.map { (cat, limit) ->
            val spent = backend.spending(from, to, cat)
            "$cat: ${Money.format(spent)} of ${Money.format(limit)}" + if (spent > limit) " (over)" else ""
        }
        return AssistantReply("Here's your budget status for ${month.month.name.lowercase().replaceFirstChar { it.uppercase() }}.", details = lines)
    }

    private suspend fun schedule(date: LocalDate): AssistantReply {
        val items = backend.itemsOn(date).sortedBy { it.due }
        val dayName = describeDay(date)
        if (items.isEmpty()) return AssistantReply("You have nothing scheduled $dayName.")
        val lines = items.map { line(it) }
        return AssistantReply("You have ${plural(items.size, "item")} $dayName.", details = lines, navigateTo = null)
    }

    private suspend fun deadlines(): AssistantReply {
        val n = now()
        val overdue = backend.overdue(n)
        val upcoming = backend.upcoming(n, n.plusDays(7)).filter { !it.isReminder }
        if (overdue.isEmpty() && upcoming.isEmpty()) return AssistantReply("No deadlines in the next 7 days, and nothing overdue.")
        val lines = overdue.map { "Overdue: ${it.title} (${it.due?.let(::describe) ?: ""})" } +
            upcoming.map { "${it.title} — ${describe(it.due!!)}" }
        val head = buildString {
            if (overdue.isNotEmpty()) append("${plural(overdue.size, "task")} overdue. ")
            if (upcoming.isNotEmpty()) append("${plural(upcoming.size, "deadline")} in the next 7 days.")
        }.trim()
        return AssistantReply(head, if (overdue.isNotEmpty()) Outcome.ERROR else Outcome.INFO, details = lines)
    }

    private suspend fun recall(i: AssistantIntent.Recall): AssistantReply {
        val items = backend.recall(i.query)
        if (items.isEmpty()) return AssistantReply(
            if (i.query == null) "You haven't asked me to remember anything yet. Say \"remember that…\"."
            else "I don't have anything saved about ${i.query}.",
        )
        return AssistantReply(
            if (i.query == null) "Here's what you've asked me to remember." else "Here's what I have about ${i.query}.",
            details = items.take(10),
        )
    }

    private suspend fun completeTask(i: AssistantIntent.CompleteTask): AssistantReply {
        val matches = backend.findOpenTasks(i.query)
        return when {
            matches.isEmpty() -> AssistantReply("I couldn't find an open task matching \"${i.query}\".", Outcome.ERROR)
            matches.size == 1 -> {
                backend.completeTask(matches[0].id)
                AssistantReply("Marked \"${matches[0].title}\" as done.", Outcome.SUCCESS)
            }
            else -> {
                val exact = matches.firstOrNull { it.title.equals(i.query, ignoreCase = true) }
                if (exact != null) {
                    backend.completeTask(exact.id)
                    AssistantReply("Marked \"${exact.title}\" as done.", Outcome.SUCCESS)
                } else AssistantReply("Several tasks match. Which one?", details = matches.take(6).map { it.title })
            }
        }
    }

    suspend fun morningBriefing(): AssistantReply {
        val n = now()
        val today = n.toLocalDate()
        val name = backend.userName()?.takeIf { it.isNotBlank() }
        val items = backend.itemsOn(today).filter { !it.completed }.sortedBy { it.due }
        val overdue = backend.overdue(n.toLocalDate().atStartOfDay())
        val deadlines = backend.upcoming(today.plusDays(1).atStartOfDay(), today.plusDays(4).atStartOfDay()).filter { !it.isReminder }
        val important = backend.openTasks(50).filter { it.priority == 2 && (it.due == null || it.due.toLocalDate() != today) }.take(3)
        val sb = StringBuilder("${greeting()}${name?.let { ", $it" } ?: ""}. Today is ${today.format(dayFmt)}.")
        sb.append(if (items.isEmpty()) " Nothing is scheduled today." else " You have ${plural(items.size, "item")} today.")
        if (overdue.isNotEmpty()) sb.append(" ${plural(overdue.size, "task")} overdue.")
        if (deadlines.isNotEmpty()) sb.append(" ${plural(deadlines.size, "deadline")} in the next three days.")
        if (important.isNotEmpty()) sb.append(" Top priority: ${important.first().title}.")
        val details = items.map { line(it) } +
            overdue.map { "Overdue: ${it.title}" } +
            deadlines.map { "Due ${describe(it.due!!)}: ${it.title}" } +
            important.map { "High priority: ${it.title}" }
        return AssistantReply(sb.toString(), details = details.distinct())
    }

    suspend fun eveningBriefing(): AssistantReply {
        val n = now()
        val today = n.toLocalDate()
        val done = backend.completedOn(today)
        val remaining = backend.itemsOn(today).filter { !it.completed }
        val (from, to) = range(Period.TODAY)
        val spent = backend.spending(from, to, null)
        val focus = backend.focusMinutesOn(today)
        val tomorrow = backend.itemsOn(today.plusDays(1)).sortedBy { it.due }
        val sb = StringBuilder("Here's your evening summary.")
        sb.append(" You completed ${plural(done.size, "task")}")
        sb.append(if (remaining.isEmpty()) " and nothing is left for today." else ", and ${remaining.size} ${if (remaining.size == 1) "is" else "are"} still open.")
        sb.append(if (spent > 0) " You spent ${Money.format(spent)} today." else " No spending recorded today.")
        if (focus > 0) sb.append(" You focused for $focus minutes.")
        sb.append(if (tomorrow.isEmpty()) " Tomorrow is clear." else " Tomorrow you have ${plural(tomorrow.size, "item")}.")
        val details = done.map { "Done: ${it.title}" } + remaining.map { "Open: ${it.title}" } + tomorrow.map { "Tomorrow: ${line(it)}" }
        return AssistantReply(sb.toString(), details = details)
    }

    // ---------------------------------------------------------------- formatting

    fun greeting(): String = when (now().hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Hello"
    }

    private fun line(t: TaskInfo): String {
        val time = t.due?.toLocalTime()?.takeIf { it != LocalTime.of(23, 59) }?.format(timeFmt)
        val kind = if (t.isReminder) "Reminder" else "Task"
        return listOfNotNull(time, "$kind: ${t.title}").joinToString(" · ")
    }

    fun describe(at: LocalDateTime): String {
        val day = describeDay(at.toLocalDate())
        return if (at.toLocalTime() == LocalTime.of(23, 59)) day else "$day at ${at.format(timeFmt)}"
    }

    private fun describeDay(d: LocalDate): String {
        val today = now().toLocalDate()
        return when (d) {
            today -> "today"
            today.plusDays(1) -> "tomorrow"
            today.minusDays(1) -> "yesterday"
            else -> if (d.isAfter(today) && d.isBefore(today.plusDays(7))) "on ${d.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }}" else "on ${d.format(shortDayFmt)}"
        }
    }

    private fun plural(n: Int, word: String) = "$n $word${if (n == 1) "" else "s"}"
}
