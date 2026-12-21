package com.jarvis.assistant.ui.automations

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.data.db.AutomationEntity
import com.jarvis.assistant.system.ActionType
import com.jarvis.assistant.system.AutomationEngine
import com.jarvis.assistant.system.AutomationTemplates
import com.jarvis.assistant.system.ConditionType
import com.jarvis.assistant.system.TriggerType
import com.jarvis.assistant.ui.components.ChipTabs
import com.jarvis.assistant.ui.components.ConfirmDialog
import com.jarvis.assistant.ui.components.EmptyHint
import com.jarvis.assistant.ui.components.Panel
import com.jarvis.assistant.ui.components.ScreenTitle
import com.jarvis.assistant.ui.developer.ListWithFab
import com.jarvis.assistant.ui.theme.LocalJarvisColors
import com.jarvis.assistant.util.Fmt
import com.jarvis.assistant.util.toLocalDateTime
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

fun describeAutomation(a: AutomationEntity): String {
    val trigger = when (a.triggerType) {
        "DAILY_AT" -> "Every day at about ${a.triggerParam}"
        "WEEKLY_AT" -> a.triggerParam.split(' ').let { p ->
            val d = p.getOrNull(0)?.toIntOrNull()?.let { DayOfWeek.of(it.coerceIn(1, 7)).getDisplayName(TextStyle.FULL, Locale.ENGLISH) } ?: "?"
            "Every $d at about ${p.getOrNull(1) ?: "?"}"
        }
        "EXPENSE_ADDED" -> "When an expense is recorded"
        "TASK_COMPLETED" -> "When a task is completed"
        "DEADLINE_WITHIN" -> "When a deadline is within ${a.triggerParam.ifBlank { "24" }} hours"
        else -> a.triggerType
    }
    val condition = when (a.conditionType) {
        "OPEN_TASKS_TAGGED" -> ", if “${a.conditionParam.ifBlank { "study" }}” items are open"
        "SPENT_TODAY_OVER" -> ", if today's spending is over ₹${a.conditionParam}"
        "BUDGET_USED_OVER" -> ", if a budget is ${a.conditionParam}% used"
        else -> ""
    }
    val action = (ActionType.entries.firstOrNull { it.name == a.actionType }?.label ?: a.actionType).replaceFirstChar { it.lowercase() }
    return "$trigger$condition → $action"
}

@Composable
fun AutomationsScreen(vm: AutomationsViewModel, onBack: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Automations", "Rules & routines") { TextButton(onClick = onBack) { Text("Back") } }
        ChipTabs(listOf("My automations", "Templates", "History"), tab, { tab = it })
        Spacer(Modifier.height(8.dp))
        when (tab) {
            0 -> MineTab(vm)
            1 -> TemplatesTab(vm) { tab = 0 }
            else -> HistoryTab(vm)
        }
    }
}

@Composable
private fun MineTab(vm: AutomationsViewModel) {
    val c = LocalJarvisColors.current
    val list by vm.automations.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<AutomationEntity?>(null) }
    var deleting by remember { mutableStateOf<AutomationEntity?>(null) }
    ListWithFab(onAdd = { editing = AutomationEntity(name = "", triggerType = "DAILY_AT", triggerParam = "08:00", actionType = "NOTIFY") }, fabLabel = "New automation") {
        item {
            Text(
                "Timed automations are checked about every 15 minutes, so they run within roughly 15 minutes of the set time, never twice in the same period. Event automations run straight away.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        if (list.isEmpty()) item { EmptyHint("No automations yet. Start from a template or tap +.", Modifier.padding(horizontal = 16.dp)) }
        items(list, key = { it.id }) { a ->
            Panel(Modifier.padding(horizontal = 16.dp), onClick = { editing = a }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(a.name, style = MaterialTheme.typography.titleMedium, color = if (a.enabled) c.textPrimary else c.textSecondary)
                        Text(describeAutomation(a), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    Switch(a.enabled, { vm.setEnabled(a, it) })
                }
                Row {
                    TextButton(onClick = { vm.test(a) }) { Text("Run now") }
                    TextButton(onClick = { deleting = a }) { Text("Delete", color = c.error) }
                }
            }
        }
    }
    editing?.let { a -> AutomationBuilder(a, onSave = { vm.save(it); editing = null }, onDismiss = { editing = null }) }
    deleting?.let { a -> ConfirmDialog("Delete “${a.name}”?", "Its history is deleted too.", "Delete", onConfirm = { vm.delete(a.id) }, onDismiss = { deleting = null }) }
}

@Composable
private fun TemplatesTab(vm: AutomationsViewModel, onAdded: () -> Unit) {
    val c = LocalJarvisColors.current
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(AutomationTemplates.all) { t ->
            Panel(Modifier.padding(horizontal = 16.dp)) {
                Text(t.name, style = MaterialTheme.typography.titleMedium)
                Text(describeAutomation(t), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                TextButton(onClick = { vm.save(t); onAdded() }) { Text("Add") }
            }
        }
    }
}

@Composable
private fun HistoryTab(vm: AutomationsViewModel) {
    val c = LocalJarvisColors.current
    val runs by vm.runs.collectAsStateWithLifecycle()
    val names = vm.automations.collectAsStateWithLifecycle().value.associate { it.id to it.name }
    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (runs.isEmpty()) item { EmptyHint("Nothing has run yet.") }
        items(runs, key = { it.id }) { r ->
            Column {
                Row {
                    Text(names[r.automationId] ?: "Automation", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(r.status.lowercase(), color = when (r.status) { "SUCCESS" -> c.success; "ERROR" -> c.error; else -> c.textSecondary })
                }
                Text(r.message, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                Text(r.at.toLocalDateTime().format(Fmt.dateTime), style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
            }
        }
    }
}

@Composable
private fun <T : Enum<T>> EnumPicker(label: String, options: List<T>, selected: String, text: (T) -> String, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = LocalJarvisColors.current.textSecondary)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text(options.firstOrNull { it.name == selected }?.let(text) ?: selected) }
            DropdownMenu(open, { open = false }) { options.forEach { o -> DropdownMenuItem(text = { Text(text(o)) }, onClick = { onPick(o); open = false }) } }
        }
    }
}

@Composable
private fun AutomationBuilder(initial: AutomationEntity, onSave: (AutomationEntity) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var a by remember { mutableStateOf(initial) }
    fun pickTime(current: String, set: (String) -> Unit) {
        val t = AutomationEngine.parseTime(current) ?: LocalTime.of(8, 0)
        TimePickerDialog(context, { _, h, m -> set("%02d:%02d".format(h, m)) }, t.hour, t.minute, false).show()
    }
    val valid = a.name.isNotBlank() && when (a.triggerType) {
        "DAILY_AT" -> AutomationEngine.parseTime(a.triggerParam) != null
        "WEEKLY_AT" -> a.triggerParam.split(' ').let { it.size == 2 && (it[0].toIntOrNull() ?: 0) in 1..7 && AutomationEngine.parseTime(it[1]) != null }
        "DEADLINE_WITHIN" -> (a.triggerParam.toIntOrNull() ?: 0) in 1..720
        else -> true
    } && when (a.conditionType) {
        "SPENT_TODAY_OVER", "BUDGET_USED_OVER" -> a.conditionParam.toDoubleOrNull() != null
        else -> true
    }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = LocalJarvisColors.current.panel,
        title = { Text(if (initial.id == 0L) "New automation" else "Edit automation") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(a.name, { a = a.copy(name = it) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                EnumPicker("When", TriggerType.entries, a.triggerType, { it.label }) { t ->
                    a = a.copy(triggerType = t.name, triggerParam = when (t) { TriggerType.DAILY_AT -> "08:00"; TriggerType.WEEKLY_AT -> "7 20:00"; TriggerType.DEADLINE_WITHIN -> "24"; else -> "" })
                }
                when (a.triggerType) {
                    "DAILY_AT" -> OutlinedButton(onClick = { pickTime(a.triggerParam) { a = a.copy(triggerParam = it) } }) { Text("At ${a.triggerParam}") }
                    "WEEKLY_AT" -> {
                        val parts = a.triggerParam.split(' ')
                        val day = parts.getOrNull(0)?.toIntOrNull() ?: 7
                        val time = parts.getOrNull(1) ?: "20:00"
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                            (1..7).forEach { d -> FilterChip(day == d, { a = a.copy(triggerParam = "$d $time") }, label = { Text(DayOfWeek.of(d).getDisplayName(TextStyle.NARROW, Locale.ENGLISH)) }) }
                        }
                        OutlinedButton(onClick = { pickTime(time) { a = a.copy(triggerParam = "$day $it") } }) { Text("At $time") }
                    }
                    "DEADLINE_WITHIN" -> OutlinedTextField(a.triggerParam, { a = a.copy(triggerParam = it.filter(Char::isDigit)) }, label = { Text("Hours before the deadline") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                EnumPicker("Only if", ConditionType.entries, a.conditionType, { it.label }) { c ->
                    a = a.copy(conditionType = c.name, conditionParam = when (c) { ConditionType.OPEN_TASKS_TAGGED -> "study"; ConditionType.SPENT_TODAY_OVER -> "1000"; ConditionType.BUDGET_USED_OVER -> "90"; else -> "" })
                }
                when (a.conditionType) {
                    "OPEN_TASKS_TAGGED" -> OutlinedTextField(a.conditionParam, { a = a.copy(conditionParam = it.trim().lowercase()) }, label = { Text("Tag (“study” also checks your learning tracker)") }, singleLine = true)
                    "SPENT_TODAY_OVER" -> OutlinedTextField(a.conditionParam, { a = a.copy(conditionParam = it) }, label = { Text("Amount (₹)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    "BUDGET_USED_OVER" -> OutlinedTextField(a.conditionParam, { a = a.copy(conditionParam = it) }, label = { Text("Percent used") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                EnumPicker("Do", ActionType.entries, a.actionType, { it.label }) { x -> a = a.copy(actionType = x.name, actionParam = "") }
                when (a.actionType) {
                    "NOTIFY" -> OutlinedTextField(a.actionParam, { a = a.copy(actionParam = it) }, label = { Text("Notification title") }, singleLine = true)
                    "CREATE_TASK" -> OutlinedTextField(a.actionParam, { a = a.copy(actionParam = it) }, label = { Text("Task title") }, singleLine = true)
                    "STUDY_REMINDER" -> OutlinedTextField(a.actionParam, { a = a.copy(actionParam = it) }, label = { Text("Title (optional)") }, singleLine = true)
                }
                Text(describeAutomation(a), style = MaterialTheme.typography.bodySmall, color = LocalJarvisColors.current.secondary, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onSave(a.copy(name = a.name.trim())) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
