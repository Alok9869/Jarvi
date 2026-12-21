package com.jarvis.assistant.engine

import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/**
 * Extracts a date and/or time from free text and returns the text with that expression removed.
 * Handles: "at 8 PM", "8:30 am", "at 20:00", "noon", "in 30 minutes", "in 2 hours", "today",
 * "tonight", "tomorrow", "day after tomorrow", "on monday", "next friday", "on 25 december",
 * "december 25", "25/12", "this evening".
 */
class TimeParser(private val clock: Clock) {

    data class Result(
        val date: LocalDate?,
        val time: LocalTime?,
        val relative: LocalDateTime?,
        val remainder: String,
    ) {
        val found: Boolean get() = date != null || time != null || relative != null
    }

    private val months = listOf(
        "jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec",
    )
    private val monthPattern =
        "(january|february|march|april|may|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sept|sep|oct|nov|dec)"
    private val weekdays = mapOf(
        "monday" to DayOfWeek.MONDAY, "tuesday" to DayOfWeek.TUESDAY, "wednesday" to DayOfWeek.WEDNESDAY,
        "thursday" to DayOfWeek.THURSDAY, "friday" to DayOfWeek.FRIDAY, "saturday" to DayOfWeek.SATURDAY,
        "sunday" to DayOfWeek.SUNDAY,
    )

    private val relativeRegex =
        Regex("\\b(?:in|after)\\s+(\\d+|an?|half an?)\\s*(minutes?|mins?|hours?|hrs?|days?)\\b")
    private val ampmRegex =
        Regex("\\b(?:at\\s+|by\\s+|around\\s+)?(\\d{1,2})(?:[:.](\\d{2}))?\\s*(a\\.?\\s?m\\.?|p\\.?\\s?m\\.?)(?=\\s|$|[,.!?])")
    private val twentyFourRegex = Regex("\\b(?:at|by|around)\\s+(\\d{1,2})[:.](\\d{2})\\b")
    private val bareAtRegex = Regex("\\b(?:at|by|around)\\s+(\\d{1,2})(?:\\s*o'?clock)?\\b(?![:./\\d])")
    private val oclockRegex = Regex("\\b(\\d{1,2})\\s*o'?clock\\b")
    private val namedTimeRegex = Regex("\\b(?:at\\s+|by\\s+)?(noon|midday|midnight)\\b")
    private val dayPartRegex = Regex("\\b(this morning|this afternoon|this evening|tonight|in the morning|in the evening|in the afternoon)\\b")
    private val dayWordRegex = Regex("\\b(?:on\\s+|by\\s+)?(day after tomorrow|tomorrow|tmrw|today|yesterday)\\b")
    private val weekdayRegex = Regex("\\b(?:on\\s+|by\\s+)?(next|this|coming)?\\s*(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b")
    private val dayMonthRegex = Regex("\\b(?:on\\s+|by\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?$monthPattern\\b")
    private val monthDayRegex = Regex("\\b(?:on\\s+|by\\s+)?$monthPattern\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b")
    private val numericDateRegex = Regex("\\b(?:on\\s+|by\\s+)?(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{2,4}))?\\b")

    fun parse(input: String): Result {
        var text = input
        val now = LocalDateTime.now(clock)
        val today = now.toLocalDate()
        var date: LocalDate? = null
        var time: LocalTime? = null
        var relative: LocalDateTime? = null
        var dayPart: String? = null

        fun cut(m: MatchResult) {
            text = text.removeRange(m.range).let { " $it " }
        }

        relativeRegex.find(text)?.let { m ->
            val qty = when (val q = m.groupValues[1]) {
                "a", "an" -> 1L
                "half a", "half an" -> 0L
                else -> q.toLong()
            }
            val unit = m.groupValues[2]
            relative = when {
                unit.startsWith("min") -> now.plusMinutes(qty)
                unit.startsWith("h") -> if (m.groupValues[1].startsWith("half")) now.plusMinutes(30) else now.plusHours(qty)
                else -> now.plusDays(qty)
            }
            cut(m)
        }

        numericDateRegex.find(text)?.let { m ->
            val d = m.groupValues[1].toInt()
            val mo = m.groupValues[2].toInt()
            val yRaw = m.groupValues[3]
            if (d in 1..31 && mo in 1..12) {
                val y = when {
                    yRaw.isEmpty() -> today.year
                    yRaw.length == 2 -> 2000 + yRaw.toInt()
                    else -> yRaw.toInt()
                }
                runCatching { LocalDate.of(y, mo, d) }.getOrNull()?.let {
                    date = if (yRaw.isEmpty() && it.isBefore(today)) it.plusYears(1) else it
                    cut(m)
                }
            }
        }

        if (date == null) {
            (dayMonthRegex.find(text)?.let { it to Pair(it.groupValues[1], it.groupValues[2]) }
                ?: monthDayRegex.find(text)?.let { it to Pair(it.groupValues[2], it.groupValues[1]) })
                ?.let { (m, dm) ->
                    val monthIdx = months.indexOf(dm.second.take(3))
                    val d = dm.first.toInt()
                    if (monthIdx >= 0) {
                        runCatching { LocalDate.of(today.year, monthIdx + 1, d) }.getOrNull()?.let {
                            date = if (it.isBefore(today)) it.plusYears(1) else it
                            cut(m)
                        }
                    }
                }
        }

        if (date == null) {
            dayWordRegex.find(text)?.let { m ->
                date = when (m.groupValues[1]) {
                    "today" -> today
                    "tomorrow", "tmrw" -> today.plusDays(1)
                    "yesterday" -> today.minusDays(1)
                    else -> today.plusDays(2)
                }
                cut(m)
            }
        }

        if (date == null) {
            weekdayRegex.find(text)?.let { m ->
                val dow = weekdays.getValue(m.groupValues[2])
                val modifier = m.groupValues[1]
                var d = if (today.dayOfWeek == dow) today else today.with(TemporalAdjusters.next(dow))
                // "next friday" on a friday means a week later; otherwise the coming one.
                if (modifier == "next" && d == today) d = today.plusWeeks(1)
                date = d
                cut(m)
            }
        }

        ampmRegex.find(text)?.let { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].ifEmpty { "0" }.toInt()
            val pm = m.groupValues[3].startsWith("p")
            if (h in 1..12 && min in 0..59) {
                val hour24 = when {
                    pm && h != 12 -> h + 12
                    !pm && h == 12 -> 0
                    else -> h
                }
                time = LocalTime.of(hour24, min)
                cut(m)
            }
        }

        if (time == null) {
            twentyFourRegex.find(text)?.let { m ->
                val h = m.groupValues[1].toInt()
                val min = m.groupValues[2].toInt()
                if (h in 0..23 && min in 0..59) {
                    time = LocalTime.of(h, min)
                    cut(m)
                }
            }
        }

        if (time == null) {
            namedTimeRegex.find(text)?.let { m ->
                time = if (m.groupValues[1] == "midnight") LocalTime.MIDNIGHT else LocalTime.NOON
                cut(m)
            }
        }

        dayPartRegex.find(text)?.let { m ->
            dayPart = m.groupValues[1]
            if (m.groupValues[1] == "tonight" && date == null) date = today
            cut(m)
        }

        if (time == null) {
            (bareAtRegex.find(text) ?: oclockRegex.find(text))?.let { m ->
                val h = m.groupValues[1].toInt()
                if (h in 0..23) {
                    time = resolveBareHour(h, dayPart, date, now)
                    cut(m)
                }
            }
        }

        if (time == null && dayPart != null) {
            time = when {
                dayPart!!.contains("morning") -> LocalTime.of(9, 0)
                dayPart!!.contains("afternoon") -> LocalTime.of(14, 0)
                else -> LocalTime.of(20, 0)
            }
        }

        val remainder = text.replace(Regex("\\s+"), " ").trim()
        return Result(date, time, relative, remainder)
    }

    /** "at 8" means 8 PM if it is already past 8 AM today and no morning was mentioned. */
    private fun resolveBareHour(h: Int, dayPart: String?, date: LocalDate?, now: LocalDateTime): LocalTime {
        if (h >= 13 || h == 0) return LocalTime.of(h, 0)
        val wantsEvening = dayPart != null && (dayPart.contains("evening") || dayPart == "tonight" || dayPart.contains("afternoon"))
        val wantsMorning = dayPart != null && dayPart.contains("morning")
        return when {
            wantsEvening -> LocalTime.of(if (h == 12) 12 else h + 12, 0)
            wantsMorning -> LocalTime.of(if (h == 12) 0 else h, 0)
            h <= 6 -> LocalTime.of(h + 12, 0) // "at 5" is almost never 5 AM
            date == null || date == now.toLocalDate() -> {
                val am = LocalTime.of(h, 0)
                if (am.isAfter(now.toLocalTime())) am else LocalTime.of(if (h == 12) 12 else h + 12, 0)
            }
            else -> LocalTime.of(h, 0)
        }
    }

    /**
     * Resolves a result to a concrete moment. A time with no date that has already passed today
     * moves to tomorrow. Returns null when nothing was found.
     */
    fun resolve(result: Result, defaultTime: LocalTime = LocalTime.of(9, 0)): LocalDateTime? {
        result.relative?.let { return it }
        val now = LocalDateTime.now(clock)
        val date = result.date
        val time = result.time
        return when {
            date != null && time != null -> LocalDateTime.of(date, time)
            date != null -> LocalDateTime.of(date, defaultTime)
            time != null -> {
                val candidate = LocalDateTime.of(now.toLocalDate(), time)
                if (candidate.isAfter(now)) candidate else candidate.plusDays(1)
            }
            else -> null
        }
    }
}
