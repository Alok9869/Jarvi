package com.jarvis.assistant.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class DevToolsTest {
    @Test fun jsonRoundTripKeepsOrder() {
        val v = Json.parse("""{"b":1,"a":[true,null,"x\n"],"c":{"d":-2.5e3}}""")
        assertEquals("""{"b":1,"a":[true,null,"x\n"],"c":{"d":-2.5e3}}""", Json.minify(v))
        assertTrue(Json.format(v).contains("\n  \"a\": [\n    true,"))
    }

    @Test fun jsonErrorsReportPosition() {
        val e = runCatching { Json.parse("""{"a":1,}""") }.exceptionOrNull()
        assertTrue(e is JsonParseException)
        assertEquals(7, (e as JsonParseException).position)
    }

    @Test fun jsonDiff() {
        val d = Json.diff(Json.parse("""{"a":1,"b":[1,2],"c":"x"}"""), Json.parse("""{"a":1.0,"b":[1,3,4],"d":null}"""))
        assertEquals(listOf("~ $.b[1]: 2 → 3", "+ $.b[2] added: 4", "− $.c removed (was \"x\")", "+ $.d added: null"), d)
    }

    @Test fun xmlFormat() {
        val out = Xml.format("<?xml version=\"1.0\"?><a><b>hi</b><c/><d><e>1</e></d></a>")
        assertEquals("<?xml version=\"1.0\"?>\n<a>\n  <b>hi</b>\n  <c/>\n  <d>\n    <e>1</e>\n  </d>\n</a>", out)
    }

    @Test fun base64() {
        assertEquals("SmFydmlz", Codec.base64Encode("Jarvis"))
        assertEquals("नमस्ते", Codec.base64Decode(Codec.base64Encode("नमस्ते")))
        assertEquals(3, Codec.uuids(3).toSet().size)
    }

    @Test fun cron() {
        val c = CronExpression.parse("30 8 * * 1-5")
        assertEquals("At 08:30 on Monday, Tuesday, Wednesday, Thursday, Friday", c.describe())
        val next = c.next(LocalDateTime.of(2026, 12, 25, 9, 0), 2) // Friday after 08:30
        assertEquals(listOf(LocalDateTime.of(2026, 12, 28, 8, 30), LocalDateTime.of(2026, 12, 29, 8, 30)), next)
        assertEquals(LocalDateTime.of(2026, 12, 21, 10, 15), CronExpression.parse("*/15 * * * *").next(LocalDateTime.of(2026, 12, 21, 10, 0), 1).single())
        assertEquals(LocalDateTime.of(2027, 1, 1, 0, 0), CronExpression.parse("@monthly").next(LocalDateTime.of(2026, 12, 21, 10, 0), 1).single())
        assertTrue(runCatching { CronExpression.parse("61 * * * *") }.isFailure)
    }

    @Test fun icsRoundTrip() {
        val ev = Ics.Event("t1@jarvis", "Study Java, chapter 3", "line1\nline2", LocalDateTime.of(2026, 12, 22, 20, 0), false, "WEEKLY")
        val text = Ics.export(listOf(ev), LocalDateTime.of(2026, 12, 21, 10, 0))
        assertTrue(text.contains("SUMMARY:Study Java\\, chapter 3"))
        val back = Ics.parse(text).single()
        assertEquals(ev, back)
        val allDay = Ics.parse("BEGIN:VCALENDAR\nBEGIN:VEVENT\nDTSTART;VALUE=DATE:20261225\nSUMMARY:Holiday\nEND:VEVENT\nEND:VCALENDAR").single()
        assertTrue(allDay.allDay)
    }
}
