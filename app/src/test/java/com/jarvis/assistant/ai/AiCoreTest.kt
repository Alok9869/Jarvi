package com.jarvis.assistant.ai

import com.jarvis.assistant.engine.AssistantIntent
import com.jarvis.assistant.engine.HealthType
import com.jarvis.assistant.engine.Period
import com.jarvis.assistant.engine.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId

/** Writes a minimal GGUF v3 header for tests. */
private class GgufBuilder {
    private val out = ByteArrayOutputStream()
    private val kvs = ByteArrayOutputStream()
    private val tensors = ByteArrayOutputStream()
    private var kvCount = 0L
    private var tensorCount = 0L
    private fun le(n: Int, f: ByteBuffer.() -> Unit) = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN).apply(f).array()
    private fun str(o: ByteArrayOutputStream, s: String) { val b = s.toByteArray(); o.write(le(8) { putLong(b.size.toLong()) }); o.write(b) }
    fun string(k: String, v: String) = apply { str(kvs, k); kvs.write(le(4) { putInt(8) }); str(kvs, v); kvCount++ }
    fun u32(k: String, v: Int) = apply { str(kvs, k); kvs.write(le(4) { putInt(4) }); kvs.write(le(4) { putInt(v) }); kvCount++ }
    fun strArray(k: String, items: List<String>) = apply {
        str(kvs, k); kvs.write(le(4) { putInt(9) }); kvs.write(le(4) { putInt(8) }); kvs.write(le(8) { putLong(items.size.toLong()) })
        items.forEach { str(kvs, it) }; kvCount++
    }
    fun f32Array(k: String, n: Int) = apply {
        str(kvs, k); kvs.write(le(4) { putInt(9) }); kvs.write(le(4) { putInt(6) }); kvs.write(le(8) { putLong(n.toLong()) })
        kvs.write(ByteArray(n * 4)); kvCount++
    }
    fun tensor(name: String, vararg dims: Long) = apply {
        str(tensors, name); tensors.write(le(4) { putInt(dims.size) }); dims.forEach { tensors.write(le(8) { putLong(it) }) }
        tensors.write(le(4) { putInt(0) }); tensors.write(le(8) { putLong(0) }); tensorCount++
    }
    fun bytes(): ByteArray {
        out.write("GGUF".toByteArray()); out.write(le(4) { putInt(3) })
        out.write(le(8) { putLong(tensorCount) }); out.write(le(8) { putLong(kvCount) })
        out.write(kvs.toByteArray()); out.write(tensors.toByteArray())
        return out.toByteArray()
    }
}

class AiCoreTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 21, 10, 0).atZone(zone).toInstant(), zone)
    private val tools = ToolRegistry(clock)

    @Test fun readsGgufHeader() {
        val bytes = GgufBuilder()
            .string("general.architecture", "qwen2").string("general.name", "Qwen2.5 0.5B Instruct").string("general.size_label", "0.5B")
            .u32("general.file_type", 15).u32("qwen2.context_length", 32768).u32("qwen2.block_count", 24)
            .u32("qwen2.embedding_length", 896).u32("qwen2.attention.head_count", 14).u32("qwen2.attention.head_count_kv", 2)
            .strArray("tokenizer.ggml.tokens", List(500) { "tok$it" }).f32Array("tokenizer.ggml.scores", 500)
            .string("tokenizer.chat_template", "{% for m in messages %}{% endfor %}")
            .tensor("token_embd.weight", 896, 151936).tensor("output_norm.weight", 896)
            .bytes()
        val info = GgufReader.read(ByteArrayInputStream(bytes), 491_000_000L)
        assertEquals("qwen2", info.architecture)
        assertEquals("Qwen2.5 0.5B Instruct", info.displayName)
        assertEquals("Q4_K_M", info.quantization)
        assertEquals("0.5B", info.parameterLabel)
        assertEquals(24, info.blockCount)
        assertEquals(2, info.headCountKv)
        assertTrue(info.hasChatTemplate)
        assertEquals(896L * 151936 + 896, info.parameterCount)
        val est = MemoryEstimator.bytes(info, 2048)
        assertTrue("estimate $est", est in 491_000_000L..700_000_000L)
    }

    @Test fun rejectsNonGguf() {
        val r = runCatching { GgufReader.read(ByteArrayInputStream("NOPE....".toByteArray() + ByteArray(32)), 40) }
        assertTrue(r.exceptionOrNull() is GgufFormatException)
    }

    @Test fun parsesAndValidatesExpenseTool() {
        val p = ToolCallParser.parse("Sure.\n<tool>{\"name\": \"add_expense\", \"args\": {\"amount\": 450, \"category\": \"fuel\"}}</tool>")
        val call = (p as ToolCallParser.Parsed.Call).call
        val v = tools.validate(call) as ToolCallResult.Valid
        val i = v.intent as AssistantIntent.AddExpense
        assertEquals(450.0, i.amount, 0.0)
        assertEquals("Petrol", i.category)
    }

    @Test fun reminderToolUsesDeterministicTimeParser() {
        val v = tools.validate(ToolCall("add_reminder", mapOf("text" to "Call mom", "when" to "tomorrow 8 pm"))) as ToolCallResult.Valid
        assertEquals(LocalDateTime.of(2026, 12, 22, 20, 0), (v.intent as AssistantIntent.AddReminder).at)
        val past = tools.validate(ToolCall("add_reminder", mapOf("text" to "x", "when" to "today 9 am")))
        assertTrue(past is ToolCallResult.Invalid)
    }

    @Test fun rejectsUnsafeOrInvalidCalls() {
        assertTrue(tools.validate(ToolCall("run_sql", mapOf("query" to "DROP TABLE tasks"))) is ToolCallResult.Invalid)
        assertTrue(tools.validate(ToolCall("add_expense", mapOf("amount" to "-5"))) is ToolCallResult.Invalid)
        assertTrue(tools.validate(ToolCall("add_expense", mapOf("amount" to "50", "path" to "/sdcard"))) is ToolCallResult.Invalid)
        assertTrue(tools.validate(ToolCall("start_focus", mapOf("minutes" to "9999"))) is ToolCallResult.Invalid)
        assertTrue(tools.validate(ToolCall("create_task", emptyMap())) is ToolCallResult.Invalid)
        assertTrue(ToolCallParser.parse("<tool>{not json}</tool>") is ToolCallParser.Parsed.Malformed)
        assertEquals(ToolCallParser.Parsed.None, ToolCallParser.parse("Kafka is a distributed log."))
    }

    @Test fun otherTools() {
        val s = tools.validate(ToolCall("spending", mapOf("period" to "last month", "category" to "food"))) as ToolCallResult.Valid
        assertEquals(AssistantIntent.SpendingQuery(Period.LAST_MONTH, "Food"), s.intent)
        val h = tools.validate(ToolCall("log_health", mapOf("type" to "sleep", "value" to "7"))) as ToolCallResult.Valid
        assertEquals(HealthType.SLEEP, (h.intent as AssistantIntent.LogHealth).type)
        val o = tools.validate(ToolCall("open_section", mapOf("section" to "finance"))) as ToolCallResult.Valid
        assertEquals(Section.FINANCE, (o.intent as AssistantIntent.OpenSection).section)
        assertEquals("Done", ToolCallParser.stripMarkup("Done <tool>{\"name\":\"x\"}</tool>"))
    }

    @Test fun retrievalRanksRelevantNote() {
        val docs = listOf(
            ContextDoc("n1", "note", "Groceries", "milk eggs bread"),
            ContextDoc("n2", "note", "Kafka notes", "Kafka partitions and consumer groups rebalance"),
            ContextDoc("m1", "memory", "Memory", "Interview with Acme on Friday"),
        )
        assertEquals("n2", Retriever.search("how do kafka consumer groups work", docs).first().id)
        assertEquals("m1", Retriever.search("when is my interview?", docs).first().id)
        assertTrue(Retriever.search("what is the weather", docs).isEmpty())
    }

    @Test fun promptStaysInsideContextWindow() {
        val pb = PromptBuilder(tools)
        val history = List(200) { i -> ChatTurn(if (i % 2 == 0) "user" else "assistant", "message number $i ".repeat(20)) }
        val turns = pb.build("latest question", history, emptyList(), LocalDateTime.now(clock), "Arjun", nCtx = 2048, maxReplyTokens = 256, allowTools = true)
        val chars = turns.sumOf { it.content.length }
        assertTrue("prompt chars $chars", chars < (2048 - 256) * 3.2)
        assertEquals("system", turns.first().role)
        assertEquals("latest question", turns.last().content)
        assertEquals("user", turns[1].role)
        assertTrue(turns.first().content.contains("add_expense"))
        assertTrue(turns.first().content.contains("Arjun"))
        assertNull(turns.firstOrNull { it.content.contains("message number 0 ") })
    }
}
