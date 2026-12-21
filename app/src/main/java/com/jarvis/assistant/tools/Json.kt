package com.jarvis.assistant.tools

/**
 * Small order-preserving JSON parser, pretty-printer and structural diff. Pure Kotlin so it can
 * be tested on the JVM and never depends on platform quirks.
 */
sealed interface JsonValue {
    data class Obj(val fields: LinkedHashMap<String, JsonValue>) : JsonValue
    data class Arr(val items: List<JsonValue>) : JsonValue
    data class Str(val value: String) : JsonValue
    data class Num(val raw: String) : JsonValue
    data class Bool(val value: Boolean) : JsonValue
    data object Null : JsonValue
}

class JsonParseException(message: String, val position: Int) : Exception("$message at position $position")

object Json {
    fun parse(text: String): JsonValue {
        val p = Parser(text)
        p.ws()
        val v = p.value()
        p.ws()
        if (p.i < text.length) throw JsonParseException("Unexpected trailing content", p.i)
        return v
    }

    fun format(v: JsonValue, indent: Int = 2): String = StringBuilder().also { write(v, it, indent, 0) }.toString()

    fun minify(v: JsonValue): String = StringBuilder().also { write(v, it, 0, 0) }.toString()

    private fun write(v: JsonValue, sb: StringBuilder, indent: Int, level: Int) {
        val nl = if (indent > 0) "\n" else ""
        val pad = { l: Int -> " ".repeat(indent * l) }
        val colon = if (indent > 0) ": " else ":"
        when (v) {
            is JsonValue.Obj -> {
                if (v.fields.isEmpty()) { sb.append("{}"); return }
                sb.append('{').append(nl)
                v.fields.entries.forEachIndexed { i, (k, x) ->
                    sb.append(pad(level + 1)).append(quote(k)).append(colon)
                    write(x, sb, indent, level + 1)
                    if (i < v.fields.size - 1) sb.append(',')
                    sb.append(nl)
                }
                sb.append(pad(level)).append('}')
            }
            is JsonValue.Arr -> {
                if (v.items.isEmpty()) { sb.append("[]"); return }
                sb.append('[').append(nl)
                v.items.forEachIndexed { i, x ->
                    sb.append(pad(level + 1))
                    write(x, sb, indent, level + 1)
                    if (i < v.items.size - 1) sb.append(',')
                    sb.append(nl)
                }
                sb.append(pad(level)).append(']')
            }
            is JsonValue.Str -> sb.append(quote(v.value))
            is JsonValue.Num -> sb.append(v.raw)
            is JsonValue.Bool -> sb.append(v.value)
            JsonValue.Null -> sb.append("null")
        }
    }

    fun quote(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) when (c) {
            '"' -> sb.append("\\\"")
            '\\' -> sb.append("\\\\")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            '\b' -> sb.append("\\b")
            '\u000C' -> sb.append("\\f")
            else -> if (c < ' ') sb.append("\\u%04x".format(c.code)) else sb.append(c)
        }
        return sb.append('"').toString()
    }

    /** Differences between two documents as human-readable lines keyed by JSON path. */
    fun diff(a: JsonValue, b: JsonValue, path: String = "$"): List<String> {
        if (a is JsonValue.Obj && b is JsonValue.Obj) {
            val out = mutableListOf<String>()
            for ((k, v) in a.fields) {
                val bv = b.fields[k]
                if (bv == null) out += "− $path.$k removed (was ${short(v)})" else out += diff(v, bv, "$path.$k")
            }
            for ((k, v) in b.fields) if (k !in a.fields) out += "+ $path.$k added: ${short(v)}"
            return out
        }
        if (a is JsonValue.Arr && b is JsonValue.Arr) {
            val out = mutableListOf<String>()
            for (i in 0 until maxOf(a.items.size, b.items.size)) {
                val x = a.items.getOrNull(i)
                val y = b.items.getOrNull(i)
                when {
                    x == null -> out += "+ $path[$i] added: ${short(y!!)}"
                    y == null -> out += "− $path[$i] removed (was ${short(x)})"
                    else -> out += diff(x, y, "$path[$i]")
                }
            }
            return out
        }
        val same = when {
            a is JsonValue.Num && b is JsonValue.Num -> a.raw.toBigDecimalOrNull()?.compareTo(b.raw.toBigDecimalOrNull() ?: return listOf("~ $path: ${short(a)} → ${short(b)}")) == 0
            else -> a == b
        }
        return if (same) emptyList() else listOf("~ $path: ${short(a)} → ${short(b)}")
    }

    private fun short(v: JsonValue): String = minify(v).let { if (it.length > 60) it.take(57) + "…" else it }

    private val numRegex = Regex("-?(0|[1-9]\\d*)(\\.\\d+)?([eE][+-]?\\d+)?")

    private class Parser(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun value(): JsonValue {
            if (i >= s.length) throw JsonParseException("Unexpected end of input", i)
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> JsonValue.Str(str())
                't' -> lit("true", JsonValue.Bool(true))
                'f' -> lit("false", JsonValue.Bool(false))
                'n' -> lit("null", JsonValue.Null)
                else -> if (c == '-' || c.isDigit()) num() else throw JsonParseException("Unexpected character '$c'", i)
            }
        }
        fun lit(word: String, v: JsonValue): JsonValue {
            if (!s.startsWith(word, i)) throw JsonParseException("Expected $word", i)
            i += word.length
            return v
        }
        fun num(): JsonValue {
            val m = numRegex.find(s, i)?.takeIf { it.range.first == i } ?: throw JsonParseException("Invalid number", i)
            i += m.value.length
            return JsonValue.Num(m.value)
        }
        fun str(): String {
            i++ // opening quote
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) throw JsonParseException("Unterminated string", i)
                val c = s[i++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' -> {
                        if (i >= s.length) throw JsonParseException("Bad escape", i)
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> sb.append(e)
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                if (i + 4 > s.length) throw JsonParseException("Bad unicode escape", i)
                                sb.append(s.substring(i, i + 4).toIntOrNull(16)?.toChar() ?: throw JsonParseException("Bad unicode escape", i))
                                i += 4
                            }
                            else -> throw JsonParseException("Bad escape \\$e", i - 1)
                        }
                    }
                    c < ' ' -> throw JsonParseException("Control character in string", i - 1)
                    else -> sb.append(c)
                }
            }
        }
        fun obj(): JsonValue {
            i++
            val map = LinkedHashMap<String, JsonValue>()
            ws()
            if (i < s.length && s[i] == '}') { i++; return JsonValue.Obj(map) }
            while (true) {
                ws()
                if (i >= s.length || s[i] != '"') throw JsonParseException("Expected a quoted key", i)
                val k = str()
                ws()
                if (i >= s.length || s[i] != ':') throw JsonParseException("Expected ':'", i)
                i++; ws()
                map[k] = value()
                ws()
                if (i >= s.length) throw JsonParseException("Unterminated object", i)
                when (s[i]) {
                    ',' -> i++
                    '}' -> { i++; return JsonValue.Obj(map) }
                    else -> throw JsonParseException("Expected ',' or '}'", i)
                }
            }
        }
        fun arr(): JsonValue {
            i++
            val list = mutableListOf<JsonValue>()
            ws()
            if (i < s.length && s[i] == ']') { i++; return JsonValue.Arr(list) }
            while (true) {
                ws()
                list += value()
                ws()
                if (i >= s.length) throw JsonParseException("Unterminated array", i)
                when (s[i]) {
                    ',' -> i++
                    ']' -> { i++; return JsonValue.Arr(list) }
                    else -> throw JsonParseException("Expected ',' or ']'", i)
                }
            }
        }
    }
}
