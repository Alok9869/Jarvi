package com.jarvis.assistant.ui.assistant

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.data.db.ChatMessageEntity
import com.jarvis.assistant.ui.components.ConfirmDialog
import com.jarvis.assistant.ui.components.JarvisOrb
import com.jarvis.assistant.ui.components.OrbState
import com.jarvis.assistant.ui.theme.LocalJarvisColors
import com.jarvis.assistant.util.Fmt
import com.jarvis.assistant.util.toLocalDateTime

private val suggestions = listOf(
    "What's my schedule today?",
    "Add 500 rupees for petrol",
    "Remind me to study Java at 8 PM",
    "How much have I spent this month?",
    "Start a 45 minute focus timer",
    "Give me my morning briefing",
    "Start a pomodoro",
    "I slept 7 hours",
    "Show my projects",
    "Help",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssistantScreen(vm: AssistantViewModel, onOpenSettings: () -> Unit) {
    val c = LocalJarvisColors.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val orb by vm.orbState.collectAsStateWithLifecycle()
    val level by vm.speech.level.collectAsStateWithLifecycle()
    val wordTick by vm.tts.wordTick.collectAsStateWithLifecycle()
    val speaking by vm.tts.speaking.collectAsStateWithLifecycle()
    val online by vm.online.collectAsStateWithLifecycle()
    val powerSave by vm.powerSave.collectAsStateWithLifecycle()
    val status by vm.statusLine.collectAsStateWithLifecycle()
    val streaming by vm.streaming.collectAsStateWithLifecycle()
    val generating by vm.generating.collectAsStateWithLifecycle()
    val ai by vm.aiSettings.collectAsStateWithLifecycle()
    val advancedOn = ai.mode == com.jarvis.assistant.ai.AiMode.ADVANCED
    val lowPower = settings.lowPowerMode || (settings.autoLowPower && powerSave)

    var input by rememberSaveable { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.startListening()
    }
    fun onMic() {
        if (settings.haptics) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        if (orb == OrbState.LISTENING) { vm.stopListening(); return }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) vm.startListening()
        else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }
    fun send() {
        if (input.isNotBlank()) {
            if (settings.haptics) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            vm.submit(input); input = ""
        }
    }

    // The list is bottom-anchored (reverseLayout), so the newest message is always on screen;
    // jump back to it whenever a new message arrives.
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) listState.scrollToItem(0) }
    val imeOpen = WindowInsets.isImeVisible

    Column(Modifier.fillMaxSize().imePadding()) {
        // Header
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("J.A.R.V.I.S", style = MaterialTheme.typography.titleSmall, color = c.primary)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(if (online) c.success else c.warning)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        (if (online) "ONLINE" else "OFFLINE") + (if (advancedOn) " · ADVANCED AI" else " · STANDARD") + if (lowPower) " · LOW POWER" else "",
                        style = MaterialTheme.typography.labelSmall, color = c.textSecondary,
                    )
                }
            }
            if (speaking) IconButton(onClick = vm::stopSpeaking) { Icon(Icons.Filled.VolumeOff, "Stop speaking", tint = c.textSecondary) }
            if (messages.isNotEmpty()) IconButton(onClick = { confirmClear = true }) { Icon(Icons.Filled.DeleteSweep, "Clear conversation", tint = c.textSecondary) }
            IconButton(onClick = onOpenSettings) { Icon(Icons.Filled.Settings, "Settings", tint = c.textSecondary) }
        }

        // Orb
        val orbHeight = when {
            imeOpen -> 110.dp
            messages.isEmpty() -> 340.dp
            else -> 230.dp
        }
        Box(
            Modifier.fillMaxWidth().height(orbHeight)
                .semantics { contentDescription = "JARVIS core, ${orb.name.lowercase()}. Tap to talk." }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onMic() },
            contentAlignment = Alignment.Center,
        ) {
            JarvisOrb(orb, Modifier.fillMaxSize(), level, wordTick, settings.animationIntensity, lowPower)
        }
        Text(
            when (orb) {
                OrbState.LISTENING -> status
                OrbState.PROCESSING -> "Processing…"
                OrbState.SPEAKING -> "Speaking"
                else -> status
            },
            style = MaterialTheme.typography.labelSmall, color = c.secondary, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
        )

        // Conversation
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        ) {
            if (messages.isEmpty()) {
                item {
                    Text(
                        "Tap the core or the mic to speak, or type a command. Everything runs on this phone.",
                        style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            // reverseLayout: the first item sits at the bottom, so the live reply goes first.
            if (generating) item(key = "streaming") { StreamingBubble(streaming.orEmpty(), status, onStop = vm::stopGenerating) }
            items(messages.asReversed(), key = { it.id }) { MessageBubble(it) }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)) {
            items(suggestions) { s ->
                AssistChip(
                    onClick = { vm.submit(s) },
                    label = { Text(s, maxLines = 1) },
                    colors = AssistChipDefaults.assistChipColors(labelColor = c.textPrimary, containerColor = c.panel),
                    border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = c.panelBorder),
                )
            }
        }

        // Input
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Type a command…") },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                trailingIcon = {
                    if (input.isNotBlank()) IconButton(onClick = ::send) { Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = c.primary) }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = c.primary, unfocusedBorderColor = c.panelBorder,
                    focusedContainerColor = c.panel, unfocusedContainerColor = c.panel,
                ),
            )
            Spacer(Modifier.width(10.dp))
            MicButton(listening = orb == OrbState.LISTENING, onClick = ::onMic)
        }
    }

    if (confirmClear) ConfirmDialog(
        "Clear conversation?", "This deletes the conversation history on this device. Tasks, expenses and memories are kept.",
        "Clear", onConfirm = { vm.clearHistory() }, onDismiss = { confirmClear = false },
    )
}

@Composable
private fun StatusDot(color: Color) {
    val t = rememberInfiniteTransition(label = "dot")
    val a by t.animateFloat(0.4f, 1f, infiniteRepeatable(tween(1200), RepeatMode.Reverse), label = "dotA")
    Box(Modifier.size(7.dp).clip(CircleShape).background(color.copy(alpha = a)))
}

@Composable
private fun MicButton(listening: Boolean, onClick: () -> Unit) {
    val c = LocalJarvisColors.current
    val t = rememberInfiniteTransition(label = "mic")
    val pulse by t.animateFloat(1f, if (listening) 1.12f else 1.03f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "micPulse")
    Box(
        Modifier.size(56.dp).scale(pulse).clip(CircleShape)
            .background(Brush.radialGradient(listOf(if (listening) c.secondary else c.primary, c.tertiary.copy(alpha = 0.6f))))
            .border(2.dp, Color.White.copy(alpha = 0.25f), CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = if (listening) "Stop listening" else "Push to talk" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (listening) Icons.Filled.Stop else Icons.Filled.Mic, null, tint = Color.Black)
    }
}

@Composable
private fun StreamingBubble(text: String, status: String, onStop: () -> Unit) {
    val c = LocalJarvisColors.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Column(
            Modifier.widthIn(max = 320.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(c.panel)
                .border(1.dp, c.tertiary.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .semantics { contentDescription = "JARVIS is replying" },
        ) {
            Text(text.ifBlank { status }, style = MaterialTheme.typography.bodyLarge, color = if (text.isBlank()) c.textSecondary else c.textPrimary)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ADVANCED AI", style = MaterialTheme.typography.labelSmall, color = c.tertiary, modifier = Modifier.weight(1f))
                androidx.compose.material3.TextButton(onClick = onStop) { Text("Stop", color = c.error) }
            }
        }
    }
}

@Composable
private fun MessageBubble(m: ChatMessageEntity) {
    val c = LocalJarvisColors.current
    val color = when (m.outcome) {
        "SUCCESS" -> c.success
        "ERROR" -> c.error
        else -> c.primary
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.fromUser) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier.widthIn(max = 320.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (m.fromUser) c.primary.copy(alpha = 0.16f) else c.panel)
                .border(1.dp, if (m.fromUser) c.primary.copy(alpha = 0.4f) else color.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(m.text, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
            if (m.details.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                m.details.lines().forEach { line ->
                    Text("› $line", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                }
            }
            Text(m.at.toLocalDateTime().format(Fmt.time), style = MaterialTheme.typography.labelSmall, color = c.textSecondary.copy(alpha = 0.6f), modifier = Modifier.align(Alignment.End))
        }
    }
}
