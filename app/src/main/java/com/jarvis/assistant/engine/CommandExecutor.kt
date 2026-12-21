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

data class ProjectInfo(val name: String, val status: String, val milestonesDone: Int, val milestonesTotal: Int, val deadline: LocalDate?)

/** Sections the user can switch on or off for each briefing. */
object BriefingSections {
    const val SCHEDULE = "schedule"
    const val OVERDUE = "overdue"
    const val DEADLINES = "deadlines"
    const val PRIORITY = "priority"
    const val HABITS = "habits"
    const val STUDY = "study"
    const val COMPLETED = "completed"
    const val EXPENSES = "expenses"
    const val FOCUS = "focus"
    const val TOMORROW = "tomorrow"
    val MORNING = listOf(SCHEDULE, OVERDUE, DEADLINES, PRIORITY, HABITS, STUDY)
    val EVENING = listOf(COMPLETED, EXPENSES, STUDY, FOCUS, HABITS, TOMORROW)
    val ALL = (MORNING + EVENING).toSet()
}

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
    suspend fun startFocus(minutes: Int, label: String?, pomodoro: Boolean = false): LocalDateTime
    suspend fun stopFocus(): Boolean
    suspend fun focusMinutesOn(date: LocalDate): Int
    suspend fun remember(fact: String): Long
    suspend fun recall(query: String?): List<String>
    suspend fun addNote(text: String): Long
    suspend fun searchNotes(query: String): List<NoteInfo>
    suspend fun undo(action: UndoAction): Boolean
    suspend fun userName(): String?

    // Phase 2
    suspend fun briefingSections(): Set<String> = BriefingSections.ALL
    suspend fun logHealth(type: HealthType, value: Double?, text: String, at: LocalDateTime): Long
    suspend fun markHabit(name: String, date: LocalDate): String?
    suspend fun habitStatus(date: LocalDate): List<Pair<String, Boolean>>
    suspend fun logFuel(amount: Double?, liters: Double?, odometerKm: Double?, at: LocalDateTime): Long
    suspend fun logOdometer(km: Double, at: LocalDateTime): Long
    suspend fun nextServiceDueKm(): Double?
    suspend fun addLearning(track: LearningTrack, title: String, difficulty: String): Long
    suspend fun studyInProgress(): List<String>
    suspend fun studyCompletedOn(date: LocalDate): Int
    suspend fun projects(): List<ProjectInfo>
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
            val end = backend.startFocus(intent.minutes, intent.label, intent.pomodoro)
            if (intent.pomodoro) AssistantReply("Pomodoro started: ${intent.minutes} minutes of focus, then a short break. Four rounds, with a longer break after the fourth. First round ends at ${end.format(timeFmt)}.", Outcome.SUCCESS)
            else AssistantReply("Focus timer started for ${intent.minutes} minutes${intent.label?.let { " on $it" } ?: ""}. I'll notify you at ${end.format(timeFmt)}.", Outcome.SUCCESS)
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
                "Start a pomodoro",
                "I worked out for 30 minutes / I slept 7 hours",
                "Mark habit meditation done",
                "Log fuel 500 rupees 4 litres at 12400 km",
                "Add DSA problem two sum easy",
                "Show my projects / Weekly finance summary",
                "Open my developer workspace",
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
        is AssistantIntent.LogHealth -> logHealth(intent)
        is AssistantIntent.HabitDone -> {
            val matched = backend.markHabit(intent.name, now().toLocalDate())
            if (matched != null) AssistantReply("Marked $matched done for today.", Outcome.SUCCESS)
            else AssistantReply("I couldn't find a habit called \"${intent.name}\". You can add habits in Lifestyle.", Outcome.ERROR)
        }
        is AssistantIntent.LogFuel -> {
            val id = backend.logFuel(intent.amount, intent.liters, intent.odometerKm, now())
            val parts = listOfNotNull(
                intent.amount?.let { Money.format(it) },
                intent.liters?.let { "${trim(it)} L" },
                intent.odometerKm?.let { "at ${trim(it)} km" },
            )
            val sb = StringBuilder("Fuel logged" + if (parts.isEmpty()) "." else ": ${parts.joinToString(", ")}.")
            if (intent.amount != null) sb.append(" Also added to your petrol expenses.")
            if (intent.amount != null && intent.liters != null && intent.liters > 0) sb.append(" That's ${Money.format(intent.amount / intent.liters)} per litre.")
            serviceWarning(intent.odometerKm)?.let { sb.append(" ").append(it) }
            AssistantReply(sb.toString(), Outcome.SUCCESS, undo = UndoAction.Vehicle(id))
        }
        is AssistantIntent.LogOdometer -> {
            val id = backend.logOdometer(intent.km, now())
            AssistantReply("Odometer recorded at ${trim(intent.km)} km." + (serviceWarning(intent.km)?.let { " $it" } ?: ""), Outcome.SUCCESS, undo = UndoAction.Vehicle(id))
        }
        is AssistantIntent.AddLearning -> {
            val id = backend.addLearning(intent.track, intent.title, intent.difficulty)
            val diff = intent.difficulty.takeIf { it.isNotBlank() }?.let { " (${it.lowercase()})" } ?: ""
            AssistantReply("Added \"${intent.title}\"$diff to your ${intent.track.label} tracker.", Outcome.SUCCESS, undo = UndoAction.Learning(id))
        }
        AssistantIntent.GenerateUuid -> {
            val u = java.util.UUID.randomUUID().toString()
            AssistantReply("Here's a new UUID. You can copy it from the Developer tools too.", details = listOf(u))
        }
        AssistantIntent.FinanceSummary -> financeSummary()
        AssistantIntent.ProjectStatus -> {
            val ps = backend.projects().filter { it.status != "DONE" }
            if (ps.isEmpty()) AssistantReply("You have no active projects. Add one in the Developer workspace.")
            else AssistantReply(
                "You have ${plural(ps.size, "active project")}.",
                details = ps.map { p ->
                    val ms = if (p.milestonesTotal > 0) "${p.milestonesDone}/${p.milestonesTotal} milestones" else "no milestones"
                    val dl = p.deadline?.let { " · due ${describeDay(it)}" } ?: ""
                    "${p.name} — $ms$dl" + if (p.status == "PAUSED") " (paused)" else ""
                },
            )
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
            matches.isEmpty() -> backend.markHabit(i.query, now().toLocalDate())
                ?.let { AssistantReply("Marked $it done for today.", Outcome.SUCCESS) }
                ?: AssistantReply("I couldn't find an open task matching \"${i.query}\".", Outcome.ERROR)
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
        val on = backend.briefingSections()
        val name = backend.userName()?.takeIf { it.isNotBlank() }
        val sb = StringBuilder("${greeting()}${name?.let { ", $it" } ?: ""}. Today is ${today.format(dayFmt)}.")
        val details = mutableListOf<String>()
        if (BriefingSections.SCHEDULE in on) {
            val items = backend.itemsOn(today).filter { !it.completed }.sortedBy { it.due }
            sb.append(if (items.isEmpty()) " Nothing is scheduled today." else " You have ${plural(items.size, "item")} today.")
            details += items.map { line(it) }
        }
        if (BriefingSections.OVERDUE in on) {
            val overdue = backend.overdue(today.atStartOfDay())
            if (overdue.isNotEmpty()) sb.append(" ${plural(overdue.size, "task")} overdue.")
            details += overdue.map { "Overdue: ${it.title}" }
        }
        if (BriefingSections.DEADLINES in on) {
            val deadlines = backend.upcoming(today.plusDays(1).atStartOfDay(), today.plusDays(4).atStartOfDay()).filter { !it.isReminder }
            if (deadlines.isNotEmpty()) sb.append(" ${plural(deadlines.size, "deadline")} in the next three days.")
            details += deadlines.map { "Due ${describe(it.due!!)}: ${it.title}" }
        }
        if (BriefingSections.PRIORITY in on) {
            val important = backend.openTasks(50).filter { it.priority == 2 && (it.due == null || it.due.toLocalDate() != today) }.take(3)
            if (important.isNotEmpty()) sb.append(" Top priority: ${important.first().title}.")
            details += important.map { "High priority: ${it.title}" }
        }
        if (BriefingSections.HABITS in on) {
            val habits = backend.habitStatus(today)
            if (habits.isNotEmpty()) {
                sb.append(" Habits to do today: ${habits.count { !it.second }} of ${habits.size}.")
                details += habits.filter { !it.second }.map { "Habit: ${it.first}" }
            }
        }
        if (BriefingSections.STUDY in on) {
            val study = backend.studyInProgress()
            if (study.isNotEmpty()) {
                sb.append(" Currently studying: ${study.first()}.")
                details += study.take(3).map { "Study: $it" }
            }
        }
        return AssistantReply(sb.toString(), details = details.distinct())
    }

    suspend fun eveningBriefing(): AssistantReply {
        val n = now()
        val today = n.toLocalDate()
        val on = backend.briefingSections()
        val sb = StringBuilder("Here's your evening summary.")
        val details = mutableListOf<String>()
        if (BriefingSections.COMPLETED in on) {
            val done = backend.completedOn(today)
            val remaining = backend.itemsOn(today).filter { !it.completed }
            sb.append(" You completed ${plural(done.size, "task")}")
            sb.append(if (remaining.isEmpty()) " and nothing is left for today." else ", and ${remaining.size} ${if (remaining.size == 1) "is" else "are"} still open.")
            details += done.map { "Done: ${it.title}" } + remaining.map { "Open: ${it.title}" }
        }
        if (BriefingSections.EXPENSES in on) {
            val (from, to) = range(Period.TODAY)
            val spent = backend.spending(from, to, null)
            sb.append(if (spent > 0) " You spent ${Money.format(spent)} today." else " No spending recorded today.")
        }
        if (BriefingSections.STUDY in on) {
            val studied = backend.studyCompletedOn(today)
            if (studied > 0) sb.append(" You finished ${plural(studied, "study item")}.")
        }
        if (BriefingSections.FOCUS in on) {
            val focus = backend.focusMinutesOn(today)
            if (focus > 0) sb.append(" You focused for $focus minutes.")
        }
        if (BriefingSections.HABITS in on) {
            val habits = backend.habitStatus(today)
            if (habits.isNotEmpty()) sb.append(" Habits: ${habits.count { it.second }} of ${habits.size} done.")
        }
        if (BriefingSections.TOMORROW in on) {
            val tomorrow = backend.itemsOn(today.plusDays(1)).sortedBy { it.due }
            sb.append(if (tomorrow.isEmpty()) " Tomorrow is clear." else " Tomorrow you have ${plural(tomorrow.size, "item")}.")
            details += tomorrow.map { "Tomorrow: ${line(it)}" }
        }
        return AssistantReply(sb.toString(), details = details)
    }

    /** Spending this week against last week, with the biggest categories. */
    suspend fun financeSummary(): AssistantReply {
        val (from, to) = range(Period.THIS_WEEK)
        val (lf, lt) = range(Period.LAST_WEEK)
        val thisWeek = backend.spending(from, to, null)
        val lastWeek = backend.spending(lf, lt, null)
        val (mf, mt) = range(Period.THIS_MONTH)
        val month = backend.spending(mf, mt, null)
        val income = backend.income(mf, mt)
        val byCat = backend.categories().map { it to backend.spending(from, to, it) }.filter { it.second > 0 }.sortedByDescending { it.second }
        val sb = StringBuilder("This week you've spent ${Money.format(thisWeek)}")
        sb.append(
            when {
                lastWeek == 0.0 -> "."
                thisWeek >= lastWeek -> ", ${Money.format(thisWeek - lastWeek)} more than last week."
                else -> ", ${Money.format(lastWeek - thisWeek)} less than last week."
            },
        )
        sb.append(" Month to date: ${Money.format(month)} spent")
        sb.append(if (income > 0) " against ${Money.format(income)} income." else ".")
        return AssistantReply(sb.toString(), details = byCat.take(5).map { "${it.first}: ${Money.format(it.second)}" })
    }

    private suspend fun logHealth(i: AssistantIntent.LogHealth): AssistantReply {
        val id = backend.logHealth(i.type, i.value, i.text, now())
        val v = i.value?.let { trim(it) }
        val text = when (i.type) {
            HealthType.WORKOUT -> "Logged a $v-minute workout${if (i.text.isNotBlank()) " (${i.text.lowercase()})" else ""}."
            HealthType.SLEEP -> "Logged $v hours of sleep."
            HealthType.GLUCOSE -> "Recorded blood glucose $v mg/dL${if (i.text.isNotBlank()) ", ${i.text.lowercase()}" else ""}. This is a record only; talk to your doctor about what readings mean for you."
            HealthType.INSULIN -> "Recorded $v units of insulin${if (i.text.isNotBlank()) " (${i.text})" else ""}. This is a record only; I don't give dosing advice."
            HealthType.SMOKING -> if (i.value == 0.0) "Logged a smoke-free day. Well done." else "Logged $v cigarette${if (i.value == 1.0) "" else "s"} today."
            HealthType.NOTE -> "Health note saved."
        }
        return AssistantReply(text, Outcome.SUCCESS, undo = UndoAction.Health(id))
    }

    private suspend fun serviceWarning(km: Double?): String? {
        val due = backend.nextServiceDueKm() ?: return null
        val current = km ?: return null
        return when {
            current >= due -> "Your motorcycle service was due at ${trim(due)} km."
            due - current <= 300 -> "Service is due in ${trim(due - current)} km."
            else -> null
        }
    }

    private fun trim(d: Double): String = if (d % 1.0 == 0.0) d.toLong().toString() else "%.1f".format(Locale.ENGLISH, d)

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

    fun describeDay(d: LocalDate): String {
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
