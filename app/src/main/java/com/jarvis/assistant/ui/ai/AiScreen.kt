package com.jarvis.assistant.ui.ai

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.ai.AiMode
import com.jarvis.assistant.ai.EngineState
import com.jarvis.assistant.ai.MemoryEstimator
import com.jarvis.assistant.ai.ModelCatalog
import com.jarvis.assistant.ai.TransferState
import com.jarvis.assistant.ui.components.ConfirmDialog
import com.jarvis.assistant.ui.components.EmptyHint
import com.jarvis.assistant.ui.components.GlowProgress
import com.jarvis.assistant.ui.components.Panel
import com.jarvis.assistant.ui.components.StatLine
import com.jarvis.assistant.ui.theme.LocalJarvisColors

@Composable
fun AiScreen(vm: AiViewModel, onBack: () -> Unit) {
    val c = LocalJarvisColors.current
    val context = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val installed by vm.models.installed.collectAsStateWithLifecycle()
    val state by vm.engine.state.collectAsStateWithLifecycle()
    val stats by vm.engine.lastStats.collectAsStateWithLifecycle()
    val notice by vm.engine.notice.collectAsStateWithLifecycle()
    val thermal by vm.engine.thermalStatus.collectAsStateWithLifecycle()
    val transfers by vm.transfers.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val freeRam by vm.freeRam.collectAsStateWithLifecycle()
    val totalRam by vm.totalRam.collectAsStateWithLifecycle()
    val freeStorage by vm.freeStorage.collectAsStateWithLifecycle()
    var deleting by remember { mutableStateOf<String?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    LaunchedEffect(message) { message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); vm.message.value = null } }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::import) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.textPrimary) }
                Column {
                    Text("AI ENGINE", style = MaterialTheme.typography.titleSmall, color = c.primary)
                    Text("Advanced AI", style = MaterialTheme.typography.headlineSmall)
                }
            }
        }

        item {
            Panel(title = "Mode") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiMode.entries.forEach { m -> FilterChip(s.mode == m, { vm.setMode(m) }, label = { Text(m.label) }) }
                }
                Text(
                    if (s.mode == AiMode.STANDARD) "Commands are handled by the deterministic engine only. No model is loaded."
                    else "Recognised commands still go to the deterministic engine. Anything else is answered by the local model, which can only act through JARVIS's validated tools. If the model can't run, Standard mode answers.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                )
            }
        }

        item {
            Panel(title = "Engine status") {
                val label = when (val st = state) {
                    EngineState.Unloaded -> "Not loaded (loads automatically when needed)"
                    is EngineState.Loading -> "Loading ${st.model}…"
                    is EngineState.Ready -> "Ready · ${st.info.description} · context ${st.info.ctx}"
                    is EngineState.Generating -> "Generating · ${st.info.description}"
                    is EngineState.Failed -> st.message
                }
                Text(label, style = MaterialTheme.typography.bodyMedium, color = if (state is EngineState.Failed) c.error else c.textPrimary)
                notice?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.warning) }
                StatLine("Free RAM", "${MemoryEstimator.format(freeRam)} of ${MemoryEstimator.format(totalRam)}")
                StatLine("Free storage", MemoryEstimator.format(freeStorage))
                StatLine("Thermal", thermalLabel(thermal), valueColor = if (thermal >= 2) c.warning else c.textPrimary)
                stats?.let { StatLine("Last reply", "%.1f tokens/s · %d tokens".format(it.tokensPerSecond, it.generatedTokens)) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = vm::load, enabled = s.activeModel.isNotBlank() && state !is EngineState.Loading) { Text("Load now") }
                    OutlinedButton(onClick = vm::unload, enabled = state is EngineState.Ready) { Text("Unload") }
                }
            }
        }

        item {
            Panel(title = "Installed models", trailing = { TextButton(onClick = { importer.launch(arrayOf("*/*")) }) { Text("Import GGUF") } }) {
                if (installed.isEmpty()) EmptyHint("No models yet. Import a .gguf file you already have, or download one below. Models are 0.5–3B parameters, quantised (Q4_K_M recommended).")
                transfers["import"]?.let { TransferRow(it, onCancel = { vm.cancelTransfer("import") }, onDismiss = { vm.clearFailure("import") }) }
                installed.forEach { m ->
                    val active = m.fileName == s.activeModel
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text((if (active) "● " else "") + (m.info?.displayName ?: m.fileName), style = MaterialTheme.typography.titleMedium, color = if (active) c.primary else c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val info = m.info
                        if (info != null) {
                            val need = MemoryEstimator.bytes(info, s.contextLength)
                            Text(
                                "${info.architecture} · ${info.parameterLabel} params · ${info.quantization} · ${MemoryEstimator.format(info.fileBytes)} on disk · needs ≈${MemoryEstimator.format(need)} RAM" +
                                    (info.contextLength?.let { " · trained context $it" } ?: "") + if (!info.hasChatTemplate) " · no chat template (ChatML used)" else "",
                                style = MaterialTheme.typography.bodySmall, color = if (need > freeRam) c.warning else c.textSecondary,
                            )
                            if (need > freeRam && freeRam > 0) Text("May not fit in the RAM that's free right now.", style = MaterialTheme.typography.bodySmall, color = c.warning)
                        } else Text("Unreadable: ${m.error}", style = MaterialTheme.typography.bodySmall, color = c.error)
                        Row {
                            if (!active && info != null) TextButton(onClick = { vm.setActive(m.fileName) }) { Text("Use this model") }
                            TextButton(onClick = { deleting = m.fileName }) { Text("Delete", color = c.error) }
                        }
                    }
                }
            }
        }

        item { Text("DOWNLOAD A MODEL", style = MaterialTheme.typography.titleSmall, color = c.primary) }
        item {
            Text(
                "Downloads come directly from the publishers' Hugging Face repositories and are checked before use. This is the only time JARVIS uses the network for AI; inference never does. Use Wi-Fi: files are 0.5–2 GB.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
            )
        }
        items(ModelCatalog.models, key = { it.id }) { m ->
            val have = installed.any { it.fileName == m.fileName }
            Panel {
                Text(m.name, style = MaterialTheme.typography.titleMedium)
                Text("${m.params} · ${m.quant} · ${MemoryEstimator.format(m.approxBytes)} download · ${m.publisher}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                Text("${m.note} License: ${m.license}.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                val t = transfers[m.id]
                when {
                    t != null -> TransferRow(t, onCancel = { vm.cancelTransfer(m.id) }, onDismiss = { vm.clearFailure(m.id) })
                    have -> Text("Installed", color = c.success, style = MaterialTheme.typography.bodyMedium)
                    else -> TextButton(onClick = { vm.download(m) }) { Text("Download") }
                }
            }
        }

        item {
            Panel(title = "Generation settings") {
                Text("Context length: ${s.contextLength} tokens", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(512, 1024, 2048, 4096).forEach { v -> FilterChip(s.contextLength == v, { vm.setContextLength(v) }, label = { Text("$v") }) }
                }
                Text("Longer context remembers more of the conversation but needs more RAM.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                Spacer(Modifier.height(8.dp))
                Text("Max reply length: ${s.maxTokens} tokens", style = MaterialTheme.typography.bodyMedium)
                Slider(s.maxTokens.toFloat(), { vm.setMaxTokens(it.toInt()) }, valueRange = 64f..1024f, steps = 14)
                Text("Creativity (temperature): ${"%.2f".format(s.temperature)}", style = MaterialTheme.typography.bodyMedium)
                Slider(s.temperature, { vm.setTemperature((it * 20).toInt() / 20f) }, valueRange = 0f..1.5f)
                Text("Top-p: ${"%.2f".format(s.topP)}", style = MaterialTheme.typography.bodyMedium)
                Slider(s.topP, { vm.setTopP((it * 20).toInt() / 20f) }, valueRange = 0.5f..1f)
                Text("CPU threads: ${if (s.threads == 0) "automatic" else s.threads}", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0, 2, 4, 6).forEach { v -> FilterChip(s.threads == v, { vm.setThreads(v) }, label = { Text(if (v == 0) "Auto" else "$v") }) }
                }
                Text("Unload after idle: ${if (s.idleUnloadMinutes == 0) "never" else "${s.idleUnloadMinutes} min"}", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2, 5, 15, 0).forEach { v -> FilterChip(s.idleUnloadMinutes == v, { vm.setIdleUnload(v) }, label = { Text(if (v == 0) "Never" else "$v min") }) }
                }
                ToggleRow("Use my notes and memories as context", s.useRetrieval, vm::setRetrieval)
                ToggleRow("Let the model use JARVIS tools (validated actions)", s.allowTools, vm::setTools)
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    deleting?.let { name ->
        ConfirmDialog("Delete model?", "$name will be removed from this phone. You can import or download it again later.", "Delete", onConfirm = { vm.delete(name) }, onDismiss = { deleting = null })
    }
}

@Composable
private fun TransferRow(t: TransferState, onCancel: () -> Unit, onDismiss: () -> Unit) {
    val c = LocalJarvisColors.current
    when (t) {
        is TransferState.Running -> Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t.label + if (t.totalBytes > 0) " · ${MemoryEstimator.format(t.doneBytes)} / ${MemoryEstimator.format(t.totalBytes)}" else "",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onCancel) { Text("Cancel") }
            }
            if (t.totalBytes > 0) GlowProgress(t.doneBytes.toFloat() / t.totalBytes)
        }
        is TransferState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t.message, color = c.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onDismiss) { Text("OK") }
        }
        is TransferState.Finished -> Text("Done", color = c.success)
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.width(8.dp))
        Switch(checked, onChange)
    }
}

private fun thermalLabel(s: Int) = when (s) {
    0 -> "Normal"; 1 -> "Light"; 2 -> "Moderate"; 3 -> "Severe — AI paused"; 4 -> "Critical — AI paused"; 5 -> "Emergency — AI paused"; 6 -> "Shutdown imminent"
    else -> "Unknown"
}
