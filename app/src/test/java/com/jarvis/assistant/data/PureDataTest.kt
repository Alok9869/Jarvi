package com.jarvis.assistant.data

import com.jarvis.assistant.data.repo.Csv
import com.jarvis.assistant.data.repo.Recurrence
import com.jarvis.assistant.data.repo.nextOccurrence
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class PureDataTest {
    @Test fun csvRoundTrip() {
        val rows = Csv.parse("date,type,amount,category,note\n2026-12-01T10:00,expense,500,Petrol,\"Shell, MG Road\"\n2026-12-02T10:00,expense,20,Food,\"said \"\"hi\"\"\"\n")
        assertEquals(3, rows.size)
        assertEquals("Shell, MG Road", rows[1][4])
        assertEquals("said \"hi\"", rows[2][4])
        assertEquals("\"a,b\"", Csv.escape("a,b"))
    }

    @Test fun recurrenceSkipsPastOccurrences() {
        val start = LocalDateTime.of(2026, 12, 1, 8, 0)
        val now = LocalDateTime.of(2026, 12, 21, 10, 0)
        assertEquals(LocalDateTime.of(2026, 12, 22, 8, 0), nextOccurrence(start, Recurrence.DAILY, now))
        assertEquals(LocalDateTime.of(2026, 12, 22, 8, 0), nextOccurrence(start, Recurrence.WEEKLY, now))
        assertEquals(LocalDateTime.of(2027, 1, 1, 8, 0), nextOccurrence(start, Recurrence.MONTHLY, now))
        assertEquals(null, nextOccurrence(start, Recurrence.NONE, now))
    }
}
