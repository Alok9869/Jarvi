package com.jarvis.assistant.engine

import java.math.BigDecimal
import java.math.RoundingMode

/** Converts simple spoken number words ("five hundred", "two thousand three hundred") to digits. */
object NumberWords {
    private val units = mapOf(
        "zero" to 0, "one" to 1, "a" to 1, "an" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12,
        "thirteen" to 13, "fourteen" to 14, "fifteen" to 15, "sixteen" to 16, "seventeen" to 17,
        "eighteen" to 18, "nineteen" to 19, "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
        "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90,
    )
    private val scales = mapOf("hundred" to 100L, "thousand" to 1_000L, "lakh" to 100_000L, "lakhs" to 100_000L)

    private val wordPattern = (units.keys.filter { it != "a" && it != "an" } + scales.keys)
        .sortedByDescending { it.length }.joinToString("|")

    /** A run of number words, e.g. "two thousand five hundred". */
    private val runRegex = Regex("\\b(?:(?:a|an|$wordPattern)(?:[\\s-]+(?:and\\s+)?(?:$wordPattern))*)\\b")

    fun replaceWithDigits(text: String): String = runRegex.replace(text) { m ->
        val words = m.value.split(Regex("[\\s-]+")).filter { it.isNotBlank() && it != "and" }
        // A lone "a"/"an" stays a word ("add a task"), but "an hour" style is handled by callers.
        if (words.size == 1 && (words[0] == "a" || words[0] == "an")) return@replace m.value
        val value = parse(words) ?: return@replace m.value
        value.toString()
    }

    private fun parse(words: List<String>): Long? {
        var total = 0L
        var current = 0L
        var any = false
        for (w in words) {
            val u = units[w]
            val s = scales[w]
            when {
                u != null -> { current += u; any = true }
                s != null -> {
                    if (current == 0L) current = 1
                    if (s == 100L) current *= s else { total += current * s; current = 0 }
                    any = true
                }
                else -> return null
            }
        }
        return if (any) total + current else null
    }
}

object AmountParser {
    private const val CURRENCY = "(?:₹|rs\\.?|inr|rupees?|rupaye|rupaiya|bucks)"
    private val numberCore = "(\\d{1,3}(?:,\\d{2,3})+|\\d+)(?:\\.(\\d{1,2}))?\\s*(k|lakh|lakhs|thousand)?"
    private val prefixed = Regex("(?:₹|\\brs\\.?|\\binr)\\s*$numberCore", RegexOption.IGNORE_CASE)
    private val suffixed = Regex("\\b$numberCore\\s*$CURRENCY", RegexOption.IGNORE_CASE)
    private val bare = Regex("\\b$numberCore\\b", RegexOption.IGNORE_CASE)

    data class Match(val amount: Double, val range: IntRange)

    /** Finds a money amount. Amounts with an explicit currency are preferred over bare numbers. */
    fun find(text: String, allowBare: Boolean = true): Match? {
        prefixed.find(text)?.let { return it.toMatch() }
        suffixed.find(text)?.let { return it.toMatch() }
        if (!allowBare) return null
        return bare.findAll(text).firstOrNull()?.toMatch()
    }

    private fun MatchResult.toMatch(): Match? {
        val whole = groupValues[1].replace(",", "")
        val frac = groupValues[2]
        val scale = when (groupValues[3].lowercase()) {
            "k", "thousand" -> 1_000.0
            "lakh", "lakhs" -> 100_000.0
            else -> 1.0
        }
        val base = (if (frac.isNotEmpty()) "$whole.$frac" else whole).toDoubleOrNull() ?: return null
        return Match(base * scale, range)
    }
}

object Money {
    /** Indian-style grouping: 1,23,45,678. */
    fun format(amount: Double, symbol: String = "₹"): String {
        val negative = amount < 0
        val rounded = BigDecimal(kotlin.math.abs(amount)).setScale(2, RoundingMode.HALF_UP)
        val whole = rounded.toBigInteger().toString()
        val paise = rounded.remainder(BigDecimal.ONE).movePointRight(2).toInt()
        val grouped = if (whole.length <= 3) whole else {
            val last3 = whole.takeLast(3)
            val rest = whole.dropLast(3)
            val restGrouped = rest.reversed().chunked(2).joinToString(",").reversed()
            "$restGrouped,$last3"
        }
        val body = if (paise != 0) "$grouped.${paise.toString().padStart(2, '0')}" else grouped
        return (if (negative) "-" else "") + symbol + body
    }

    /** Words that read naturally in speech: "₹500" -> "500 rupees". */
    fun spoken(amount: Double): String = format(amount, symbol = "").let { "$it rupees" }
}
