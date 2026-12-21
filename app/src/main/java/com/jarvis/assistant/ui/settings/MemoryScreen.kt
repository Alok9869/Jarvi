package com.jarvis.assistant.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.data.db.MemoryEntity
import com.jarvis.assistant.data.repo.MemoryRepository
import com.jarvis.assistant.ui.components.ConfirmDialog
import com.jarvis.assistant.ui.components.EmptyHint
import com.jarvis.assistant.ui.components.Panel
import com.jarvis.assistant.ui.theme.LocalJarvisColors
import com.jarvis.assistant.util.Fmt
import com.jarvis.assistant.util.toLocalDateTime
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun MemoryScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val c = LocalJarvisColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val memories by vm.memories.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<MemoryEntity?>(null) }
    var deleting by remember { mutableStateOf<MemoryEntity?>(null) }
    var deleteAll by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val json = vm.memoriesJson()
            val ok = runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) } }.isSuccess
            Toast.makeText(context, if (ok) "Memories exported" else "Export failed", Toast.LENGTH_SHORT).show()
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.textPrimary) }
                Column(Modifier.weight(1f)) {
                    Text("MEMORY", style = MaterialTheme.typography.titleSmall, color = c.primary)
                    Text("What JARVIS remembers", style = MaterialTheme.typography.headlineSmall)
                }
            }
            Text(
                "JARVIS only stores what you explicitly ask it to remember (“Remember that…”) or add here. Everything stays on this device.",
                style = MaterialTheme.typography.bodyMedium, color = c.textSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                OutlinedButton(onClick = { editing = MemoryEntity(text = "") }) { Text("Add") }
                OutlinedButton(onClick = { exportLauncher.launch("jarvis-memories-${LocalDate.now()}.json") }, enabled = memories.isNotEmpty()) { Text("Export") }
                OutlinedButton(onClick = { deleteAll = true }, enabled = memories.isNotEmpty()) { Text("Delete all", color = c.error) }
            }
        }
        if (memories.isEmpty()) item { EmptyHint("Nothing remembered yet.") }
        items(memories, key = { it.id }) { m ->
            Panel(onClick = { editing = m }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.text, style = MaterialTheme.typography.bodyLarge)
                        Text("${m.category} · ${m.updatedAt.toLocalDateTime().format(Fmt.dateTime)}", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                    }
                    IconButton(onClick = { deleting = m }) { Icon(Icons.Filled.Delete, "Delete memory", tint = c.textSecondary) }
                }
            }
        }
    }

    editing?.let { m -> MemoryEditor(m, onSave = { text, cat -> if (m.id == 0L) vm.addMemory(text, cat) else vm.updateMemory(m.copy(text = text, category = cat)); editing = null }, onDismiss = { editing = null }) }
    deleting?.let { m -> ConfirmDialog("Forget this?", "“${m.text}” will be permanently deleted.", "Delete", onConfirm = { vm.deleteMemory(m.id) }, onDismiss = { deleting = null }) }
    if (deleteAll) ConfirmDialog("Delete all memories?", "Every stored memory will be permanently deleted. This can't be undone.", "Delete all", onConfirm = { vm.deleteAllMemories() }, onDismiss = { deleteAll = false })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemoryEditor(m: MemoryEntity, onSave: (String, String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(m.text) }
    var cat by remember { mutableStateOf(m.category) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = LocalJarvisColors.current.panel,
        title = { Text(if (m.id == 0L) "Add memory" else "Edit memory") },
        text = {
            Column {
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("What should JARVIS remember?") }, minLines = 2)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MemoryRepository.CATEGORIES.forEach { FilterChip(cat == it, { cat = it }, label = { Text(it) }) }
                }
            }
        },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onSave(text.trim(), cat) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
