package com.jarvis.assistant.ui.lifestyle

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.data.db.HabitEntity
import com.jarvis.assistant.data.db.HealthLogEntity
import com.jarvis.assistant.engine.HealthType
import com.jarvis.assistant.ui.components.BarChart
import com.jarvis.assistant.ui.components.ChipTabs
import com.jarvis.assistant.ui.components.ConfirmDialog
import com.jarvis.assistant.ui.components.EmptyHint
import com.jarvis.assistant.ui.components.LineChart
import com.jarvis.assistant.ui.components.Panel
import com.jarvis.assistant.ui.components.ScreenTitle
import com.jarvis.assistant.ui.components.StatLine
import com.jarvis.assistant.ui.developer.ListWithFab
import com.jarvis.assistant.ui.theme.LocalJarvisColors
import com.jarvis.assistant.util.Fmt
import com.jarvis.assistant.util.toEpochMillis
import com.jarvis.assistant.util.toLocalDateTime
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

@Composable
fun LifestyleScreen(vm: LifestyleViewModel, onBack: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Lifestyle", "Habits & health") { TextButton(onClick = onBack) { Text("Back") } }
        ChipTabs(listOf("Habits", "Health journal"), tab, { tab = it })
        Spacer(Modifier.height(8.dp))
        if (tab == 0) HabitsTab(vm) else HealthTab(vm)
    }
}

@Composable
private fun HabitsTab(vm: LifestyleViewModel) {
    val c = LocalJarvisColors.current
    val rows by vm.habits.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<HabitEntity?>(null) }
    var deleting by remember { mutableStateOf<HabitEntity?>(null) }
    ListWithFab(onAdd = { editing = HabitEntity(name = "") }, fabLabel = "Add habit") {
        if (rows.isEmpty()) item { EmptyHint("No habits yet. Tap + to add one, then tick it off each day or say “Mark habit meditation done”.", Modifier.padding(horizontal = 16.dp)) }
        items(rows, key = { it.habit.id }) { r ->
            Panel(Modifier.padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable { editing = r.habit }) {
                        Text(r.habit.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${r.doneThisWeek}/${r.habit.targetPerWeek} this week · streak ${r.streak} day${if (r.streak == 1) "" else "s"}",
                            style = MaterialTheme.typography.bodySmall, color = if (r.doneThisWeek >= r.habit.targetPerWeek) c.success else c.textSecondary,
                        )
                    }
                    IconButton(onClick = { deleting = r.habit }) { Icon(Icons.Filled.Delete, "Delete habit", tint = c.textSecondary) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    r.week.forEach { (day, done) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(day.dayOfWeek.name.take(1), style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                            Box(
                                Modifier.size(32.dp).clip(CircleShape)
                                    .background(if (done) c.primary else Color.Transparent)
                                    .border(1.5.dp, if (day == vm.today) c.secondary else c.panelBorder, CircleShape)
                                    .clickable { vm.toggle(r.habit.id, day, !done) },
                                contentAlignment = Alignment.Center,
                            ) { Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.labelSmall, color = if (done) Color.Black else c.textPrimary) }
                        }
                    }
                }
            }
        }
    }
    editing?.let { h ->
        var name by remember(h) { mutableStateOf(h.name) }
        var target by remember(h) { mutableStateOf(h.targetPerWeek.toString()) }
        AlertDialog(
            onDismissRequest = { editing = null }, containerColor = c.panel,
            title = { Text(if (h.id == 0L) "New habit" else "Edit habit") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, label = { Text("Habit") }, singleLine = true)
                    OutlinedTextField(target, { target = it.filter(Char::isDigit).take(1) }, label = { Text("Target days per week (1–7)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    vm.saveHabit(h.copy(name = name.trim(), targetPerWeek = (target.toIntOrNull() ?: 7).coerceIn(1, 7))); editing = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
    deleting?.let { h -> ConfirmDialog("Delete “${h.name}”?", "Its history is deleted too.", "Delete", onConfirm = { vm.deleteHabit(h.id) }, onDismiss = { deleting = null }) }
}

@Composable
private fun HealthTab(vm: LifestyleViewModel) {
    val c = LocalJarvisColors.current
    val type by vm.type.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<HealthLogEntity?>(null) }
    Column {
        ChipTabs(HealthType.entries.map { it.label }, HealthType.entries.indexOf(type), { vm.type.value = HealthType.entries[it] })
        ListWithFab(onAdd = { adding = true }, fabLabel = "Add ${type.label.lowercase()} entry") {
            if (type == HealthType.GLUCOSE || type == HealthType.INSULIN) item {
                Text(
                    "Records only. JARVIS doesn't interpret readings or suggest insulin doses; follow your doctor's plan.",
                    style = MaterialTheme.typography.bodySmall, color = c.warning, modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            item { Summary(type, entries) }
            if (entries.isEmpty()) item { EmptyHint("No entries in the last six months.", Modifier.padding(horizontal = 16.dp)) }
            items(entries, key = { it.id }) { e ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            listOfNotNull(e.value?.let { fmt(it) + if (type.unit.isNotBlank()) " ${type.unit}" else "" }, e.text.ifBlank { null }).joinToString(" · ").ifBlank { "—" },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(e.at.toLocalDateTime().format(Fmt.dateTime), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    IconButton(onClick = { deleting = e }) { Icon(Icons.Filled.Delete, "Delete entry", tint = c.textSecondary) }
                }
            }
        }
    }
    if (adding) HealthEntryDialog(type, onSave = { vm.addEntry(it); adding = false }, onDismiss = { adding = false })
    deleting?.let { e -> ConfirmDialog("Delete this entry?", "This can't be undone.", "Delete", onConfirm = { vm.deleteEntry(e.id) }, onDismiss = { deleting = null }) }
}

@Composable
private fun Summary(type: HealthType, entries: List<HealthLogEntity>) {
    val c = LocalJarvisColors.current
    if (entries.isEmpty() || type == HealthType.NOTE) return
    Panel(Modifier.padding(horizontal = 16.dp), title = "Trend") {
        val chrono = entries.sortedBy { it.at }
        when (type) {
            HealthType.SMOKING -> {
                val today = LocalDate.now()
                val byDay = chrono.groupBy { it.at.toLocalDateTime().toLocalDate() }.mapValues { d -> d.value.sumOf { it.value ?: 0.0 } }
                val days = (13 downTo 0).map { today.minusDays(it.toLong()) }
                BarChart(days.map { byDay[it] ?: 0.0 }, days.map { it.dayOfMonth.toString() })
                val lastSmoke = byDay.filter { it.value > 0 }.keys.maxOrNull()
                val free = lastSmoke?.let { ChronoUnit.DAYS.between(it, today) }
                StatLine("Smoke-free days", free?.toString() ?: "No cigarettes logged", valueColor = c.success)
                StatLine("Last 7 days", fmt(days.takeLast(7).sumOf { byDay[it] ?: 0.0 }) + " cigarettes")
                StatLine("Previous 7 days", fmt(days.take(7).sumOf { byDay[it] ?: 0.0 }) + " cigarettes")
            }
            HealthType.WORKOUT -> {
                val today = LocalDate.now()
                val weeks = (7 downTo 0).map { today.minusWeeks(it.toLong()).let { d -> d.minusDays((d.dayOfWeek.value - 1).toLong()) } }
                val totals = weeks.map { w -> chrono.filter { val d = it.at.toLocalDateTime().toLocalDate(); !d.isBefore(w) && d.isBefore(w.plusWeeks(1)) }.sumOf { it.value ?: 0.0 } }
                BarChart(totals, weeks.map { "${it.dayOfMonth}/${it.monthValue}" })
                StatLine("This week", fmt(totals.last()) + " min")
                StatLine("Weekly average (8 weeks)", fmt(totals.average()) + " min")
            }
            else -> {
                val vals = chrono.takeLast(30).mapNotNull { it.value }
                LineChart(vals)
                if (vals.isNotEmpty()) {
                    StatLine("Latest", fmt(vals.last()) + " ${type.unit}")
                    StatLine("Average (last ${vals.size})", fmt(vals.average()) + " ${type.unit}")
                    StatLine("Range", "${fmt(vals.min())} – ${fmt(vals.max())} ${type.unit}")
                }
            }
        }
    }
}

private fun fmt(d: Double) = if (d % 1.0 == 0.0) d.toLong().toString() else "%.1f".format(d)

@Composable
private fun HealthEntryDialog(type: HealthType, onSave: (HealthLogEntity) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var value by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var at by remember { mutableStateOf(LocalDateTime.now().withSecond(0).withNano(0)) }
    val valueLabel = when (type) {
        HealthType.WORKOUT -> "Minutes"
        HealthType.SLEEP -> "Hours slept"
        HealthType.GLUCOSE -> "Reading (mg/dL)"
        HealthType.INSULIN -> "Units"
        HealthType.SMOKING -> "Cigarettes (0 for a smoke-free day)"
        HealthType.NOTE -> ""
    }
    val textLabel = when (type) {
        HealthType.WORKOUT -> "Activity"
        HealthType.GLUCOSE -> "Context (fasting, after lunch…)"
        HealthType.INSULIN -> "Insulin name"
        HealthType.NOTE -> "Note"
        else -> "Note (optional)"
    }
    val parsed = value.replace(',', '.').toDoubleOrNull()
    val valid = if (type == HealthType.NOTE) text.isNotBlank() else parsed != null && parsed >= 0
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = LocalJarvisColors.current.panel,
        title = { Text("Add ${type.label.lowercase()}") },
        text = {
            Column {
                if (type != HealthType.NOTE) OutlinedTextField(value, { value = it }, label = { Text(valueLabel) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(text, { text = it }, label = { Text(textLabel) }, minLines = if (type == HealthType.NOTE) 3 else 1)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        DatePickerDialog(context, { _, y, m, d -> at = at.withYear(y).withMonth(m + 1).withDayOfMonth(d) }, at.year, at.monthValue - 1, at.dayOfMonth).show()
                    }) { Text(at.toLocalDate().format(Fmt.dayShort)) }
                    OutlinedButton(onClick = {
                        TimePickerDialog(context, { _, h, min -> at = at.withHour(h).withMinute(min) }, at.hour, at.minute, false).show()
                    }) { Text(at.format(Fmt.time)) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                onSave(HealthLogEntity(type = type.name, at = at.toEpochMillis(), value = if (type == HealthType.NOTE) null else parsed, text = text.trim()))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

