package com.jarvis.assistant.ui.settings

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.speech.tts.Voice
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.BuildConfig
import com.jarvis.assistant.data.prefs.AccentTheme
import com.jarvis.assistant.data.prefs.DashboardWidget
import com.jarvis.assistant.data.prefs.QuickAction
import com.jarvis.assistant.engine.BriefingSections
import com.jarvis.assistant.system.DeviceStatus
import com.jarvis.assistant.system.Notifications
import com.jarvis.assistant.ui.components.ConfirmDialog
import com.jarvis.assistant.ui.components.Panel
import com.jarvis.assistant.ui.theme.LocalJarvisColors
import com.jarvis.assistant.ui.theme.accentColors
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

private val languages = listOf(
    "en-IN" to "English (India)",
    "en-US" to "English (US)",
    "en-GB" to "English (UK)",
    "hi-IN" to "Hindi",
    "kn-IN" to "Kannada",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    vm: SettingsViewModel,
    voices: List<Voice>,
    onTestVoice: () -> Unit,
    onBack: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenAi: () -> Unit = {},
) {
    val c = LocalJarvisColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by vm.settings.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    LaunchedEffect(message) { message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); vm.message.value = null } }

    var name by remember(s.userName) { mutableStateOf(s.userName) }
    var langMenu by remember { mutableStateOf(false) }
    var voiceMenu by remember { mutableStateOf(false) }
    var confirmWipe by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf<String?>(null) }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val json = vm.backupJson()
            val ok = runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) } }.isSuccess
            Toast.makeText(context, if (ok) "Backup saved" else "Backup failed", Toast.LENGTH_SHORT).show()
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) confirmRestore = runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
    }

    val notificationsOk = remember(refresh) { Notifications.canPost(context) }
    val exactOk = remember(refresh) { vm.alarms.canScheduleExact() }
    val batteryOk = remember(refresh) { DeviceStatus.isIgnoringBatteryOptimizations(context) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.textPrimary) }
                Column {
                    Text("SETTINGS", style = MaterialTheme.typography.titleSmall, color = c.primary)
                    Text("System configuration", style = MaterialTheme.typography.headlineSmall)
                }
            }
        }

        item {
            Panel(title = "Profile") {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("What should JARVIS call you?") }, singleLine = true)
                TextButton(onClick = { vm.setUserName(name) }, enabled = name != s.userName) { Text("Save name") }
            }
        }

        item {
            Panel(title = "Voice") {
                ToggleRow("Speak replies aloud", s.speakReplies, vm::setSpeak)
                Box {
                    SettingRow("Language", languages.firstOrNull { it.first == s.speechLanguage }?.second ?: s.speechLanguage) { langMenu = true }
                    DropdownMenu(langMenu, onDismissRequest = { langMenu = false }) {
                        languages.forEach { (tag, label) -> DropdownMenuItem(text = { Text(label) }, onClick = { vm.setLanguage(tag); langMenu = false }) }
                    }
                }
                val langVoices = voices.filter { it.locale.toLanguageTag().equals(s.speechLanguage, true) || it.locale.language == s.speechLanguage.substringBefore('-') }
                Box {
                    SettingRow("Voice", s.voiceName.ifBlank { "System default" }) { voiceMenu = true }
                    DropdownMenu(voiceMenu, onDismissRequest = { voiceMenu = false }) {
                        DropdownMenuItem(text = { Text("System default") }, onClick = { vm.setVoice(""); voiceMenu = false })
                        langVoices.take(30).forEach { v -> DropdownMenuItem(text = { Text(v.name) }, onClick = { vm.setVoice(v.name); voiceMenu = false }) }
                    }
                }
                if (langVoices.isEmpty()) Text("No offline voice installed for this language; the default voice will be used.", style = MaterialTheme.typography.bodySmall, color = c.warning)
                Text("Speaking speed  ${"%.1f".format(s.speechRate)}×", style = MaterialTheme.typography.bodyMedium)
                Slider(s.speechRate, vm::setRate, valueRange = 0.5f..2f, steps = 14)
                Text("Pitch  ${"%.1f".format(s.speechPitch)}", style = MaterialTheme.typography.bodyMedium)
                Slider(s.speechPitch, vm::setPitch, valueRange = 0.5f..1.6f, steps = 10)
                OutlinedButton(onClick = onTestVoice) { Text("Test voice") }
                Text(
                    "Voice commands use your phone's speech recogniser. For fully offline use, install the offline speech pack for your language in Android settings. Wake-word activation is not included; use push-to-talk.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                )
            }
        }

        item {
            Panel(title = "Appearance") {
                Text("Theme", style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    AccentTheme.entries.forEach { a ->
                        val ac = accentColors(a)
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { vm.setAccent(a) }) {
                            Box(Modifier.size(36.dp).clip(CircleShape).background(ac.primary).border(if (s.accent == a) 3.dp else 0.dp, Color.White, CircleShape))
                            Text(a.label, style = MaterialTheme.typography.labelSmall, color = if (s.accent == a) c.textPrimary else c.textSecondary)
                        }
                    }
                }
                Text("Animation intensity  ${(s.animationIntensity * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                Slider(s.animationIntensity, vm::setIntensity, valueRange = 0.1f..1f)
                ToggleRow("Low-power visuals", s.lowPowerMode, vm::setLowPower)
                ToggleRow("Switch to low power when Battery Saver is on", s.autoLowPower, vm::setAutoLowPower)
                ToggleRow("Haptic feedback", s.haptics, vm::setHaptics)
                ToggleRow("Start-up sound", s.startupSound, vm::setStartupSound)
                ToggleRow("Immersive full-screen (hide system bars)", s.immersive, vm::setImmersive)
            }
        }

        item {
            Panel(title = "Command Center layout") {
                Text("Reorder or hide dashboard cards.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                s.dashboardOrder.forEachIndexed { i, w ->
                    val hidden = w in s.dashboardHidden
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(w.label, Modifier.weight(1f), color = if (hidden) c.textSecondary else c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { vm.moveWidget(w, -1) }, enabled = i > 0) { Icon(Icons.Filled.KeyboardArrowUp, "Move ${w.label} up") }
                        IconButton(onClick = { vm.moveWidget(w, 1) }, enabled = i < s.dashboardOrder.lastIndex) { Icon(Icons.Filled.KeyboardArrowDown, "Move ${w.label} down") }
                        IconButton(onClick = { vm.toggleWidget(w) }) { Icon(if (hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (hidden) "Show ${w.label}" else "Hide ${w.label}") }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Quick actions", style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuickAction.entries.forEach { a -> FilterChip(a in s.quickActions, { vm.toggleQuickAction(a) }, label = { Text(a.label) }) }
                }
            }
        }

        item {
            Panel(title = "Reminders & permissions") {
                StatusRow("Notifications", notificationsOk, if (notificationsOk) "Allowed" else "Off — reminders can't alert you") {
                    if (Build.VERSION.SDK_INT >= 33 && !notificationsOk) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else context.startActivity(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName))
                }
                StatusRow("Exact alarms", exactOk, if (exactOk) "Reminders fire on time" else "Off — reminders may arrive a few minutes late") {
                    if (Build.VERSION.SDK_INT >= 31) context.startActivity(Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
                }
                StatusRow("Battery optimisation", batteryOk, if (batteryOk) "Unrestricted" else "Optimised — briefings may be delayed") {
                    context.startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
                Text("Reminders are restored automatically after a restart.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
        }

        item {
            Panel(title = "Briefings") {
                BriefingRow("Morning briefing notification", s.morningBriefing, s.morningTime) { e, t -> vm.setMorning(e, t) }
                BriefingRow("Evening summary notification", s.eveningBriefing, s.eveningTime) { e, t -> vm.setEvening(e, t) }
                Text(
                    "Scheduled by Android's WorkManager, so delivery can drift by several minutes. Say “Give me my morning briefing” any time for an instant one.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Text("Morning briefing includes", style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BriefingSections.MORNING.forEach { k -> FilterChip(k in s.briefingSections, { vm.toggleBriefingSection(k) }, label = { Text(sectionLabel(k)) }) }
                }
                Text("Evening summary includes", style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BriefingSections.EVENING.forEach { k -> FilterChip(k in s.briefingSections, { vm.toggleBriefingSection(k) }, label = { Text(sectionLabel(k)) }) }
                }
            }
        }

        item {
            Panel(title = "AI engine") {
                Text("Standard mode is always available", style = MaterialTheme.typography.titleMedium, color = c.success)
                Text(
                    "Commands are understood by a deterministic on-device engine: no model download, network or API keys.",
                    style = MaterialTheme.typography.bodyMedium, color = c.textSecondary,
                )
                Spacer(Modifier.height(8.dp))
                SettingRow("Advanced AI (on-device model)", "Models & settings") { onOpenAi() }
                Text(
                    "Run a local language model (llama.cpp, GGUF, 0.5–3B) for open questions. Actions stay limited to JARVIS's validated tools.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                )
            }
        }

        item {
            Panel(title = "Memory & data") {
                SettingRow("Manage memories", "Inspect, edit, export or delete") { onOpenMemory() }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    OutlinedButton(onClick = { backupLauncher.launch("jarvis-backup-${LocalDate.now()}.json") }) { Text("Back up") }
                    OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }) { Text("Restore") }
                }
                Text(
                    "Backups are plain JSON files saved where you choose; keep them somewhere private. Encrypted backups are planned.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                )
                TextButton(onClick = { confirmWipe = true }) { Text("Delete all data", color = c.error) }
            }
        }

        item {
            Panel(title = "About") {
                Text("JARVIS ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "All data is stored only on this device. There's no account and no analytics. The only network use is the REST client in the Developer workspace, and only when you press Send.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                )
            }
        }
    }

    if (confirmWipe) ConfirmDialog(
        "Delete all data?", "Every task, reminder, transaction, note, memory, conversation, downloaded AI model and setting will be permanently deleted from this device.",
        "Delete everything", onConfirm = { vm.deleteEverything() }, onDismiss = { confirmWipe = false },
    )
    confirmRestore?.let { text ->
        ConfirmDialog(
            "Restore backup?", "This replaces all current data on this device with the backup's contents.",
            "Restore", onConfirm = { vm.restore(text) }, onDismiss = { confirmRestore = null },
        )
    }
}

private fun sectionLabel(k: String) = when (k) {
    BriefingSections.SCHEDULE -> "Today's schedule"
    BriefingSections.OVERDUE -> "Overdue tasks"
    BriefingSections.DEADLINES -> "Deadlines"
    BriefingSections.PRIORITY -> "Top priorities"
    BriefingSections.HABITS -> "Habits"
    BriefingSections.STUDY -> "Study"
    BriefingSections.COMPLETED -> "Completed tasks"
    BriefingSections.EXPENSES -> "Expenses"
    BriefingSections.FOCUS -> "Focus time"
    BriefingSections.TOMORROW -> "Tomorrow"
    else -> k
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, onChange)
    }
}

@Composable
private fun SettingRow(label: String, value: String, onClick: () -> Unit) {
    val c = LocalJarvisColors.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, color = c.primary, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
    }
}

@Composable
private fun StatusRow(label: String, ok: Boolean, detail: String, onFix: () -> Unit) {
    val c = LocalJarvisColors.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (ok) c.success else c.warning))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        if (!ok) TextButton(onClick = onFix) { Text("Fix") }
    }
}

@Composable
private fun BriefingRow(label: String, enabled: Boolean, time: String, onChange: (Boolean, String) -> Unit) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = {
                val t = runCatching { LocalTime.parse(time) }.getOrDefault(LocalTime.of(7, 30))
                TimePickerDialog(context, { _, h, m -> onChange(enabled, "%02d:%02d".format(h, m)) }, t.hour, t.minute, false).show()
            }) { Text("At about $time") }
        }
        Switch(enabled, { onChange(it, time) })
    }
}
