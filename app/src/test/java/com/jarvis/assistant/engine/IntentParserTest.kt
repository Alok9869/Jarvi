package com.jarvis.assistant.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class IntentParserTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    // Monday 21 December 2026, 10:00
    private val clock = Clock.fixed(LocalDateTime.of(2026, 12, 21, 10, 0).atZone(zone).toInstant(), zone)
    private val parser = IntentParser(clock)
    private fun p(s: String, ctx: ConversationContext = ConversationContext()) = parser.parse(s, ctx)

    @Test fun reminderWithEveningTime() {
        val i = p("Remind me to study Java at 8 PM.") as AssistantIntent.AddReminder
        assertEquals("Study Java", i.text)
        assertEquals(LocalDateTime.of(2026, 12, 21, 20, 0), i.at)
    }

    @Test fun reminderWithWakeWordAndTomorrow() {
        val i = p("Jarvis, remind me tomorrow at 7:30 am to call the bank") as AssistantIntent.AddReminder
        assertEquals("Call the bank", i.text)
        assertEquals(LocalDateTime.of(2026, 12, 22, 7, 30), i.at)
    }

    @Test fun reminderRelative() {
        val i = p("remind me in 30 minutes to stretch") as AssistantIntent.AddReminder
        assertEquals("Stretch", i.text)
        assertEquals(LocalDateTime.of(2026, 12, 21, 10, 30), i.at)
    }

    @Test fun reminderBareHourAfterMorningMeansEvening() {
        val i = p("remind me to call mom at 8") as AssistantIntent.AddReminder
        assertEquals(LocalDateTime.of(2026, 12, 21, 20, 0), i.at)
    }

    @Test fun reminderWithoutTimeThenFollowUp() {
        val first = p("remind me to pay rent") as AssistantIntent.AddReminder
        assertNull(first.at)
        val second = p("at 6 pm", ConversationContext(lastIntent = first)) as AssistantIntent.AddReminder
        assertEquals("Pay rent", second.text)
        assertEquals(LocalDateTime.of(2026, 12, 21, 18, 0), second.at)
    }

    @Test fun expenseRupees() {
        val i = p("Add 500 rupees for petrol.") as AssistantIntent.AddExpense
        assertEquals(500.0, i.amount, 0.001)
        assertEquals("Petrol", i.category)
        assertNull(i.note)
    }

    @Test fun expenseSynonymKeepsNote() {
        val i = p("spent ₹1,250 on lunch with friends yesterday") as AssistantIntent.AddExpense
        assertEquals(1250.0, i.amount, 0.001)
        assertEquals("Food", i.category)
        assertEquals("Lunch with friends", i.note)
        assertEquals(LocalDate.of(2026, 12, 20), i.date)
    }

    @Test fun expenseNumberWords() {
        val i = p("add five hundred rupees for medicines") as AssistantIntent.AddExpense
        assertEquals(500.0, i.amount, 0.001)
        assertEquals("Medicines", i.category)
    }

    @Test fun expenseHindi() {
        val i = p("पेट्रोल के लिए 300 रुपये जोड़ो") as AssistantIntent.AddExpense
        assertEquals(300.0, i.amount, 0.001)
        assertEquals("Petrol", i.category)
    }

    @Test fun expenseFollowUp() {
        val first = p("add 350 rupees for food")
        val second = p("and 200 for petrol", ConversationContext(lastIntent = first)) as AssistantIntent.AddExpense
        assertEquals(200.0, second.amount, 0.001)
        assertEquals("Petrol", second.category)
    }

    @Test fun income() {
        val i = p("received 45000 salary") as AssistantIntent.AddIncome
        assertEquals(45000.0, i.amount, 0.001)
        assertEquals("Salary", i.source)
    }

    @Test fun spendingThisMonth() {
        val i = p("How much money have I spent this month?") as AssistantIntent.SpendingQuery
        assertEquals(Period.THIS_MONTH, i.period)
        assertNull(i.category)
    }

    @Test fun spendingWeekAndFollowUp() {
        val first = p("Show my spending this week") as AssistantIntent.SpendingQuery
        assertEquals(Period.THIS_WEEK, first.period)
        val second = p("what about last month", ConversationContext(lastIntent = first)) as AssistantIntent.SpendingQuery
        assertEquals(Period.LAST_MONTH, second.period)
        val third = p("what about food", ConversationContext(lastIntent = second)) as AssistantIntent.SpendingQuery
        assertEquals(Period.LAST_MONTH, third.period)
        assertEquals("Food", third.category)
    }

    @Test fun budgetRemaining() {
        val i = p("How much is remaining in my petrol budget?") as AssistantIntent.BudgetRemaining
        assertEquals("Petrol", i.category)
    }

    @Test fun createTask() {
        val i = p("Create a task to learn Kafka.") as AssistantIntent.CreateTask
        assertEquals("Learn Kafka", i.title)
        assertNull(i.due)
        assertEquals(1, i.priority)
    }

    @Test fun createTaskWithDeadlineAndPriority() {
        val i = p("add a task to finish the resume by friday high priority") as AssistantIntent.CreateTask
        assertEquals("Finish the resume", i.title)
        assertEquals(LocalDate.of(2026, 12, 25), i.due!!.toLocalDate())
        assertEquals(2, i.priority)
    }

    @Test fun focusTimer() {
        val i = p("Start a 45-minute focus timer.") as AssistantIntent.StartFocus
        assertEquals(45, i.minutes)
        assertTrue(p("stop the focus timer") is AssistantIntent.StopFocus)
        assertEquals(25, (p("start a pomodoro") as AssistantIntent.StartFocus).minutes)
    }

    @Test fun schedule() {
        val i = p("Jarvis, what's my schedule today?") as AssistantIntent.ShowSchedule
        assertEquals(LocalDate.of(2026, 12, 21), i.date)
        val t = p("what do i have tomorrow") as AssistantIntent.ShowSchedule
        assertEquals(LocalDate.of(2026, 12, 22), t.date)
    }

    @Test fun deadlines() {
        assertTrue(p("Show my upcoming deadlines.") is AssistantIntent.UpcomingDeadlines)
    }

    @Test fun openDeveloper() {
        val i = p("Open my developer workspace.") as AssistantIntent.OpenSection
        assertEquals(Section.DEVELOPER, i.section)
    }

    @Test fun phase2Intents() {
        assertEquals(AssistantIntent.LogHealth(HealthType.SLEEP, 6.5, ""), p("I slept 6.5 hours"))
        assertEquals(AssistantIntent.LogHealth(HealthType.INSULIN, 8.0, "Novorapid"), p("took 8 units of novorapid insulin"))
        assertEquals(AssistantIntent.LogHealth(HealthType.SMOKING, 2.0, ""), p("smoked 2 cigarettes"))
        assertEquals(AssistantIntent.LogFuel(450.0, 4.2, 15230.0), p("filled petrol ₹450 4.2 litres odometer 15230"))
        assertEquals(AssistantIntent.LogOdometer(15300.0), p("odometer is 15300"))
        assertEquals(AssistantIntent.AddLearning(LearningTrack.DSA, "Two sum", "EASY"), p("add dsa problem two sum easy"))
        assertEquals(AssistantIntent.AddLearning(LearningTrack.SPRING, "Spring security", ""), p("add spring security to my spring boot tracker"))
        assertTrue(p("start a pomodoro") is AssistantIntent.StartFocus && (p("start a pomodoro") as AssistantIntent.StartFocus).pomodoro)
        // A reminder that mentions a workout is still a reminder.
        assertTrue(p("remind me to workout for 30 minutes at 6 pm") is AssistantIntent.AddReminder)
        assertTrue(p("add 500 rupees for petrol") is AssistantIntent.AddExpense)
    }

    @Test fun briefing() {
        assertEquals(BriefingKind.MORNING, (p("Give me my morning briefing.") as AssistantIntent.Briefing).kind)
        assertEquals(BriefingKind.EVENING, (p("how was my day") as AssistantIntent.Briefing).kind)
    }

    @Test fun rememberAndRecall() {
        val i = p("Remember that I have an interview tomorrow.") as AssistantIntent.Remember
        assertEquals("I have an interview tomorrow", i.fact)
        val r = p("what do you remember about interview") as AssistantIntent.Recall
        assertEquals("interview", r.query)
        assertNull((p("what do you know about me") as AssistantIntent.Recall).query)
    }

    @Test fun notes() {
        assertEquals("Buy chain lube", (p("take a note: buy chain lube") as AssistantIntent.CreateNote).text)
        assertEquals("kafka", (p("search my notes for kafka") as AssistantIntent.SearchNotes).query)
    }

    @Test fun completeTask() {
        assertEquals("learn kafka", (p("mark learn kafka as done") as AssistantIntent.CompleteTask).query)
    }

    @Test fun misc() {
        assertTrue(p("what time is it") is AssistantIntent.TellTime)
        assertTrue(p("undo") is AssistantIntent.Undo)
        assertTrue(p("hello") is AssistantIntent.Greeting)
        assertTrue(p("blorp the snorkel") is AssistantIntent.Unknown)
    }
}
