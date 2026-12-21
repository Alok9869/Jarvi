package com.jarvis.assistant.ui.schedule

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.data.db.TaskEntity
import com.jarvis.assistant.data.repo.Recurrence
import com.jarvis.assistant.ui.components.ConfirmDialog
import com.jarvis.assistant.ui.components.EmptyHint
import com.jarvis.assistant.ui.components.Panel
import com.jarvis.assistant.ui.components.ScreenTitle
import com.jarvis.assistant.ui.dashboard.TaskRow
import com.jarvis.assistant.ui.theme.LocalJarvisColors
import com.jarvis.assistant.util.Fmt
import com.jarvis.assistant.util.toEpochMillis
import com.jarvis.assistant.util.toLocalDateTime
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@Composable
fun ScheduleScreen(vm: ScheduleViewModel) {
    val c = LocalJarvisColors.current
    val items by vm.items.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<TaskEntity?>(null) }
    var deleting by remember { mutableStateOf<TaskEntity?>(null) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenTitle("Schedule", "Tasks & reminders")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ScheduleFilter.entries) { f ->
                    FilterChip(
                        selected = f == filter, onClick = { vm.filter.value = f }, label = { Text(f.label) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = c.primary.copy(alpha = 0.25f), selectedLabelColor = c.textPrimary),
                    )
                }
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (items.isEmpty()) item { EmptyHint("Nothing here. Tap + or say “Create a task to…”.") }
                items(items, key = { it.id }) { t ->
                    Panel(onClick = { editing = t }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TaskRow(t, onToggle = { vm.toggle(t) }, modifier = Modifier.weight(1f))
                            IconButton(onClick = { deleting = t }) { Icon(Icons.Filled.Delete, "Delete", tint = c.textSecondary) }
                        }
                        if (t.recurrence != "NONE") Text("Repeats ${t.recurrence.lowercase()}", style = MaterialTheme.typography.bodySmall, color = c.secondary, modifier = Modifier.padding(start = 48.dp))
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { editing = TaskEntity(title = "") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            containerColor = c.primary, contentColor = androidx.compose.ui.graphics.Color.Black,
        ) { Icon(Icons.Filled.Add, "Add task") }
    }

    editing?.let { t -> TaskEditor(t, onSave = { vm.save(it); editing = null }, onDismiss = { editing = null }) }
    deleting?.let { t ->
        ConfirmDialog("Delete “${t.title}”?", "This can't be undone.", "Delete", onConfirm = { vm.delete(t) }, onDismiss = { deleting = null })
    }
}

@Composable
fun TaskEditor(initial: TaskEntity, onSave: (TaskEntity) -> Unit, onDismiss: () -> Unit) {
    val c = LocalJarvisColors.current
    val context = LocalContext.current
    var title by remember { mutableStateOf(initial.title) }
    var notes by remember { mutableStateOf(initial.notes) }
    var isReminder by remember { mutableStateOf(initial.isReminder) }
    var priority by remember { mutableStateOf(initial.priority) }
    var recurrence by remember { mutableStateOf(Recurrence.entries.firstOrNull { it.name == initial.recurrence } ?: Recurrence.NONE) }
    var notify by remember { mutableStateOf(initial.notify) }
    val initialDue = initial.dueAt?.toLocalDateTime()
    var date by remember { mutableStateOf(initialDue?.toLocalDate()) }
    var time by remember { mutableStateOf(initialDue?.toLocalTime()) }
    var recurrenceMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.panel,
        title = { Text(if (initial.id == 0L) "New item" else "Edit item") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !isReminder, onClick = { isReminder = false }, label = { Text("Task") })
                    FilterChip(selected = isReminder, onClick = { isReminder = true }, label = { Text("Reminder") })
                }
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = {
                        val d = date ?: LocalDate.now()
                        DatePickerDialog(context, { _, y, m, day -> date = LocalDate.of(y, m + 1, day) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
                    }) { Text(date?.format(Fmt.dayShort) ?: "Set date") }
                    OutlinedButton(onClick = {
                        val tm = time ?: LocalTime.of(9, 0)
                        TimePickerDialog(context, { _, h, min -> time = LocalTime.of(h, min); if (date == null) date = LocalDate.now() }, tm.hour, tm.minute, false).show()
                    }) { Text(time?.format(Fmt.time) ?: "Set time") }
                    if (date != null) TextButton(onClick = { date = null; time = null }) { Text("Clear") }
                }
                Spacer(Modifier.height(8.dp))
                Text("Priority", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Low", 1 to "Normal", 2 to "High").forEach { (v, l) ->
                        FilterChip(selected = priority == v, onClick = { priority = v }, label = { Text(l) })
                    }
                }
                Spacer(Modifier.height(4.dp))
                Box {
                    TextButton(onClick = { recurrenceMenu = true }) { Text("Repeat: ${recurrence.label}") }
                    DropdownMenu(recurrenceMenu, onDismissRequest = { recurrenceMenu = false }) {
                        Recurrence.entries.forEach { r -> DropdownMenuItem(text = { Text(r.label) }, onClick = { recurrence = r; recurrenceMenu = false }) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Notify at this time", modifier = Modifier.weight(1f))
                    Switch(checked = notify, onCheckedChange = { notify = it })
                }
                if (recurrence != Recurrence.NONE && date == null) {
                    Text("Repeating items need a date.", color = c.warning, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && (recurrence == Recurrence.NONE || date != null),
                onClick = {
                    val due: LocalDateTime? = date?.let { d -> LocalDateTime.of(d, time ?: if (isReminder) LocalTime.of(9, 0) else LocalTime.of(23, 59)) }
                    onSave(
                        initial.copy(
                            title = title.trim(), notes = notes.trim(), isReminder = isReminder, priority = priority,
                            recurrence = recurrence.name, notify = notify && due != null, dueAt = due?.toEpochMillis(),
                        ),
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
