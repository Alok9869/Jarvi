package com.jarvis.assistant.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class ParsingUtilsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 21, 10, 0).atZone(zone).toInstant(), zone)

    @Test fun moneyIndianGrouping() {
        assertEquals("₹500", Money.format(500.0))
        assertEquals("₹1,23,456", Money.format(123456.0))
        assertEquals("₹12,34,567.50", Money.format(1234567.5))
        assertEquals("-₹1,000", Money.format(-1000.0))
    }

    @Test fun amounts() {
        assertEquals(1500.0, AmountParser.find("rs 1.5k for travel")!!.amount, 0.001)
        assertEquals(200000.0, AmountParser.find("2 lakh rupees")!!.amount, 0.001)
        assertEquals(1250.0, AmountParser.find("₹1,250")!!.amount, 0.001)
        assertNull(AmountParser.find("no numbers here"))
    }

    @Test fun numberWords() {
        assertEquals("add 2500 rupees", NumberWords.replaceWithDigits("add two thousand five hundred rupees"))
        assertEquals("add a task", NumberWords.replaceWithDigits("add a task"))
        assertEquals("call someone", NumberWords.replaceWithDigits("call someone"))
    }

    @Test fun dates() {
        val tp = TimeParser(clock)
        assertEquals(LocalDate.of(2026, 12, 25), tp.parse("on 25 december").date)
        assertEquals(LocalDate.of(2027, 1, 5), tp.parse("on 5/1").date)
        assertEquals(LocalDate.of(2026, 12, 28), tp.parse("next monday").date)
        assertEquals(LocalDate.of(2026, 12, 23), tp.parse("day after tomorrow").date)
        val past = tp.resolve(tp.parse("at 9 am"))
        assertEquals(LocalDateTime.of(2026, 12, 22, 9, 0), past) // 9 AM already passed today
        assertEquals(LocalDateTime.of(2026, 12, 21, 12, 0), tp.resolve(tp.parse("at noon")))
    }

    @Test fun categories() {
        assertEquals("Motorcycle", Categories.match("bike service"))
        assertEquals("Travel", Categories.match("uber to office"))
        assertEquals("Gym", Categories.match("gym", listOf("Food", "Gym")))
        assertNull(Categories.match("something odd"))
    }
}
