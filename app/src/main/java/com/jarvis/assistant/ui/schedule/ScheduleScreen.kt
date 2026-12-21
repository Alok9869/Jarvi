package com.jarvis.assistant.ui.schedule

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.data.db.SubtaskCount
import com.jarvis.assistant.data.db.TaskEntity
import com.jarvis.assistant.data.repo.NoteRepository
import com.jarvis.assistant.data.repo.Recurrence
import com.jarvis.assistant.ui.components.ChipTabs
import com.jarvis.assistant.ui.components.ConfirmDialog
import com.jarvis.assistant.ui.components.EmptyHint
import com.jarvis.assistant.ui.components.Panel
import com.jarvis.assistant.ui.components.ScreenTitle
import com.jarvis.assistant.ui.dashboard.TaskRow
import com.jarvis.assistant.ui.theme.LocalJarvisColors
import com.jarvis.assistant.util.Fmt
import com.jarvis.assistant.util.toEpochMillis
import com.jarvis.assistant.util.toLocalDateTime
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun ScheduleScreen(vm: ScheduleViewModel) {
    val c = LocalJarvisColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mode by vm.mode.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val all by vm.all.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val tags by vm.tags.collectAsStateWithLifecycle()
    val tag by vm.tag.collectAsStateWithLifecycle()
    val date by vm.date.collectAsStateWithLifecycle()
    val counts by vm.subtaskCounts.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<TaskEntity?>(null) }
    var deleting by remember { mutableStateOf<TaskEntity?>(null) }
    var menu by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri ->
        if (uri != null) scope.launch {
            val ics = vm.exportIcs()
            val ok = runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(ics.toByteArray()) } }.isSuccess
            Toast.makeText(context, if (ok) "Calendar exported" else "Export failed", Toast.LENGTH_SHORT).show()
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()?.let(vm::importIcs)
    }
    LaunchedEffect(message) { message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); vm.message.value = null } }

    val onToggle: (TaskEntity) -> Unit = { vm.toggle(it) }
    val newAt: (LocalDate?) -> TaskEntity = { d -> TaskEntity(title = "", dueAt = d?.atTime(9, 0)?.toEpochMillis()) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenTitle("Schedule", "Calendar & tasks") {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More", tint = c.textSecondary) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("Export calendar (.ics)") }, onClick = { menu = false; exportLauncher.launch("jarvis-calendar-${LocalDate.now()}.ics") })
                        DropdownMenuItem(text = { Text("Import calendar (.ics)") }, onClick = { menu = false; importLauncher.launch(arrayOf("text/calendar", "text/*", "application/octet-stream")) })
                    }
                }
            }
            ChipTabs(ScheduleMode.entries.map { it.label }, mode.ordinal, { vm.mode.value = ScheduleMode.entries[it] })
            when (mode) {
                ScheduleMode.LIST -> {
                    Spacer(Modifier.height(6.dp))
                    ChipTabs(ScheduleFilter.entries.map { it.label }, filter.ordinal, { vm.filter.value = ScheduleFilter.entries[it] })
                    if (tags.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        ChipTabs(listOf("All tags") + tags.map { "#$it" }, tag?.let { tags.indexOf(it) + 1 } ?: 0, { i -> vm.tag.value = if (i == 0) null else tags[i - 1] })
                    }
                    TaskList(items, counts, Modifier.weight(1f), onOpen = { editing = it }, onToggle = onToggle, onDelete = { deleting = it }, empty = "Nothing here. Tap + or say “Create a task to…”.")
                }
                ScheduleMode.DAY -> {
                    DateHeader(date.format(Fmt.dayLong), onPrev = { vm.date.value = date.minusDays(1) }, onNext = { vm.date.value = date.plusDays(1) }, onToday = { vm.date.value = LocalDate.now() })
                    val day = vm.byDate(all.filter { !it.completed }, date, date.plusDays(1))[date].orEmpty()
                    TaskList(day, counts, Modifier.weight(1f), onOpen = { editing = it }, onToggle = onToggle, onDelete = { deleting = it }, empty = "Nothing on this day.")
                }
                ScheduleMode.WEEK -> {
                    val monday = date.minusDays((date.dayOfWeek.value - 1).toLong())
                    DateHeader("${monday.format(Fmt.dayShort)} – ${monday.plusDays(6).format(Fmt.dayShort)}", onPrev = { vm.date.value = date.minusWeeks(1) }, onNext = { vm.date.value = date.plusWeeks(1) }, onToday = { vm.date.value = LocalDate.now() })
                    val byDay = vm.byDate(all.filter { !it.completed }, monday, monday.plusDays(7))
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items((0..6).map { monday.plusDays(it.toLong()) }) { d ->
                            Panel(title = d.format(Fmt.dayShort) + if (d == LocalDate.now()) " · today" else "", onClick = { vm.date.value = d; vm.mode.value = ScheduleMode.DAY }) {
                                val list = byDay[d].orEmpty()
                                if (list.isEmpty()) Text("—", color = c.textSecondary)
                                list.forEach { t -> Text(timeOf(t) + t.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1) }
                            }
                        }
                    }
                }
                ScheduleMode.MONTH -> {
                    val ym = YearMonth.from(date)
                    DateHeader(ym.format(Fmt.month), onPrev = { vm.date.value = date.minusMonths(1) }, onNext = { vm.date.value = date.plusMonths(1) }, onToday = { vm.date.value = LocalDate.now() })
                    val first = ym.atDay(1)
                    val gridStart = first.minusDays((first.dayOfWeek.value - 1).toLong())
                    val byDay = vm.byDate(all.filter { !it.completed }, gridStart, gridStart.plusDays(42))
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                        Row { DayOfWeek.entries.forEach { Text(it.getDisplayName(TextStyle.NARROW, Locale.ENGLISH), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = c.textSecondary) } }
                        for (w in 0 until 6) {
                            Row {
                                for (d in 0 until 7) {
                                    val day = gridStart.plusDays((w * 7 + d).toLong())
                                    val n = byDay[day]?.size ?: 0
                                    val selected = day == date
                                    Column(
                                        Modifier.weight(1f).aspectRatio(0.9f).padding(2.dp).clip(RoundedCornerShape(8.dp))
                                            .background(if (selected) c.primary.copy(alpha = 0.22f) else Color.Transparent)
                                            .border(1.dp, if (day == LocalDate.now()) c.secondary else Color.Transparent, RoundedCornerShape(8.dp))
                                            .clickable { vm.date.value = day },
                                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                                    ) {
                                        Text(day.dayOfMonth.toString(), color = if (day.month == ym.month) c.textPrimary else c.textSecondary.copy(alpha = 0.5f), style = MaterialTheme.typography.bodyMedium)
                                        if (n > 0) Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            repeat(minOf(n, 3)) { Box(Modifier.size(5.dp).clip(CircleShape).background(c.primary)) }
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(date.format(Fmt.dayLong).uppercase(), style = MaterialTheme.typography.titleSmall, color = c.primary)
                        val list = byDay[date].orEmpty()
                        if (list.isEmpty()) EmptyHint("Nothing on this day.")
                        list.forEach { t -> TaskRow(t, onToggle = { onToggle(t) }, modifier = Modifier.clickable { editing = t }) }
                        Spacer(Modifier.height(96.dp))
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { editing = newAt(if (mode == ScheduleMode.LIST) null else date) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            containerColor = c.primary, contentColor = Color.Black,
        ) { Icon(Icons.Filled.Add, "Add task") }
    }

    editing?.let { t -> TaskEditor(t, vm, onSave = { vm.save(it); editing = null }, onDismiss = { editing = null }) }
    deleting?.let { t -> ConfirmDialog("Delete “${t.title}”?", "Its subtasks are deleted too. This can't be undone.", "Delete", onConfirm = { vm.delete(t) }, onDismiss = { deleting = null }) }
}

private fun timeOf(t: TaskEntity): String =
    t.dueAt?.toLocalDateTime()?.toLocalTime()?.takeIf { it != LocalTime.of(23, 59) }?.format(Fmt.time)?.let { "$it · " } ?: ""

@Composable
private fun DateHeader(title: String, onPrev: () -> Unit, onNext: () -> Unit, onToday: () -> Unit) {
    val c = LocalJarvisColors.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrev) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous", tint = c.textSecondary) }
        Text(title, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = onNext) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next", tint = c.textSecondary) }
        TextButton(onClick = onToday) { Text("Today") }
    }
}

@Composable
private fun TaskList(
    items: List<TaskEntity>,
    counts: Map<Long, SubtaskCount>,
    modifier: Modifier,
    onOpen: (TaskEntity) -> Unit,
    onToggle: (TaskEntity) -> Unit,
    onDelete: (TaskEntity) -> Unit,
    empty: String,
) {
    val c = LocalJarvisColors.current
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (items.isEmpty()) item { EmptyHint(empty) }
        items(items, key = { it.id }) { t ->
            Panel(onClick = { onOpen(t) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TaskRow(t, onToggle = { onToggle(t) }, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onDelete(t) }) { Icon(Icons.Filled.Delete, "Delete", tint = c.textSecondary) }
                }
                val meta = listOfNotNull(
                    counts[t.id]?.let { "${it.done}/${it.total} subtasks" },
                    t.recurrence.takeIf { it != "NONE" }?.let { "repeats ${it.lowercase()}" },
                    t.tags.takeIf { it.isNotBlank() }?.split(',')?.joinToString(" ") { "#$it" },
                ).joinToString(" · ")
                if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall, color = c.secondary, modifier = Modifier.padding(start = 48.dp))
            }
        }
    }
}

@Composable
fun TaskEditor(initial: TaskEntity, vm: ScheduleViewModel, onSave: (TaskEntity) -> Unit, onDismiss: () -> Unit) {
    val c = LocalJarvisColors.current
    val context = LocalContext.current
    var title by remember { mutableStateOf(initial.title) }
    var notes by remember { mutableStateOf(initial.notes) }
    var tags by remember { mutableStateOf(initial.tags.replace(",", ", ")) }
    var isReminder by remember { mutableStateOf(initial.isReminder) }
    var priority by remember { mutableStateOf(initial.priority) }
    var recurrence by remember { mutableStateOf(Recurrence.entries.firstOrNull { it.name == initial.recurrence } ?: Recurrence.NONE) }
    var notify by remember { mutableStateOf(initial.notify) }
    val initialDue = initial.dueAt?.toLocalDateTime()
    var date by remember { mutableStateOf(initialDue?.toLocalDate()) }
    var time by remember { mutableStateOf(initialDue?.toLocalTime()?.takeIf { it != LocalTime.of(23, 59) || initial.isReminder }) }
    var recurrenceMenu by remember { mutableStateOf(false) }
    var newSub by remember { mutableStateOf("") }
    val subtasks by remember(initial.id) { vm.subtasks(initial.id) }.collectAsStateWithLifecycle(emptyList())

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
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                OutlinedTextField(tags, { tags = it }, label = { Text("Tags (comma separated, e.g. study, work)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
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
                    listOf(0 to "Low", 1 to "Normal", 2 to "High").forEach { (v, l) -> FilterChip(selected = priority == v, onClick = { priority = v }, label = { Text(l) }) }
                }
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
                if (recurrence != Recurrence.NONE && date == null) Text("Repeating items need a date.", color = c.warning, style = MaterialTheme.typography.bodySmall)

                if (initial.id != 0L && initial.parentId == null) {
                    Spacer(Modifier.height(8.dp))
                    Text("Subtasks", style = MaterialTheme.typography.labelLarge, color = c.textSecondary)
                    subtasks.forEach { s ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(s.completed, { vm.toggle(s) })
                            Text(s.title, Modifier.weight(1f), color = if (s.completed) c.textSecondary else c.textPrimary)
                            IconButton(onClick = { vm.delete(s) }) { Icon(Icons.Filled.Delete, "Delete subtask", tint = c.textSecondary) }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(newSub, { newSub = it }, Modifier.weight(1f), label = { Text("Add subtask") }, singleLine = true)
                        IconButton(enabled = newSub.isNotBlank(), onClick = { vm.addSubtask(initial, newSub.trim()); newSub = "" }) { Icon(Icons.Filled.Add, "Add subtask") }
                    }
                } else if (initial.id == 0L) {
                    Text("Save first to add subtasks.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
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
                            tags = NoteRepository.normalizeTags(tags),
                        ),
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

