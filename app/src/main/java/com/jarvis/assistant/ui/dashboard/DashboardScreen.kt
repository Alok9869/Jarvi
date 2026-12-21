package com.jarvis.assistant.ui.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.data.db.TaskEntity
import com.jarvis.assistant.data.prefs.DashboardWidget
import com.jarvis.assistant.engine.Money
import com.jarvis.assistant.ui.assistant.AssistantViewModel
import com.jarvis.assistant.ui.components.EmptyHint
import com.jarvis.assistant.ui.components.GlowProgress
import com.jarvis.assistant.ui.components.JarvisOrb
import com.jarvis.assistant.ui.components.Panel
import com.jarvis.assistant.ui.components.StatLine
import com.jarvis.assistant.ui.theme.LocalJarvisColors
import com.jarvis.assistant.util.Fmt
import com.jarvis.assistant.util.toLocalDateTime
import kotlinx.coroutines.delay
import java.time.LocalDateTime

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    vm: DashboardViewModel,
    assistant: AssistantViewModel,
    onOpenAssistant: () -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenFinance: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLifestyle: () -> Unit = {},
    onOpenDeveloper: () -> Unit = {},
) {
    val c = LocalJarvisColors.current
    val s by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val orb by assistant.orbState.collectAsStateWithLifecycle()
    val powerSave by assistant.powerSave.collectAsStateWithLifecycle()
    val lowPower = settings.lowPowerMode || (settings.autoLowPower && powerSave)

    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = LocalDateTime.now(); delay(1000) } }

    val greeting = when (now.hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..21 -> "Good evening"; else -> "Hello" }
    val name = settings.userName.ifBlank { null }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(96.dp).clickable(onClick = onOpenAssistant)) {
                    JarvisOrb(orb, Modifier.fillMaxSize(), intensity = settings.animationIntensity * 0.6f, lowPower = lowPower)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("COMMAND CENTER", style = MaterialTheme.typography.titleSmall, color = c.primary)
                    Text(now.format(Fmt.time), style = MaterialTheme.typography.displaySmall)
                    Text(now.format(Fmt.dayLong), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
                IconButton(onClick = onOpenSettings) { Icon(Icons.Filled.Settings, "Settings", tint = c.textSecondary) }
            }
            Text(
                "$greeting${name?.let { ", $it" } ?: ""}. " + summaryLine(s),
                style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, modifier = Modifier.padding(top = 8.dp),
            )
        }

        items(vm.visibleWidgets(settings), key = { it.name }) { w ->
            when (w) {
                DashboardWidget.AGENDA -> Panel(title = "Today's agenda", onClick = onOpenSchedule) {
                    val items = s.today.filter { !it.completed }
                    if (items.isEmpty()) EmptyHint("Nothing scheduled for today.")
                    items.take(6).forEach { TaskRow(it, onToggle = { vm.toggleDone(it) }) }
                }
                DashboardWidget.REMINDERS -> Panel(title = "Upcoming reminders", onClick = onOpenSchedule) {
                    val upcoming = s.open.filter { it.isReminder && it.dueAt != null }
                    if (upcoming.isEmpty()) EmptyHint("No upcoming reminders. Try “Remind me to… at 8 PM”.")
                    upcoming.take(4).forEach { StatLine(it.title, it.dueAt!!.toLocalDateTime().format(Fmt.dateTime)) }
                }
                DashboardWidget.TASKS -> Panel(title = "Pending tasks", onClick = onOpenSchedule) {
                    val tasks = s.open.filter { !it.isReminder }
                    if (tasks.isEmpty()) EmptyHint("No pending tasks.")
                    tasks.take(5).forEach { TaskRow(it, onToggle = { vm.toggleDone(it) }) }
                }
                DashboardWidget.EXPENSES -> Panel(title = "Monthly expenses", onClick = onOpenFinance) {
                    Text(Money.format(s.monthSpent), style = MaterialTheme.typography.headlineSmall, color = c.textPrimary)
                    Text("spent this month", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    Spacer(Modifier.height(8.dp))
                    val totals = s.categoryTotals.associate { it.category to it.total }
                    if (s.budgets.isEmpty()) {
                        s.categoryTotals.take(3).forEach { StatLine(it.category, Money.format(it.total)) }
                    } else s.budgets.take(4).forEach { b ->
                        val spent = totals[b.category] ?: 0.0
                        StatLine(b.category, "${Money.format(spent)} / ${Money.format(b.monthlyLimit)}", valueColor = if (spent > b.monthlyLimit) c.error else c.textPrimary)
                        GlowProgress((spent / b.monthlyLimit).toFloat(), over = spent > b.monthlyLimit)
                        Spacer(Modifier.height(6.dp))
                    }
                }
                DashboardWidget.SAVINGS -> Panel(title = "Savings progress", onClick = onOpenFinance) {
                    if (s.savings.isEmpty()) EmptyHint("No savings goals yet. Add one in Finance.")
                    s.savings.take(3).forEach { g ->
                        StatLine(g.name, "${Money.format(g.saved)} / ${Money.format(g.target)}")
                        GlowProgress((g.saved / g.target).toFloat())
                        Spacer(Modifier.height(6.dp))
                    }
                }
                DashboardWidget.NOTES -> Panel(title = "Quick notes", onClick = onOpenNotes) {
                    if (s.notes.isEmpty()) EmptyHint("No notes yet.")
                    s.notes.forEach { n ->
                        Text((if (n.favorite) "★ " else "") + n.title, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                DashboardWidget.FOCUS -> FocusPanel(settings.focusEndAt, settings.focusLabel, settings.focusMinutes, onStop = { vm.stopFocus() }, onStart = { assistant.submit("start a 25 minute focus timer") })
                DashboardWidget.HABITS -> Panel(title = "Habit progress", onClick = onOpenLifestyle) {
                    if (s.habits.isEmpty()) EmptyHint("No habits yet. Add them in Lifestyle.")
                    else {
                        val done = s.habits.count { it.done }
                        GlowProgress(done / s.habits.size.toFloat())
                        Text("$done of ${s.habits.size} done today", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            s.habits.forEach { h ->
                                androidx.compose.material3.FilterChip(h.done, { vm.toggleHabit(h) }, label = { Text(h.name) })
                            }
                        }
                    }
                }
                DashboardWidget.PROJECTS -> Panel(title = "Active projects", onClick = onOpenDeveloper) {
                    if (s.projects.isEmpty()) EmptyHint("No active projects. Add one in the Developer workspace.")
                    s.projects.forEach { p ->
                        StatLine(p.name, if (p.total > 0) "${p.done}/${p.total}" else (p.deadline?.let { "due " + it.toLocalDateTime().toLocalDate().format(Fmt.dayShort) } ?: ""))
                        if (p.total > 0) GlowProgress(p.done / p.total.toFloat())
                        Spacer(Modifier.height(6.dp))
                    }
                }
                DashboardWidget.QUICK_ACTIONS -> Panel(title = "Quick actions") {
                    if (settings.quickActions.isEmpty()) EmptyHint("Choose quick actions in Settings.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        settings.quickActions.forEach { a ->
                            AssistChip(
                                onClick = { assistant.submit(a.command); onOpenAssistant() },
                                label = { Text(a.label) },
                                colors = AssistChipDefaults.assistChipColors(labelColor = c.textPrimary),
                                border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = c.primary.copy(alpha = 0.5f)),
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

private fun summaryLine(s: DashboardState): String {
    val open = s.today.count { !it.completed }
    return when {
        open == 0 && s.open.isEmpty() -> "Your day is clear."
        open == 0 -> "Nothing scheduled today; ${s.open.size} open task${if (s.open.size == 1) "" else "s"}."
        else -> "$open item${if (open == 1) "" else "s"} on today's agenda."
    }
}

@Composable
fun TaskRow(t: TaskEntity, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalJarvisColors.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = t.completed, onCheckedChange = { onToggle() }, colors = CheckboxDefaults.colors(checkedColor = c.primary, uncheckedColor = c.textSecondary))
        Column(Modifier.weight(1f)) {
            Text(
                (if (t.priority == 2) "! " else "") + t.title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (t.completed) c.textSecondary else c.textPrimary,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            t.dueAt?.let {
                Text((if (t.isReminder) "Reminder · " else "Due · ") + it.toLocalDateTime().format(Fmt.dateTime), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
        }
    }
}

@Composable
private fun FocusPanel(endAt: Long, label: String, minutes: Int, onStop: () -> Unit, onStart: () -> Unit) {
    val c = LocalJarvisColors.current
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endAt) { while (endAt > 0) { now = System.currentTimeMillis(); delay(1000) } }
    Panel(title = "Focus timer") {
        val remaining = (endAt - now).coerceAtLeast(0)
        if (endAt == 0L || remaining == 0L) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("No session running.", color = c.textSecondary, modifier = Modifier.weight(1f))
                TextButton(onClick = onStart) { Text("Start 25 min") }
            }
        } else {
            val mm = remaining / 60_000
            val ss = (remaining / 1000) % 60
            Text("%02d:%02d".format(mm, ss), style = MaterialTheme.typography.displaySmall)
            if (label.isNotBlank()) Text(label, color = c.textSecondary)
            GlowProgress(1f - remaining / (minutes * 60_000f).coerceAtLeast(1f))
            TextButton(onClick = onStop) { Text("Stop session", color = c.error) }
        }
    }
}
