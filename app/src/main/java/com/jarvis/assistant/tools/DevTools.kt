package com.jarvis.assistant.tools

import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.Base64
import java.util.UUID

/** Indents XML without a DOM parser; tolerant of fragments, comments, CDATA and declarations. */
object Xml {
    fun format(input: String, indent: Int = 2): String {
        val tokens = Regex("(<\\?[\\s\\S]*?\\?>|<!--[\\s\\S]*?-->|<!\\[CDATA\\[[\\s\\S]*?\\]\\]>|<![^>]*>|</[^>]+>|<[^>]+/>|<[^>]+>|[^<]+)")
            .findAll(input.trim()).map { it.value }.toList()
        if (tokens.isEmpty()) return ""
        val sb = StringBuilder()
        var level = 0
        var i = 0
        fun pad() = " ".repeat(indent * level.coerceAtLeast(0))
        while (i < tokens.size) {
            val t = tokens[i]
            when {
                t.isBlank() -> {}
                t.startsWith("</") -> { level--; sb.append(pad()).append(t).append('\n') }
                t.startsWith("<?") || t.startsWith("<!") || t.endsWith("/>") -> sb.append(pad()).append(t).append('\n')
                t.startsWith("<") -> {
                    // <a>text</a> stays on one line
                    val next = tokens.getOrNull(i + 1)
                    val after = tokens.getOrNull(i + 2)
                    if (next != null && !next.startsWith("<") && after != null && after.startsWith("</")) {
                        sb.append(pad()).append(t).append(next.trim()).append(after).append('\n')
                        i += 3
                        continue
                    }
                    sb.append(pad()).append(t).append('\n')
                    level++
                }
                else -> sb.append(pad()).append(t.trim()).append('\n')
            }
            i++
        }
        if (level != 0) throw IllegalArgumentException("Unbalanced tags (depth $level at end)")
        return sb.toString().trimEnd()
    }
}

object Codec {
    fun base64Encode(s: String, urlSafe: Boolean = false): String =
        (if (urlSafe) Base64.getUrlEncoder() else Base64.getEncoder()).encodeToString(s.toByteArray(Charsets.UTF_8))

    fun base64Decode(s: String): String {
        val clean = s.trim().replace("\\s".toRegex(), "")
        val bytes = runCatching { Base64.getDecoder().decode(clean) }.getOrElse { Base64.getUrlDecoder().decode(clean) }
        return String(bytes, Charsets.UTF_8)
    }

    fun uuids(n: Int): List<String> = List(n.coerceIn(1, 50)) { UUID.randomUUID().toString() }
}

/** Standard 5-field cron (minute hour day-of-month month day-of-week). */
class CronExpression private constructor(
    private val minutes: Set<Int>,
    private val hours: Set<Int>,
    private val days: Set<Int>,
    private val months: Set<Int>,
    private val weekdays: Set<Int>,
    private val dayRestricted: Boolean,
    private val weekdayRestricted: Boolean,
    val fields: List<String>,
) {
    fun matches(t: LocalDateTime): Boolean {
        val dow = t.dayOfWeek.value % 7 // Sunday = 0
        val dayOk = when {
            dayRestricted && weekdayRestricted -> t.dayOfMonth in days || dow in weekdays
            dayRestricted -> t.dayOfMonth in days
            weekdayRestricted -> dow in weekdays
            else -> true
        }
        return t.minute in minutes && t.hour in hours && t.monthValue in months && dayOk
    }

    fun next(after: LocalDateTime, count: Int): List<LocalDateTime> {
        val out = mutableListOf<LocalDateTime>()
        var t = after.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1)
        val limit = after.plusYears(5)
        while (out.size < count && t.isBefore(limit)) {
            if (t.monthValue !in months) { t = t.withDayOfMonth(1).withHour(0).withMinute(0).plusMonths(1); continue }
            if (!dayMatches(t)) { t = t.withHour(0).withMinute(0).plusDays(1); continue }
            if (t.hour !in hours) { t = t.withMinute(0).plusHours(1); continue }
            if (t.minute in minutes) out += t
            t = t.plusMinutes(1)
        }
        return out
    }

    private fun dayMatches(t: LocalDateTime): Boolean {
        val dow = t.dayOfWeek.value % 7
        return when {
            dayRestricted && weekdayRestricted -> t.dayOfMonth in days || dow in weekdays
            dayRestricted -> t.dayOfMonth in days
            weekdayRestricted -> dow in weekdays
            else -> true
        }
    }

    fun describe(): String {
        val (m, h, dom, mon, dow) = fields
        val time = when {
            m == "*" && h == "*" -> "every minute"
            m.startsWith("*/") && h == "*" -> "every ${m.removePrefix("*/")} minutes"
            h == "*" -> "at minute ${list(m)} of every hour"
            h.startsWith("*/") -> "at minute ${list(m)} every ${h.removePrefix("*/")} hours"
            minutes.size == 1 && hours.size == 1 -> "at %02d:%02d".format(hours.first(), minutes.first())
            else -> "at minute ${list(m)} past hour ${list(h)}"
        }
        val parts = mutableListOf(time)
        if (dom != "*") parts += "on day ${list(dom)} of the month"
        if (dow != "*") parts += "on " + weekdays.sorted().joinToString(", ") { DAY_NAMES[it] }
        if (mon != "*") parts += "in " + months.sorted().joinToString(", ") { MONTH_NAMES[it - 1] }
        return parts.joinToString(" ").replaceFirstChar { it.uppercase() }
    }

    private fun list(f: String) = f.replace(",", ", ")

    companion object {
        private val DAY_NAMES = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
        private val MONTH_NAMES = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")
        private val DAY_ALIASES = mapOf("sun" to 0, "mon" to 1, "tue" to 2, "wed" to 3, "thu" to 4, "fri" to 5, "sat" to 6)
        private val MONTH_ALIASES = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
            .mapIndexed { i, n -> n to i + 1 }.toMap()
        private val MACROS = mapOf(
            "@yearly" to "0 0 1 1 *", "@annually" to "0 0 1 1 *", "@monthly" to "0 0 1 * *",
            "@weekly" to "0 0 * * 0", "@daily" to "0 0 * * *", "@midnight" to "0 0 * * *", "@hourly" to "0 * * * *",
        )

        fun parse(expr: String): CronExpression {
            val e = MACROS[expr.trim().lowercase()] ?: expr.trim()
            val f = e.split(Regex("\\s+"))
            require(f.size == 5) { "A cron expression needs 5 fields: minute hour day month weekday" }
            val dow = field(f[4], 0, 7, DAY_ALIASES).map { if (it == 7) 0 else it }.toSet()
            return CronExpression(
                field(f[0], 0, 59), field(f[1], 0, 23), field(f[2], 1, 31), field(f[3], 1, 12, MONTH_ALIASES), dow,
                f[2] != "*" && f[2] != "?", f[4] != "*" && f[4] != "?", f,
            )
        }

        private fun field(raw: String, min: Int, max: Int, aliases: Map<String, Int> = emptyMap()): Set<Int> {
            val out = sortedSetOf<Int>()
            for (part in raw.lowercase().split(',')) {
                val (rangePart, stepPart) = part.split('/').let { it[0] to it.getOrNull(1) }
                val step = stepPart?.toIntOrNull()?.also { require(it > 0) { "Step must be positive in '$part'" } } ?: 1
                fun v(s: String) = aliases[s] ?: s.toIntOrNull() ?: throw IllegalArgumentException("'$s' is not valid here")
                val (lo, hi) = when {
                    rangePart == "*" || rangePart == "?" -> min to max
                    rangePart.contains('-') -> rangePart.split('-').let { v(it[0]) to v(it[1]) }
                    else -> v(rangePart).let { it to if (stepPart != null) max else it }
                }
                require(lo in min..max && hi in min..max && lo <= hi) { "'$part' is outside $min–$max" }
                for (x in lo..hi step step) out += x
            }
            return out
        }
    }
}

/** Minimal iCalendar (RFC 5545) export/import for tasks and reminders. */
object Ics {
    data class Event(
        val uid: String,
        val summary: String,
        val description: String,
        val start: LocalDateTime,
        val allDay: Boolean,
        /** DAILY, WEEKLY, MONTHLY or null */
        val frequency: String?,
    )

    private val stamp = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val day = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd")

    fun export(events: List<Event>, now: LocalDateTime): String {
        val sb = StringBuilder()
        fun line(s: String) {
            // Fold lines longer than 75 octets.
            var rest = s
            var first = true
            while (rest.isNotEmpty()) {
                val take = if (first) 75 else 74
                sb.append(if (first) "" else " ").append(rest.take(take)).append("\r\n")
                rest = rest.drop(take)
                first = false
            }
        }
        line("BEGIN:VCALENDAR"); line("VERSION:2.0"); line("PRODID:-//JARVIS//Personal Assistant//EN"); line("CALSCALE:GREGORIAN")
        for (e in events) {
            line("BEGIN:VEVENT")
            line("UID:${e.uid}")
            line("DTSTAMP:${now.format(stamp)}")
            if (e.allDay) line("DTSTART;VALUE=DATE:${e.start.format(day)}") else line("DTSTART:${e.start.format(stamp)}")
            line("SUMMARY:${escape(e.summary)}")
            if (e.description.isNotBlank()) line("DESCRIPTION:${escape(e.description)}")
            e.frequency?.let { line("RRULE:FREQ=$it") }
            line("END:VEVENT")
        }
        line("END:VCALENDAR")
        return sb.toString()
    }

    fun parse(text: String): List<Event> {
        val unfolded = text.replace("\r\n", "\n").replace(Regex("\n[ \t]"), "")
        val out = mutableListOf<Event>()
        var cur: MutableMap<String, String>? = null
        for (raw in unfolded.lines()) {
            val l = raw.trimEnd()
            when {
                l == "BEGIN:VEVENT" || l == "BEGIN:VTODO" -> cur = mutableMapOf()
                (l == "END:VEVENT" || l == "END:VTODO") && cur != null -> {
                    toEvent(cur)?.let { out += it }
                    cur = null
                }
                cur != null && l.contains(':') -> {
                    val key = l.substringBefore(':')
                    val name = key.substringBefore(';').uppercase()
                    cur[name] = l.substringAfter(':')
                    if (key.contains("VALUE=DATE") && !key.contains("DATE-TIME")) cur["$name#date"] = "1"
                }
            }
        }
        return out
    }

    private fun toEvent(m: Map<String, String>): Event? {
        val startRaw = m["DTSTART"] ?: m["DUE"] ?: return null
        val allDay = m["DTSTART#date"] != null || startRaw.length == 8
        val start = runCatching {
            if (allDay) java.time.LocalDate.parse(startRaw.take(8), day).atStartOfDay()
            else {
                val t = LocalDateTime.parse(startRaw.take(15), stamp)
                if (startRaw.endsWith("Z")) t.atZone(java.time.ZoneOffset.UTC).withZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDateTime() else t
            }
        }.getOrNull() ?: return null
        val freq = m["RRULE"]?.split(';')?.firstOrNull { it.startsWith("FREQ=") }?.removePrefix("FREQ=")?.takeIf { it in setOf("DAILY", "WEEKLY", "MONTHLY") }
        return Event(m["UID"] ?: "", unescape(m["SUMMARY"] ?: "Untitled"), unescape(m["DESCRIPTION"] ?: ""), start, allDay, freq)
    }

    private fun escape(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n")
    private fun unescape(s: String) = s.replace("\\n", "\n").replace("\\N", "\n").replace("\\,", ",").replace("\\;", ";").replace("\\\\", "\\")
}
