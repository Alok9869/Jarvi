package com.jarvis.assistant.ui.adventure

import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.data.db.ChecklistItemEntity
import com.jarvis.assistant.data.db.TripEntity
import com.jarvis.assistant.data.db.TripJournalEntity
import com.jarvis.assistant.data.db.VehicleLogEntity
import com.jarvis.assistant.engine.Money
import com.jarvis.assistant.ui.components.ChipTabs
import com.jarvis.assistant.ui.components.ConfirmDialog
import com.jarvis.assistant.ui.components.EmptyHint
import com.jarvis.assistant.ui.components.GlowProgress
import com.jarvis.assistant.ui.components.Panel
import com.jarvis.assistant.ui.components.ScreenTitle
import com.jarvis.assistant.ui.components.StatLine
import com.jarvis.assistant.ui.developer.ListWithFab
import com.jarvis.assistant.ui.theme.LocalJarvisColors
import com.jarvis.assistant.util.Fmt
import com.jarvis.assistant.util.toEpochMillis
import com.jarvis.assistant.util.toLocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime

@Composable
fun AdventureScreen(vm: AdventureViewModel, onOpenTrip: (Long) -> Unit, onBack: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Adventure", "Travel & motorcycle") { TextButton(onClick = onBack) { Text("Back") } }
        ChipTabs(listOf("Trips", "Motorcycle"), tab, { tab = it })
        Spacer(Modifier.height(8.dp))
        if (tab == 0) TripsTab(vm, onOpenTrip) else MotorcycleTab(vm)
    }
}

@Composable
private fun TripsTab(vm: AdventureViewModel, onOpenTrip: (Long) -> Unit) {
    val c = LocalJarvisColors.current
    val trips by vm.trips.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<TripEntity?>(null) }
    ListWithFab(onAdd = { editing = TripEntity(name = "") }, fabLabel = "Plan a trip") {
        if (trips.isEmpty()) item { EmptyHint("No trips yet. Tap + to plan one; a riding checklist is added automatically.", Modifier.padding(horizontal = 16.dp)) }
        items(trips, key = { it.id }) { t ->
            Panel(Modifier.padding(horizontal = 16.dp), onClick = { onOpenTrip(t.id) }) {
                Text(t.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(t.destination.ifBlank { null }, dateRange(t)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                )
                if (t.budget > 0) Text("Budget ${Money.format(t.budget)}", style = MaterialTheme.typography.bodySmall, color = c.secondary)
            }
        }
    }
    editing?.let { t -> TripEditor(t, onSave = { nt -> scope.launch { val id = vm.saveTrip(nt); editing = null; if (t.id == 0L) onOpenTrip(id) } }, onDismiss = { editing = null }) }
}

private fun dateRange(t: TripEntity): String? {
    val s = t.startDate?.toLocalDateTime()?.toLocalDate() ?: return null
    val e = t.endDate?.toLocalDateTime()?.toLocalDate()
    return if (e == null || e == s) s.format(Fmt.dayShort) else "${s.format(Fmt.dayShort)} – ${e.format(Fmt.dayShort)}"
}

@Composable
private fun TripEditor(initial: TripEntity, onSave: (TripEntity) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial.name) }
    var dest by remember { mutableStateOf(initial.destination) }
    var budget by remember { mutableStateOf(if (initial.budget > 0) initial.budget.toLong().toString() else "") }
    var notes by remember { mutableStateOf(initial.notes) }
    var start by remember { mutableStateOf(initial.startDate?.toLocalDateTime()?.toLocalDate()) }
    var end by remember { mutableStateOf(initial.endDate?.toLocalDateTime()?.toLocalDate()) }
    fun pick(d: LocalDate?, set: (LocalDate) -> Unit) {
        val x = d ?: LocalDate.now()
        DatePickerDialog(context, { _, y, m, day -> set(LocalDate.of(y, m + 1, day)) }, x.year, x.monthValue - 1, x.dayOfMonth).show()
    }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = LocalJarvisColors.current.panel,
        title = { Text(if (initial.id == 0L) "Plan a trip" else "Edit trip") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Trip name") }, singleLine = true)
                OutlinedTextField(dest, { dest = it }, label = { Text("Destination / route") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pick(start) { start = it; if (end == null || end!!.isBefore(it)) end = it } }) { Text(start?.format(Fmt.dayShort) ?: "Start") }
                    OutlinedButton(onClick = { pick(end ?: start) { end = it } }) { Text(end?.format(Fmt.dayShort) ?: "End") }
                }
                OutlinedTextField(budget, { budget = it.filter(Char::isDigit) }, label = { Text("Budget (₹)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, minLines = 2)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onSave(initial.copy(name = name.trim(), destination = dest.trim(), budget = budget.toDoubleOrNull() ?: 0.0, notes = notes.trim(),
                    startDate = start?.atStartOfDay()?.toEpochMillis(), endDate = end?.atStartOfDay()?.toEpochMillis()))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ------------------------------------------------------------------ Trip detail

@Composable
fun TripDetailScreen(vm: AdventureViewModel, tripId: Long, onBack: () -> Unit) {
    val c = LocalJarvisColors.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(tripId) { vm.tripId.value = tripId }
    val trip by vm.trip.collectAsStateWithLifecycle()
    val checklist by vm.checklist.collectAsStateWithLifecycle()
    val journal by vm.journal.collectAsStateWithLifecycle()
    val expenses by vm.tripExpenses.collectAsStateWithLifecycle()
    var newItem by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var addingExpense by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf<TripJournalEntity?>(null) }
    val t = trip ?: return

    ListWithFab(onAdd = { writing = TripJournalEntity(tripId = t.id, at = System.currentTimeMillis(), text = "") }, fabLabel = "Add journal entry") {
        item {
            ScreenTitle("Trip", t.name) {
                TextButton(onClick = { editing = true }) { Text("Edit") }
                TextButton(onClick = onBack) { Text("Back") }
            }
            Text(listOfNotNull(t.destination.ifBlank { null }, dateRange(t)).joinToString(" · "), color = c.textSecondary, modifier = Modifier.padding(horizontal = 16.dp))
            if (t.notes.isNotBlank()) Text(t.notes, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        item {
            val spent = expenses.sumOf { it.amount }
            Panel(Modifier.padding(horizontal = 16.dp), title = "Budget", trailing = { TextButton(onClick = { addingExpense = true }) { Text("Add expense") } }) {
                StatLine("Spent", Money.format(spent), valueColor = if (t.budget > 0 && spent > t.budget) c.error else c.textPrimary)
                if (t.budget > 0) {
                    StatLine("Budget", Money.format(t.budget))
                    GlowProgress((spent / t.budget).toFloat(), over = spent > t.budget)
                    StatLine(if (spent <= t.budget) "Remaining" else "Over by", Money.format(kotlin.math.abs(t.budget - spent)))
                }
                expenses.take(8).forEach { e -> StatLine(e.note.ifBlank { e.category }, Money.format(e.amount)) }
            }
        }
        item {
            Panel(Modifier.padding(horizontal = 16.dp), title = "Checklist · ${checklist.count { it.packed }}/${checklist.size} packed") {
                checklist.forEach { i ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(i.packed, { vm.saveChecklist(i.copy(packed = it)) })
                        Text(i.text, Modifier.weight(1f), color = if (i.packed) c.textSecondary else c.textPrimary)
                        IconButton(onClick = { vm.deleteChecklist(i.id) }) { Icon(Icons.Filled.Delete, "Remove ${i.text}", tint = c.textSecondary) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(newItem, { newItem = it }, Modifier.weight(1f), label = { Text("Add item") }, singleLine = true)
                    IconButton(enabled = newItem.isNotBlank(), onClick = { vm.saveChecklist(ChecklistItemEntity(tripId = t.id, text = newItem.trim())); newItem = "" }) { Icon(Icons.Filled.Add, "Add item") }
                }
            }
        }
        item { Text("JOURNAL", style = MaterialTheme.typography.titleSmall, color = c.primary, modifier = Modifier.padding(horizontal = 16.dp)) }
        if (journal.isEmpty()) item { EmptyHint("No journal entries yet. Tap + to write one and attach a photo.", Modifier.padding(horizontal = 16.dp)) }
        items(journal, key = { it.id }) { j ->
            Panel(Modifier.padding(horizontal = 16.dp), onClick = { writing = j }) {
                Text(j.at.toLocalDateTime().format(Fmt.dateTime), style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                if (j.photoUri.isNotBlank()) UriImage(j.photoUri)
                if (j.text.isNotBlank()) Text(j.text, style = MaterialTheme.typography.bodyLarge)
            }
        }
        item { TextButton(onClick = { deleting = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Delete trip", color = c.error) } }
    }

    if (editing) TripEditor(t, onSave = { nt -> scope.launch { vm.saveTrip(nt) }; editing = false }, onDismiss = { editing = false })
    if (deleting) ConfirmDialog("Delete “${t.name}”?", "The checklist and journal are deleted. Expenses stay in Finance.", "Delete", onConfirm = { vm.deleteTrip(t.id); onBack() }, onDismiss = { deleting = false })
    if (addingExpense) {
        var amount by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addingExpense = false }, containerColor = c.panel,
            title = { Text("Trip expense") },
            text = {
                Column {
                    OutlinedTextField(amount, { amount = it }, label = { Text("Amount (₹)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(note, { note = it }, label = { Text("What for") }, singleLine = true)
                    Text("Recorded in Finance under Travel.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            },
            confirmButton = {
                val a = amount.toDoubleOrNull()
                TextButton(enabled = a != null && a > 0, onClick = { vm.addTripExpense(a!!, note.trim().ifBlank { t.name }); addingExpense = false }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { addingExpense = false }) { Text("Cancel") } },
        )
    }
    writing?.let { j -> JournalEditor(j, onSave = { vm.saveJournal(it); writing = null }, onDelete = { vm.deleteJournal(j.id); writing = null }, onDismiss = { writing = null }) }
}

@Composable
private fun JournalEditor(initial: TripJournalEntity, onSave: (TripJournalEntity) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf(initial.text) }
    var photo by remember { mutableStateOf(initial.photoUri) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            photo = uri.toString()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = LocalJarvisColors.current.panel,
        title = { Text(if (initial.id == 0L) "Journal entry" else "Edit entry") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("What happened?") }, minLines = 4)
                if (photo.isNotBlank()) UriImage(photo)
                Row {
                    OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (photo.isBlank()) "Attach photo" else "Change photo") }
                    if (photo.isNotBlank()) TextButton(onClick = { photo = "" }) { Text("Remove") }
                }
                Text("Photos stay in your gallery; JARVIS keeps a reference only.", style = MaterialTheme.typography.bodySmall, color = LocalJarvisColors.current.textSecondary)
                if (initial.id != 0L) TextButton(onClick = onDelete) { Text("Delete entry", color = LocalJarvisColors.current.error) }
            }
        },
        confirmButton = { TextButton(enabled = text.isNotBlank() || photo.isNotBlank(), onClick = { onSave(initial.copy(text = text.trim(), photoUri = photo)) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Loads a downscaled bitmap from a content URI off the main thread. */
@Composable
private fun UriImage(uri: String) {
    val context = LocalContext.current
    val bmp by produceState<ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val u = Uri.parse(uri)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (bounds.outWidth / sample > 1200 || bounds.outHeight / sample > 1200) sample *= 2
                context.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }?.asImageBitmap()
            }.getOrNull()
        }
    }
    bmp?.let { Image(it, contentDescription = "Trip photo", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp).padding(vertical = 6.dp).clip(RoundedCornerShape(12.dp))) }
        ?: Text("Photo unavailable", style = MaterialTheme.typography.bodySmall, color = LocalJarvisColors.current.textSecondary)
}

// ------------------------------------------------------------------ Motorcycle

@Composable
private fun MotorcycleTab(vm: AdventureViewModel) {
    val c = LocalJarvisColors.current
    val logs by vm.logs.collectAsStateWithLifecycle()
    val s by vm.stats.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<VehicleLogEntity?>(null) }
    ListWithFab(onAdd = { adding = true }, fabLabel = "Add log entry") {
        item {
            Panel(Modifier.padding(horizontal = 16.dp), title = "Motorcycle") {
                StatLine("Odometer", s.odometer?.let { "${it.toLong()} km" } ?: "—")
                StatLine("Average mileage", s.kmPerLitre?.let { "%.1f km/L".format(it) } ?: "Needs two fuel fills with odometer")
                StatLine("Fuel this month", Money.format(s.fuelSpendThisMonth))
                val due = s.nextServiceKm
                val odo = s.odometer
                StatLine(
                    "Next service",
                    listOfNotNull(due?.let { "${it.toLong()} km" }, s.nextServiceAt?.let { it.toLocalDateTime().toLocalDate().format(Fmt.dayShort) }).joinToString(" or ").ifBlank { "Not set" },
                    valueColor = if (due != null && odo != null && odo >= due - 300) c.warning else c.textPrimary,
                )
                if (due != null && odo != null && odo >= due) Text("Service is overdue by ${(odo - due).toLong()} km.", color = c.error)
            }
        }
        if (logs.isEmpty()) item { EmptyHint("No entries yet. Tap + or say “Log fuel 500 rupees 4 litres at 12400 km”.", Modifier.padding(horizontal = 16.dp)) }
        items(logs, key = { it.id }) { l ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        listOfNotNull(
                            l.kind.lowercase().replaceFirstChar { it.uppercase() },
                            l.cost?.let { Money.format(it) }, l.liters?.let { "$it L" }, l.odometerKm?.let { "${it.toLong()} km" },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(l.at.toLocalDateTime().format(Fmt.dateTime) + if (l.notes.isNotBlank()) " · ${l.notes}" else "", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
                IconButton(onClick = { deleting = l }) { Icon(Icons.Filled.Delete, "Delete entry", tint = c.textSecondary) }
            }
        }
    }
    if (adding) VehicleLogDialog(s.odometer, onSave = { v, exp -> vm.addLog(v, exp); adding = false }, onDismiss = { adding = false })
    deleting?.let { l -> ConfirmDialog("Delete this entry?", "Any expense it created stays in Finance.", "Delete", onConfirm = { vm.deleteLog(l.id) }, onDismiss = { deleting = null }) }
}

@Composable
private fun VehicleLogDialog(lastOdo: Double?, onSave: (VehicleLogEntity, Boolean) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var kind by remember { mutableStateOf("FUEL") }
    var odo by remember { mutableStateOf("") }
    var liters by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var nextKm by remember { mutableStateOf("") }
    var nextDate by remember { mutableStateOf<LocalDate?>(null) }
    var recordExpense by remember { mutableStateOf(true) }
    fun d(s: String) = s.replace(',', '.').toDoubleOrNull()
    val odoVal = d(odo)
    val odoWarning = odoVal != null && lastOdo != null && odoVal < lastOdo
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = LocalJarvisColors.current.panel,
        title = { Text("Motorcycle log") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("FUEL", "SERVICE", "REPAIR", "ODOMETER").forEach { k -> FilterChip(kind == k, { kind = k }, label = { Text(k.lowercase()) }) }
                }
                OutlinedTextField(odo, { odo = it }, label = { Text("Odometer (km)" + (lastOdo?.let { " · last ${it.toLong()}" } ?: "")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                if (odoWarning) Text("That's lower than the last reading.", style = MaterialTheme.typography.bodySmall, color = LocalJarvisColors.current.warning)
                if (kind == "FUEL") OutlinedTextField(liters, { liters = it }, label = { Text("Litres") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                if (kind != "ODOMETER") {
                    OutlinedTextField(cost, { cost = it }, label = { Text("Cost (₹)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Also record in Finance", Modifier.weight(1f))
                        Switch(recordExpense, { recordExpense = it })
                    }
                }
                if (kind == "SERVICE") {
                    OutlinedTextField(nextKm, { nextKm = it }, label = { Text("Next service at (km)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedButton(onClick = {
                        val x = nextDate ?: LocalDate.now().plusMonths(3)
                        DatePickerDialog(context, { _, y, m, day -> nextDate = LocalDate.of(y, m + 1, day) }, x.year, x.monthValue - 1, x.dayOfMonth).show()
                    }) { Text(nextDate?.let { "Next service " + it.format(Fmt.dayShort) } ?: "Next service date (adds a reminder)") }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, singleLine = true)
            }
        },
        confirmButton = {
            val valid = when (kind) { "ODOMETER" -> odoVal != null; else -> odoVal != null || d(cost) != null || notes.isNotBlank() }
            TextButton(enabled = valid, onClick = {
                onSave(
                    VehicleLogEntity(
                        kind = kind, at = LocalDateTime.now().toEpochMillis(), odometerKm = odoVal, liters = if (kind == "FUEL") d(liters) else null,
                        cost = if (kind == "ODOMETER") null else d(cost), notes = notes.trim(),
                        nextServiceKm = if (kind == "SERVICE") d(nextKm) else null, nextServiceAt = if (kind == "SERVICE") nextDate?.atTime(9, 0)?.toEpochMillis() else null,
                    ),
                    recordExpense,
                )
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
