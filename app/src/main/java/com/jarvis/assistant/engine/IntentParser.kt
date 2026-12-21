package com.jarvis.assistant.engine

import java.time.Clock
import java.time.LocalDateTime

/**
 * Deterministic intent recognition: normalisation, keyword and pattern matching, date parsing
 * and parameter extraction. Works fully offline and never calls a language model.
 */
class IntentParser(private val clock: Clock) {

    private val timeParser = TimeParser(clock)

    private val aliases = listOf(
        "याद दिलाओ" to "remind me", "याद दिलाना" to "remind me", "yaad dilao" to "remind me",
        "ನೆನಪಿಸು" to "remind me",
        "के लिए" to "for", "ke liye" to "for", "ಗೆ" to " for",
        "जोड़ो" to "add", "जोड़ें" to "add", "jodo" to "add", "ಸೇರಿಸು" to "add",
        "खर्च" to "spent", "kharcha" to "spent", "kharch" to "spent", "ಖರ್ಚು" to "spent",
        "रुपये" to "rupees", "रुपए" to "rupees", "ರೂಪಾಯಿ" to "rupees",
        "बजे" to "o'clock", "baje" to "o'clock", "ಗಂಟೆಗೆ" to "o'clock",
        "आज" to "today", "ಇಂದು" to "today", "ನಾಳೆ" to "tomorrow",
    )

    fun normalize(raw: String, numberWords: Boolean = true): String {
        var t = raw.lowercase().trim()
        for ((from, to) in aliases) t = t.replace(from, to)
        t = t.replace('’', '\'').replace("what's", "what is").replace("whats", "what is")
        t = t.replace(Regex("^(?:(?:hey|ok|okay|hi)\\s+)?jarvis[,!.:]?\\s*"), "")
        t = t.replace(Regex("^(?:please|can you|could you|would you|will you)\\s+"), "")
        t = t.replace(Regex("[?!]+$"), "").replace(Regex("\\.$"), "")
        t = t.replace(Regex("\\s+please$"), "")
        if (numberWords) t = NumberWords.replaceWithDigits(t)
        // "45-minute" -> "45 minute"
        t = t.replace(Regex("(\\d)-(minute|min|hour)"), "$1 $2")
        return t.replace(Regex("\\s+"), " ").trim()
    }

    fun parse(raw: String, context: ConversationContext = ConversationContext(), categories: List<String> = Categories.defaults): AssistantIntent {
        val t = normalize(raw)
        if (t.isBlank()) return AssistantIntent.Unknown(raw)

        followUp(t, context, categories)?.let { return restoreCase(it, raw) }

        val intent = undo(t)
            ?: simple(t)
            ?: phase2(t, normalize(raw, numberWords = false))
            ?: focus(t)
            ?: reminder(t)
            ?: remember(t)
            ?: recall(t)
            ?: notes(t)
            ?: completeTask(t)
            ?: createTask(t)
            ?: income(t)
            ?: budget(t, categories)
            ?: spendingQuery(t, categories)
            ?: expense(t, categories)
            ?: briefing(t)
            ?: schedule(t)
            ?: deadlines(t)
            ?: openSection(t)
            ?: AssistantIntent.Unknown(raw)
        return restoreCase(intent, raw)
    }

    /** Parsing runs on lower-case text; recover the user's original capitalisation for titles. */
    private fun restoreCase(intent: AssistantIntent, raw: String): AssistantIntent {
        fun fix(s: String): String {
            val idx = raw.lowercase().indexOf(s.lowercase())
            if (idx < 0 || raw.length != raw.lowercase().length) return s
            val original = raw.substring(idx, idx + s.length)
            return original.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
        return when (intent) {
            is AssistantIntent.AddReminder -> intent.copy(text = fix(intent.text))
            is AssistantIntent.CreateTask -> intent.copy(title = fix(intent.title))
            is AssistantIntent.Remember -> intent.copy(fact = fix(intent.fact))
            is AssistantIntent.CreateNote -> intent.copy(text = fix(intent.text))
            is AssistantIntent.AddExpense -> intent.copy(note = intent.note?.let(::fix))
            is AssistantIntent.AddIncome -> intent.copy(source = intent.source?.let(::fix))
            is AssistantIntent.AddLearning -> intent.copy(title = fix(intent.title))
            is AssistantIntent.HabitDone -> intent.copy(name = fix(intent.name))
            else -> intent
        }
    }

    // ---------------------------------------------------------------- follow-ups

    private fun followUp(t: String, ctx: ConversationContext, categories: List<String>): AssistantIntent? {
        val last = ctx.lastIntent ?: return null

        // A reminder that was missing its time: "at 8 pm" / "tomorrow morning".
        if (last is AssistantIntent.AddReminder && last.at == null) {
            val r = timeParser.parse(t)
            val leftover = r.remainder.replace(Regex("\\b(remind me|at|on|by|then|ok|okay)\\b"), "").trim()
            if (r.found && leftover.isEmpty()) return AssistantIntent.AddReminder(last.text, timeParser.resolve(r))
        }

        val m = Regex("^(?:what about|how about|and|and for|also)\\s+(.+)$").find(t) ?: return null
        val rest = m.groupValues[1]
        return when (last) {
            is AssistantIntent.SpendingQuery -> {
                val period = detectPeriod(rest)
                val cat = Categories.match(rest, categories)
                if (period == null && cat == null) null
                else AssistantIntent.SpendingQuery(period ?: last.period, cat ?: if (period != null) last.category else null)
            }
            is AssistantIntent.BudgetRemaining -> Categories.match(rest, categories)?.let { AssistantIntent.BudgetRemaining(it) }
            is AssistantIntent.AddExpense -> AmountParser.find(rest)?.let { a ->
                val after = rest.removeRange(a.range).trim()
                val phrase = Regex("(?:for|on|towards)\\s+(.+)$").find(after)?.groupValues?.get(1) ?: after
                val cat = Categories.match(phrase, categories) ?: last.category
                AssistantIntent.AddExpense(a.amount, cat, notePhrase(phrase, cat), last.date)
            }
            is AssistantIntent.ShowSchedule -> {
                val r = timeParser.parse(rest)
                r.date?.let { AssistantIntent.ShowSchedule(it) }
            }
            else -> null
        }
    }

    // ---------------------------------------------------------------- simple

    private fun undo(t: String): AssistantIntent? =
        if (Regex("^(undo|undo that|delete that|cancel that|remove that|scratch that|never mind that)$").matches(t)) AssistantIntent.Undo else null

    private fun simple(t: String): AssistantIntent? = when {
        Regex("^(thanks|thank you|thank you jarvis|thanks jarvis|great thanks|dhanyavad|dhanyavaad|shukriya)$").matches(t) -> AssistantIntent.Thanks
        Regex("^(hi|hello|hey|yo|namaste|namaskara|good (morning|afternoon|evening))$").matches(t) -> AssistantIntent.Greeting
        Regex("^(help|what can you do|what can i say|show commands|commands)$").matches(t) -> AssistantIntent.Help
        Regex("\\b(what time is it|what is the time|current time|time now|tell me the time)\\b").containsMatchIn(t) -> AssistantIntent.TellTime
        Regex("\\b(what is (the |today's |todays )?date|what day is (it|today)|today's date|todays date)\\b").containsMatchIn(t) -> AssistantIntent.TellDate
        else -> null
    }

    // ---------------------------------------------------------------- focus timer

    private fun focus(t: String): AssistantIntent? {
        if (Regex("\\b(stop|cancel|end|finish)\\b.*\\b(focus|timer|pomodoro)\\b").containsMatchIn(t)) return AssistantIntent.StopFocus
        if (!Regex("\\b(focus|pomodoro|timer|deep work)\\b").containsMatchIn(t)) return null
        if (Regex("\\b(remind|task|note)\\b").containsMatchIn(t)) return null
        val minutes = Regex("(\\d+)\\s*(minutes?|mins?|hours?|hrs?)").find(t)?.let {
            val n = it.groupValues[1].toInt()
            if (it.groupValues[2].startsWith("h")) n * 60 else n
        } ?: if (Regex("\\b(start|begin|set)\\b|pomodoro").containsMatchIn(t)) 25 else return null
        if (minutes !in 1..600) return null
        val label = Regex("\\b(?:for|on)\\s+(?!\\d)(.+)$").find(t)?.groupValues?.get(1)?.trim()
        val pomodoro = Regex("\\bpomodoro\\b").containsMatchIn(t)
        return AssistantIntent.StartFocus(minutes, label?.takeIf { it.isNotBlank() }, pomodoro)
    }

    // ---------------------------------------------------------------- phase 2 modules

    private val num = "(\\d+(?:\\.\\d+)?)"

    private fun phase2(t: String, words: String): AssistantIntent? {
        if (Regex("\\b(generate|create|give me|new)\\b.*\\buuid\\b").containsMatchIn(t)) return AssistantIntent.GenerateUuid
        if (Regex("\\b(finance|financial|money|spending) (summary|report)\\b").containsMatchIn(t)) return AssistantIntent.FinanceSummary
        if (Regex("\\b(project status|my projects|show (my )?projects|how are my projects)\\b").containsMatchIn(t)) return AssistantIntent.ProjectStatus
        if (Regex("\\b(remind|reminder|task|note|to-?do)\\b").containsMatchIn(t)) return null

        // Health log (records only)
        Regex("\\b(?:worked out|exercised|did (?:a )?workout|log(?:ged)? (?:a )?workout|workout)\\b.*?$num\\s*(minutes?|mins?|hours?|hrs?)").find(t)?.let { m ->
            val v = m.groupValues[1].toDouble() * if (m.groupValues[2].startsWith("h")) 60 else 1
            val activity = Regex("\\b(running|walk(?:ing)?|cycling|gym|yoga|swimming|cricket|football|badminton|strength|cardio)\\b").find(t)?.value.orEmpty()
            return AssistantIntent.LogHealth(HealthType.WORKOUT, v, activity.replaceFirstChar { it.uppercase() })
        }
        Regex("\\b(?:slept|log(?:ged)? sleep|sleep(?: was)?)\\b\\D*?$num\\s*(?:hours?|hrs?|h)\\b").find(t)?.let { m ->
            return AssistantIntent.LogHealth(HealthType.SLEEP, m.groupValues[1].toDouble(), "")
        }
        Regex("\\b(?:blood sugar|blood glucose|glucose|sugar level|sugar)\\b\\D*?$num").find(t)?.takeIf { !Regex("\\b(rupees?|budget|spent)\\b").containsMatchIn(t) }?.let { m ->
            val ctx = Regex("\\b(fasting|before (?:breakfast|lunch|dinner)|after (?:breakfast|lunch|dinner|meal)|post[- ]meal|random|bedtime)\\b").find(t)?.value.orEmpty()
            return AssistantIntent.LogHealth(HealthType.GLUCOSE, m.groupValues[1].toDouble(), ctx.replaceFirstChar { it.uppercase() })
        }
        Regex("\\b(?:took|take|taken|log(?:ged)?)\\b\\D*?$num\\s*units?\\b(?:\\s+of)?\\s*(.*?)\\s*(?:insulin)?$").find(t)?.takeIf { "insulin" in t || "unit" in t }?.let { m ->
            val name = m.groupValues[2].replace("insulin", "").trim()
            return AssistantIntent.LogHealth(HealthType.INSULIN, m.groupValues[1].toDouble(), name.replaceFirstChar { it.uppercase() })
        }
        Regex("\\b(?:smoked|had)\\s+$num\\s+(?:cigarettes?|cigs?|smokes?)\\b").find(t)?.let { m ->
            return AssistantIntent.LogHealth(HealthType.SMOKING, m.groupValues[1].toDouble(), "")
        }
        if (Regex("\\b(didn't smoke|did not smoke|no cigarettes|smoke[- ]free)\\b.*\\btoday\\b").containsMatchIn(t)) {
            return AssistantIntent.LogHealth(HealthType.SMOKING, 0.0, "")
        }

        // Habits
        Regex("^(?:mark|log|tick)\\s+(?:the\\s+)?habit\\s+(.+?)(?:\\s+(?:as\\s+)?(?:done|complete|completed))?(?:\\s+today)?$").find(t)?.let {
            return AssistantIntent.HabitDone(it.groupValues[1].trim())
        }
        Regex("^(?:habit\\s+)(.+?)\\s+(?:done|complete)(?:\\s+today)?$").find(t)?.let { return AssistantIntent.HabitDone(it.groupValues[1].trim()) }

        // Motorcycle
        if (Regex("\\b(log fuel|fuel log|filled (?:up )?(?:the )?(?:petrol|fuel|tank)|refuel(?:led)?|fuel fill)\\b").containsMatchIn(t)) {
            val liters = Regex("$num\\s*(?:litres?|liters?|l)\\b").find(t)?.groupValues?.get(1)?.toDouble()
            val odo = Regex("$num\\s*(?:km|kms|kilometers?|kilometres?)\\b").find(t)?.groupValues?.get(1)?.toDouble()
                ?: Regex("\\bodometer\\D*$num").find(t)?.groupValues?.get(1)?.toDouble()
            val amount = AmountParser.find(t, allowBare = false)?.amount
            return AssistantIntent.LogFuel(amount, liters, odo)
        }
        Regex("\\bodometer\\b(?:\\s+(?:is|reading|at))?\\D*?$num").find(t)?.let { return AssistantIntent.LogOdometer(it.groupValues[1].toDouble()) }

        // Learning trackers
        Regex("^add\\s+(?:a\\s+)?(?:dsa|leetcode|coding)\\s+(?:problem|question)\\s+(.+?)(?:\\s+(easy|medium|hard))?$").find(words)?.let {
            return AssistantIntent.AddLearning(LearningTrack.DSA, capitalize(it.groupValues[1].trim()), it.groupValues[2].uppercase())
        }
        Regex("^add\\s+(?:an?\\s+)?interview\\s+(?:question|topic|prep)\\s+(.+)$").find(words)?.let {
            return AssistantIntent.AddLearning(LearningTrack.INTERVIEW, capitalize(it.groupValues[1].trim()), "")
        }
        Regex("^add\\s+(.+?)\\s+to\\s+(?:my\\s+)?(java|spring(?: boot)?|system design|dsa|interview)\\s*(?:tracker|roadmap|list)?$").find(words)?.let {
            val track = when {
                it.groupValues[2].startsWith("java") -> LearningTrack.JAVA
                it.groupValues[2].startsWith("spring") -> LearningTrack.SPRING
                it.groupValues[2].startsWith("system") -> LearningTrack.SYSTEM_DESIGN
                it.groupValues[2] == "dsa" -> LearningTrack.DSA
                else -> LearningTrack.INTERVIEW
            }
            return AssistantIntent.AddLearning(track, capitalize(it.groupValues[1].trim()), "")
        }
        return null
    }

    // ---------------------------------------------------------------- reminders

    private fun reminder(t: String): AssistantIntent? {
        if (!Regex("\\b(remind me|set (a |an )?reminder|add (a |an )?reminder|create (a |an )?reminder|reminder (to|for|about))\\b").containsMatchIn(t)) return null
        val r = timeParser.parse(t)
        val title = r.remainder
            .replace(Regex("^.*?\\b(remind me|set (a |an )?reminder|add (a |an )?reminder|create (a |an )?reminder|reminder)\\b"), "")
            .let(::cleanTitle)
        if (title.isBlank()) return AssistantIntent.Unknown(t)
        return AssistantIntent.AddReminder(capitalize(title), timeParser.resolve(r))
    }

    // ---------------------------------------------------------------- memory

    private fun remember(t: String): AssistantIntent? {
        val m = Regex("^(?:please )?(?:remember|keep in mind|don't forget|do not forget)(?: that)?\\s+(.+)$").find(t) ?: return null
        val fact = m.groupValues[1].trim()
        if (fact.length < 3) return null
        return AssistantIntent.Remember(capitalize(fact))
    }

    private fun recall(t: String): AssistantIntent? {
        val m = Regex("^(?:what do you (?:remember|know)|what have i told you|what did i tell you|do you remember|tell me what you remember)(?:\\s+(?:about|regarding|of))?\\s*(.*)$").find(t)
            ?: return null
        val q = m.groupValues[1].trim().removePrefix("me").trim()
        return AssistantIntent.Recall(q.takeIf { it.isNotBlank() && it != "me" })
    }

    // ---------------------------------------------------------------- notes

    private fun notes(t: String): AssistantIntent? {
        Regex("^(?:search|find|look up|look for)\\s+(?:in\\s+)?(?:my\\s+)?notes?\\s+(?:for|about|on|with)?\\s*(.+)$").find(t)?.let {
            return AssistantIntent.SearchNotes(it.groupValues[1].trim())
        }
        Regex("^(?:search|find)\\s+(.+?)\\s+in\\s+(?:my\\s+)?notes$").find(t)?.let {
            return AssistantIntent.SearchNotes(it.groupValues[1].trim())
        }
        Regex("^(?:take|make|create|add|write|save)\\s+(?:a\\s+)?(?:quick\\s+)?note\\s*(?:that|saying|:|about|called|titled)?\\s*(.+)$").find(t)?.let {
            return AssistantIntent.CreateNote(capitalize(it.groupValues[1].trim()))
        }
        Regex("^note(?: to self)?(?: that| down)?:?\\s+(.+)$").find(t)?.let {
            return AssistantIntent.CreateNote(capitalize(it.groupValues[1].trim()))
        }
        return null
    }

    // ---------------------------------------------------------------- tasks

    private fun completeTask(t: String): AssistantIntent? {
        Regex("^(?:mark|set)\\s+(?:the\\s+)?(?:task\\s+)?(.+?)\\s+as\\s+(?:done|complete|completed|finished)$").find(t)?.let {
            return AssistantIntent.CompleteTask(it.groupValues[1].trim())
        }
        Regex("^(?:complete|finish|tick off|check off|close)\\s+(?:the\\s+)?task\\s+(.+)$").find(t)?.let {
            return AssistantIntent.CompleteTask(it.groupValues[1].trim())
        }
        Regex("^i(?:'ve| have)?\\s+(?:finished|completed|done with)\\s+(?:the\\s+)?(?:task\\s+)?(.+)$").find(t)?.let {
            return AssistantIntent.CompleteTask(it.groupValues[1].trim())
        }
        return null
    }

    private fun createTask(t: String): AssistantIntent? {
        val body = Regex("^(?:create|add|make|new|set up|start)\\s+(?:a\\s+|an\\s+)?(?:new\\s+)?(?:task|to-?do)(?:\\s+(?:to|for|called|named|titled|:))?\\s+(.+)$").find(t)?.groupValues?.get(1)
            ?: Regex("^add\\s+(.+?)\\s+to\\s+(?:my\\s+)?(?:tasks|task list|to-?do(?: list)?|list)$").find(t)?.groupValues?.get(1)
            ?: Regex("^(?:i need to|i have to|i must)\\s+(.+)$").find(t)?.groupValues?.get(1)
            ?: return null
        var priority = 1
        var text = body
        Regex("\\b(?:with\\s+)?(high|top|urgent|low|medium|normal)\\s+priority\\b|\\b(urgent|important)\\b").find(text)?.let { m ->
            val w = m.groupValues[1].ifEmpty { m.groupValues[2] }
            priority = when (w) { "high", "top", "urgent", "important" -> 2; "low" -> 0; else -> 1 }
            text = text.removeRange(m.range)
        }
        val r = timeParser.parse(text)
        val title = cleanTitle(r.remainder)
        if (title.isBlank()) return null
        val due = if (r.found) timeParser.resolve(r, defaultTime = java.time.LocalTime.of(23, 59)) else null
        return AssistantIntent.CreateTask(capitalize(title), due, priority)
    }

    // ---------------------------------------------------------------- finance

    private fun income(t: String): AssistantIntent? {
        if (!Regex("\\b(income|salary|received|got paid|earned|credited|bonus)\\b").containsMatchIn(t)) return null
        if (Regex("\\b(how much|show|what)\\b").containsMatchIn(t)) return null
        val a = AmountParser.find(t) ?: return null
        val source = Regex("\\b(?:from|as|for)\\s+(?:my\\s+)?(.+)$").find(t.removeRange(a.range))?.groupValues?.get(1)?.trim()
            ?: Regex("\\b(salary|bonus|freelance|interest|refund)\\b").find(t)?.groupValues?.get(1)
        return AssistantIntent.AddIncome(a.amount, source?.let(::capitalize))
    }

    private fun budget(t: String, categories: List<String>): AssistantIntent? {
        if (!Regex("\\bbudget\\b").containsMatchIn(t)) return null
        if (!Regex("\\b(how much|remaining|left|status|balance|what is|show|check|how is|how's)\\b").containsMatchIn(t)) return null
        return AssistantIntent.BudgetRemaining(Categories.match(t.replace("budget", ""), categories))
    }

    private fun spendingQuery(t: String, categories: List<String>): AssistantIntent? {
        val isQuery = Regex("\\b(how much|total|show|what|tell me|give me)\\b.*\\b(spen[dt]|spending|expenses?|expenditure)\\b").containsMatchIn(t) ||
            Regex("^(?:my\\s+)?(?:spending|expenses|expenditure)\\b").containsMatchIn(t)
        if (!isQuery) return null
        val period = detectPeriod(t) ?: Period.THIS_MONTH
        val catPhrase = Regex("\\b(?:on|for)\\s+(.+?)(?:\\s+(?:this|last|today|yesterday)\\b.*)?$").find(t)?.groupValues?.get(1)
        val category = Categories.match(catPhrase, categories) ?: Categories.match(t, categories)
        return AssistantIntent.SpendingQuery(period, category)
    }

    private fun expense(t: String, categories: List<String>): AssistantIntent? {
        if (!Regex("\\b(add|added|log|record|spent|spend|paid|pay|expense|bought|purchase|purchased)\\b").containsMatchIn(t)) return null
        if (Regex("\\b(task|reminder|note|to-?do|income|salary)\\b").containsMatchIn(t)) return null
        val r = timeParser.parse(t)
        val text = r.remainder
        val a = AmountParser.find(text) ?: return null
        if (a.amount <= 0) return null
        val after = text.removeRange(a.range)
        val phrase = Regex("\\b(?:for|on|towards|at)\\s+(.+)$").find(after)?.groupValues?.get(1)?.trim()
        val category = Categories.match(phrase, categories) ?: Categories.match(after, categories)
        return AssistantIntent.AddExpense(a.amount, category, notePhrase(phrase, category), r.date)
    }

    private fun notePhrase(phrase: String?, category: String?): String? {
        val p = phrase?.trim()?.removePrefix("my ")?.trim() ?: return null
        if (p.isBlank()) return null
        if (category != null && p.equals(category, ignoreCase = true)) return null
        return capitalize(p)
    }

    fun detectPeriod(t: String): Period? = when {
        Regex("\\blast month\\b|\\bprevious month\\b").containsMatchIn(t) -> Period.LAST_MONTH
        Regex("\\blast week\\b|\\bprevious week\\b").containsMatchIn(t) -> Period.LAST_WEEK
        Regex("\\bthis week\\b|\\bweek\\b|\\bweekly\\b").containsMatchIn(t) -> Period.THIS_WEEK
        Regex("\\byesterday\\b").containsMatchIn(t) -> Period.YESTERDAY
        Regex("\\btoday\\b").containsMatchIn(t) -> Period.TODAY
        Regex("\\bthis month\\b|\\bmonth\\b|\\bmonthly\\b").containsMatchIn(t) -> Period.THIS_MONTH
        else -> null
    }

    // ---------------------------------------------------------------- schedule

    private fun schedule(t: String): AssistantIntent? {
        if (!Regex("\\b(schedule|agenda|calendar|plans?|what do i have|what is on|what is happening|my day)\\b").containsMatchIn(t)) return null
        if (Regex("^(open|go to|take me to)\\b").containsMatchIn(t)) return null
        val r = timeParser.parse(t)
        return AssistantIntent.ShowSchedule(r.date ?: LocalDateTime.now(clock).toLocalDate())
    }

    private fun deadlines(t: String): AssistantIntent? =
        if (Regex("\\b(deadlines?|what is due|due soon|upcoming tasks|pending tasks|overdue)\\b").containsMatchIn(t)) AssistantIntent.UpcomingDeadlines else null

    private fun briefing(t: String): AssistantIntent? {
        val evening = Regex("\\b(evening (briefing|summary|report)|end of (the )?day|wrap up|how was my day|summary of (my|the) day|daily summary|night briefing)\\b").containsMatchIn(t)
        if (evening) return AssistantIntent.Briefing(BriefingKind.EVENING)
        if (!Regex("\\b(briefing|brief me|morning report|daily brief)\\b").containsMatchIn(t)) return null
        val kind = when {
            Regex("\\bmorning\\b").containsMatchIn(t) -> BriefingKind.MORNING
            Regex("\\b(evening|night)\\b").containsMatchIn(t) -> BriefingKind.EVENING
            LocalDateTime.now(clock).hour >= 16 -> BriefingKind.EVENING
            else -> BriefingKind.MORNING
        }
        return AssistantIntent.Briefing(kind)
    }

    private fun openSection(t: String): AssistantIntent? {
        val m = Regex("^(?:open|show|go to|take me to|launch|switch to|show me)\\s+(?:my\\s+|the\\s+)?(.+)$").find(t) ?: return null
        val target = m.groupValues[1]
        val section = when {
            Regex("\\b(developer|dev|coding|workspace)\\b").containsMatchIn(target) -> Section.DEVELOPER
            Regex("\\b(finance|money|expenses?|budgets?|wallet)\\b").containsMatchIn(target) -> Section.FINANCE
            Regex("\\b(schedule|calendar|tasks?|reminders?|to-?dos?)\\b").containsMatchIn(target) -> Section.SCHEDULE
            Regex("\\b(notes?|knowledge|vault|journal)\\b").containsMatchIn(target) -> Section.KNOWLEDGE
            Regex("\\b(dashboard|command center|home)\\b").containsMatchIn(target) -> Section.COMMAND_CENTER
            Regex("\\b(memory|memories)\\b").containsMatchIn(target) -> Section.MEMORY
            Regex("\\b(settings|preferences)\\b").containsMatchIn(target) -> Section.SETTINGS
            Regex("\\b(lifestyle|health|habits?|workouts?|sleep)\\b").containsMatchIn(target) -> Section.LIFESTYLE
            Regex("\\b(adventure|travel|trips?|motorcycle|bike)\\b").containsMatchIn(target) -> Section.ADVENTURE
            Regex("\\b(automations?|rules)\\b").containsMatchIn(target) -> Section.AUTOMATIONS
            Regex("\\b(assistant|jarvis)\\b").containsMatchIn(target) -> Section.ASSISTANT
            else -> return null
        }
        return AssistantIntent.OpenSection(section)
    }

    // ---------------------------------------------------------------- helpers

    private fun cleanTitle(s: String): String {
        var x = s.trim()
        repeat(3) {
            x = x.replace(Regex("^(to|about|that|for|me|i need to|i have to)\\s+"), "")
                .replace(Regex("\\s+(at|on|by|for|in|from|due)$"), "")
                .replace(Regex("^[,:;-]+|[,:;-]+$"), "")
                .trim()
        }
        return x
    }

    private fun capitalize(s: String): String = s.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
}
