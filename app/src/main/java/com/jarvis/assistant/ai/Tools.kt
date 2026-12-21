package com.jarvis.assistant.ai

import com.jarvis.assistant.engine.AssistantIntent
import com.jarvis.assistant.engine.BriefingKind
import com.jarvis.assistant.engine.Categories
import com.jarvis.assistant.engine.HealthType
import com.jarvis.assistant.engine.Period
import com.jarvis.assistant.engine.Section
import com.jarvis.assistant.engine.TimeParser
import com.jarvis.assistant.tools.Json
import com.jarvis.assistant.tools.JsonValue
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime

data class ToolParam(val name: String, val type: String, val required: Boolean, val hint: String)
data class ToolSpec(val name: String, val description: String, val params: List<ToolParam>)

sealed interface ToolCallResult {
    data class Valid(val tool: String, val intent: AssistantIntent) : ToolCallResult
    data class Invalid(val tool: String?, val reason: String) : ToolCallResult
}

/**
 * The only actions a language model may take. Each tool maps onto an existing deterministic
 * [AssistantIntent] after strict validation; the model never gets SQL, shell, file system or
 * other-app access. Anything that fails validation is rejected and nothing is executed.
 */
class ToolRegistry(private val clock: Clock, private val categories: () -> List<String> = { Categories.defaults }) {
    private val time = TimeParser(clock)

    val specs: List<ToolSpec> = listOf(
        ToolSpec("add_reminder", "Remind the user at a time", listOf(p("text", "string", true, "what to remind"), p("when", "string", true, "e.g. 'tomorrow 8 pm', 'in 30 minutes'"))),
        ToolSpec("create_task", "Create a task", listOf(p("title", "string", true, ""), p("due", "string", false, "e.g. 'friday'"), p("priority", "string", false, "low|normal|high"))),
        ToolSpec("add_expense", "Record money spent (INR)", listOf(p("amount", "number", true, "rupees"), p("category", "string", false, categories().joinToString("|")), p("note", "string", false, ""))),
        ToolSpec("add_income", "Record money received (INR)", listOf(p("amount", "number", true, "rupees"), p("source", "string", false, ""))),
        ToolSpec("spending", "Total spending", listOf(p("period", "string", false, Period.entries.joinToString("|") { it.label }), p("category", "string", false, ""))),
        ToolSpec("budget_status", "Budget remaining", listOf(p("category", "string", false, ""))),
        ToolSpec("schedule", "Agenda for a day", listOf(p("day", "string", false, "e.g. 'today', 'friday'"))),
        ToolSpec("deadlines", "Upcoming and overdue tasks", emptyList()),
        ToolSpec("start_focus", "Start a focus timer", listOf(p("minutes", "number", true, "1-600"))),
        ToolSpec("remember", "Save a fact the user explicitly asked to remember", listOf(p("fact", "string", true, ""))),
        ToolSpec("recall", "Look up saved memories", listOf(p("query", "string", false, ""))),
        ToolSpec("create_note", "Save a note", listOf(p("text", "string", true, ""))),
        ToolSpec("search_notes", "Search notes", listOf(p("query", "string", true, ""))),
        ToolSpec("complete_task", "Mark a task done", listOf(p("title", "string", true, ""))),
        ToolSpec("log_health", "Log health data (record only, never advice)", listOf(p("type", "string", true, HealthType.entries.joinToString("|") { it.name.lowercase() }), p("value", "number", false, ""), p("note", "string", false, ""))),
        ToolSpec("briefing", "Morning or evening briefing", listOf(p("kind", "string", false, "morning|evening"))),
        ToolSpec("open_section", "Open an app section", listOf(p("section", "string", true, Section.entries.joinToString("|") { it.name.lowercase() }))),
    )

    private fun p(name: String, type: String, required: Boolean, hint: String) = ToolParam(name, type, required, hint)

    /** Compact description for the system prompt. */
    fun promptListing(): String = specs.joinToString("\n") { s ->
        val args = s.params.joinToString(", ") { "${it.name}${if (it.required) "" else "?"}:${it.type}${if (it.hint.isNotBlank()) " (${it.hint})" else ""}" }
        "- ${s.name}($args): ${s.description}"
    }

    fun validate(call: ToolCall): ToolCallResult {
        val spec = specs.firstOrNull { it.name == call.name } ?: return ToolCallResult.Invalid(call.name, "Unknown tool \"${call.name}\".")
        for (prm in spec.params) if (prm.required && call.args[prm.name].isNullOrBlank()) {
            return ToolCallResult.Invalid(call.name, "Missing \"${prm.name}\".")
        }
        val unknown = call.args.keys - spec.params.map { it.name }.toSet()
        if (unknown.isNotEmpty()) return ToolCallResult.Invalid(call.name, "Unexpected argument ${unknown.first()}.")
        val a = call.args
        fun text(k: String, max: Int = 300): String? = a[k]?.trim()?.take(max)?.takeIf { it.isNotEmpty() }
        fun number(k: String): Double? = a[k]?.replace(",", "")?.replace("₹", "")?.trim()?.toDoubleOrNull()
        val intent: AssistantIntent = when (call.name) {
            "add_reminder" -> {
                val at = text("when")?.let { time.resolve(time.parse(it.lowercase())) } ?: return ToolCallResult.Invalid(call.name, "Couldn't understand the time.")
                if (!at.isAfter(java.time.LocalDateTime.now(clock))) return ToolCallResult.Invalid(call.name, "That time is in the past.")
                AssistantIntent.AddReminder(text("text")!!, at)
            }
            "create_task" -> {
                val due = text("due")?.let { d -> time.parse(d.lowercase()).takeIf { it.found }?.let { time.resolve(it, LocalTime.of(23, 59)) } }
                val pr = when (text("priority")?.lowercase()) { "high", "urgent" -> 2; "low" -> 0; else -> 1 }
                AssistantIntent.CreateTask(text("title")!!, due, pr)
            }
            "add_expense" -> {
                val amt = number("amount")?.takeIf { it > 0 && it < 1e9 } ?: return ToolCallResult.Invalid(call.name, "Amount must be a positive number.")
                AssistantIntent.AddExpense(amt, Categories.match(text("category"), categories()), text("note"))
            }
            "add_income" -> {
                val amt = number("amount")?.takeIf { it > 0 && it < 1e9 } ?: return ToolCallResult.Invalid(call.name, "Amount must be a positive number.")
                AssistantIntent.AddIncome(amt, text("source"))
            }
            "spending" -> AssistantIntent.SpendingQuery(
                text("period")?.let { pr -> Period.entries.firstOrNull { it.label == pr.lowercase() || it.name.equals(pr, true) } } ?: Period.THIS_MONTH,
                Categories.match(text("category"), categories()),
            )
            "budget_status" -> AssistantIntent.BudgetRemaining(Categories.match(text("category"), categories()))
            "schedule" -> AssistantIntent.ShowSchedule(text("day")?.let { time.parse(it.lowercase()).date } ?: LocalDate.now(clock))
            "deadlines" -> AssistantIntent.UpcomingDeadlines
            "start_focus" -> {
                val m = number("minutes")?.toInt()?.takeIf { it in 1..600 } ?: return ToolCallResult.Invalid(call.name, "Minutes must be between 1 and 600.")
                AssistantIntent.StartFocus(m, null)
            }
            "remember" -> AssistantIntent.Remember(text("fact", 500)!!)
            "recall" -> AssistantIntent.Recall(text("query"))
            "create_note" -> AssistantIntent.CreateNote(text("text", 4000)!!)
            "search_notes" -> AssistantIntent.SearchNotes(text("query")!!)
            "complete_task" -> AssistantIntent.CompleteTask(text("title")!!)
            "log_health" -> {
                val type = HealthType.entries.firstOrNull { it.name.equals(text("type"), true) || it.label.equals(text("type"), true) }
                    ?: return ToolCallResult.Invalid(call.name, "Unknown health type.")
                val v = number("value")
                if (v != null && (v < 0 || v > 100_000)) return ToolCallResult.Invalid(call.name, "Value out of range.")
                AssistantIntent.LogHealth(type, v, text("note").orEmpty())
            }
            "briefing" -> AssistantIntent.Briefing(if (text("kind")?.lowercase() == "evening") BriefingKind.EVENING else BriefingKind.MORNING)
            "open_section" -> AssistantIntent.OpenSection(
                Section.entries.firstOrNull { it.name.equals(text("section"), true) || it.title.equals(text("section"), true) }
                    ?: return ToolCallResult.Invalid(call.name, "Unknown section."),
            )
            else -> return ToolCallResult.Invalid(call.name, "Unsupported tool.")
        }
        return ToolCallResult.Valid(call.name, intent)
    }

}

data class ToolCall(val name: String, val args: Map<String, String>)

/** Finds a single `<tool>{...}</tool>` call in model output. */
object ToolCallParser {
    private val tagged = Regex("<tool>\\s*(\\{.*?\\})\\s*</tool>", RegexOption.DOT_MATCHES_ALL)
    private val bare = Regex("^\\s*(\\{\\s*\"(?:name|tool)\"\\s*:.*\\})\\s*$", RegexOption.DOT_MATCHES_ALL)

    sealed interface Parsed {
        data object None : Parsed
        data class Call(val call: ToolCall, val textOutside: String) : Parsed
        data class Malformed(val reason: String) : Parsed
    }

    fun parse(output: String): Parsed {
        val m = tagged.find(output) ?: bare.find(output) ?: return if (output.contains("<tool>")) Parsed.Malformed("Incomplete tool call.") else Parsed.None
        val json = try { Json.parse(m.groupValues[1]) } catch (e: Exception) { return Parsed.Malformed("Tool call isn't valid JSON.") }
        val obj = json as? JsonValue.Obj ?: return Parsed.Malformed("Tool call must be an object.")
        val name = (obj.fields["name"] ?: obj.fields["tool"]).asText() ?: return Parsed.Malformed("Tool call has no name.")
        val argsValue = obj.fields["args"] ?: obj.fields["arguments"] ?: JsonValue.Obj(LinkedHashMap())
        val argsObj = argsValue as? JsonValue.Obj ?: return Parsed.Malformed("Tool arguments must be an object.")
        val args = argsObj.fields.mapNotNull { (k, v) -> v.asText()?.let { k to it } }.toMap()
        return Parsed.Call(ToolCall(name.trim(), args), output.removeRange(m.range).trim())
    }

    private fun JsonValue?.asText(): String? = when (this) {
        is JsonValue.Str -> value
        is JsonValue.Num -> raw
        is JsonValue.Bool -> value.toString()
        else -> null
    }

    /** Removes any tool markup so it's never shown or spoken. */
    fun stripMarkup(text: String): String = text.replace(tagged, "").replace(Regex("</?tool>"), "").trim()
}
