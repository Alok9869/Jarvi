package com.jarvis.assistant.ai

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ln

data class ChatTurn(val role: String, val content: String)

/** A piece of the user's own data offered to the model as context. */
data class ContextDoc(val id: String, val kind: String, val title: String, val text: String)

/**
 * Local keyword retrieval (BM25) over notes and memories. Runs entirely on the phone; nothing is
 * embedded or sent anywhere.
 */
object Retriever {
    private val stop = setOf(
        "the", "a", "an", "and", "or", "of", "to", "in", "on", "for", "is", "are", "was", "it", "my", "me", "i", "you",
        "what", "when", "where", "how", "do", "does", "did", "about", "with", "that", "this", "be", "at", "can", "tell",
        "please", "jarvis", "your", "have", "has", "from", "by", "as", "any", "all",
    )

    fun terms(text: String): List<String> =
        Regex("[\\p{L}\\p{N}]+").findAll(text.lowercase()).map { it.value }.filter { it.length > 1 && it !in stop }.toList()

    fun search(query: String, docs: List<ContextDoc>, limit: Int = 4): List<ContextDoc> {
        val q = terms(query).distinct()
        if (q.isEmpty() || docs.isEmpty()) return emptyList()
        val tokenized = docs.map { terms(it.title + " " + it.text) }
        val avgLen = tokenized.map { it.size }.average().coerceAtLeast(1.0)
        val df = q.associateWith { t -> tokenized.count { t in it } }
        val n = docs.size.toDouble()
        val k1 = 1.2
        val b = 0.75
        return docs.indices.map { i ->
            val toks = tokenized[i]
            val tf = toks.groupingBy { it }.eachCount()
            val score = q.sumOf { t ->
                val f = tf[t] ?: return@sumOf 0.0
                val idf = ln(1 + (n - df.getValue(t) + 0.5) / (df.getValue(t) + 0.5))
                idf * f * (k1 + 1) / (f + k1 * (1 - b + b * toks.size / avgLen))
            }
            i to score
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(limit).map { docs[it.first] }
    }
}

/**
 * Builds the conversation sent to the model, keeping it inside the context window: system
 * instructions + retrieved context + as much recent history as fits.
 */
class PromptBuilder(private val tools: ToolRegistry) {
    /** Conservative characters-per-token so we never overflow the context window. */
    private val charsPerToken = 3.2

    fun build(
        userMessage: String,
        history: List<ChatTurn>,
        context: List<ContextDoc>,
        now: LocalDateTime,
        userName: String?,
        nCtx: Int,
        maxReplyTokens: Int,
        allowTools: Boolean,
    ): List<ChatTurn> {
        val budgetChars = ((nCtx - maxReplyTokens - 32).coerceAtLeast(128) * charsPerToken).toInt()
        val system = buildString {
            append("You are JARVIS, a concise personal assistant running fully offline on the user's Android phone. ")
            append("Today is ${now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy, h:mm a", Locale.ENGLISH))}. ")
            if (!userName.isNullOrBlank()) append("The user's name is $userName. ")
            append("Currency is Indian rupees. Answer in a few sentences. You have no internet access. ")
            append("Never give medical diagnoses or medication or insulin dosing advice; suggest a doctor instead. ")
            append("Only state facts about the user that appear in the context below; if you don't know, say so.")
            if (allowTools) {
                append("\n\nTo act in the app, reply with ONLY one line: <tool>{\"name\": \"...\", \"args\": {...}}</tool>\nAvailable tools:\n")
                append(tools.promptListing())
                append("\nUse a tool only when the user asks for that action. Otherwise reply normally without tool markup.")
            }
        }
        val ctxBlock = if (context.isEmpty()) "" else buildString {
            append("\n\nContext from the user's notes and memories:\n")
            for (d in context) append("[${d.kind}: ${d.title}] ${d.text.replace('\n', ' ').take(400)}\n")
        }
        val systemText = (system + ctxBlock).take(budgetChars * 2 / 3)
        var used = systemText.length + userMessage.length
        val kept = ArrayDeque<ChatTurn>()
        for (turn in history.asReversed()) {
            val cost = turn.content.length + 16
            if (used + cost > budgetChars) break
            kept.addFirst(turn)
            used += cost
        }
        // Chat templates expect alternation starting with the user.
        while (kept.isNotEmpty() && kept.first().role != "user") kept.removeFirst()
        val user = if (used > budgetChars) userMessage.take((budgetChars - systemText.length).coerceAtLeast(200)) else userMessage
        return listOf(ChatTurn("system", systemText)) + kept + ChatTurn("user", user)
    }
}
