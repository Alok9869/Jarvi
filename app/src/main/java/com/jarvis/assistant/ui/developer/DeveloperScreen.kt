package com.jarvis.assistant.ui.developer

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.data.db.BookmarkEntity
import com.jarvis.assistant.data.db.LearningItemEntity
import com.jarvis.assistant.data.db.MilestoneEntity
import com.jarvis.assistant.data.db.ProjectEntity
import com.jarvis.assistant.data.db.SnippetEntity
import com.jarvis.assistant.engine.LearningTrack
import com.jarvis.assistant.tools.ApiClient
import com.jarvis.assistant.tools.Codec
import com.jarvis.assistant.tools.CronExpression
import com.jarvis.assistant.tools.Json
import com.jarvis.assistant.tools.Xml
import com.jarvis.assistant.ui.components.ChipTabs
import com.jarvis.assistant.ui.components.ConfirmDialog
import com.jarvis.assistant.ui.components.EmptyHint
import com.jarvis.assistant.ui.components.GlowProgress
import com.jarvis.assistant.ui.components.Panel
import com.jarvis.assistant.ui.components.ScreenTitle
import com.jarvis.assistant.ui.components.copyToClipboard
import com.jarvis.assistant.ui.components.rememberLinkOpener
import com.jarvis.assistant.ui.knowledge.inline
import com.jarvis.assistant.ui.theme.LocalJarvisColors
import com.jarvis.assistant.util.Fmt
import com.jarvis.assistant.util.toEpochMillis
import com.jarvis.assistant.util.toLocalDateTime
import java.time.LocalDate
import java.time.LocalDateTime

private val tabs = listOf("Projects", "Learning", "Snippets", "Tools", "API client", "Repos & links")

@Composable
fun DeveloperScreen(vm: DeveloperViewModel, onBack: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenTitle("Developer", "Workspace") { TextButton(onClick = onBack) { Text("Back") } }
        ChipTabs(tabs, tab, { tab = it })
        Spacer(Modifier.height(8.dp))
        when (tab) {
            0 -> ProjectsTab(vm)
            1 -> LearningTab(vm)
            2 -> SnippetsTab(vm)
            3 -> ToolsTab()
            4 -> ApiTab(vm)
            else -> LinksTab(vm)
        }
    }
}

// ------------------------------------------------------------------ Projects

@Composable
private fun ProjectsTab(vm: DeveloperViewModel) {
    val c = LocalJarvisColors.current
    val context = LocalContext.current
    val projects by vm.projects.collectAsStateWithLifecycle()
    val progress by vm.projectProgress.collectAsStateWithLifecycle()
    val selected by vm.selectedProject.collectAsStateWithLifecycle()
    val milestones by vm.milestones.collectAsStateWithLifecycle()
    val openLink = rememberLinkOpener()
    var editing by remember { mutableStateOf<ProjectEntity?>(null) }
    var newMilestone by remember { mutableStateOf("") }
    var milestoneDate by remember { mutableStateOf<LocalDate?>(null) }
    var deleting by remember { mutableStateOf<ProjectEntity?>(null) }
    val byId = progress.associateBy { it.projectId }

    ListWithFab(onAdd = { editing = ProjectEntity(name = "") }, fabLabel = "Add project") {
        if (projects.isEmpty()) item { EmptyHint("No projects yet. Tap + to add one.", Modifier.padding(horizontal = 16.dp)) }
        items(projects, key = { it.id }) { p ->
            val pr = byId[p.id]
            val open = selected == p.id
            Panel(Modifier.padding(horizontal = 16.dp), onClick = { vm.selectedProject.value = if (open) null else p.id }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            listOfNotNull(p.status.lowercase().replaceFirstChar { it.uppercase() }, p.deadline?.let { "due " + it.toLocalDateTime().toLocalDate().format(Fmt.dayShort) }).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall, color = if (p.status == "ACTIVE") c.success else c.textSecondary,
                        )
                    }
                    TextButton(onClick = { editing = p }) { Text("Edit") }
                }
                if (p.description.isNotBlank()) Text(p.description, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                if (pr != null && pr.total > 0) {
                    Spacer(Modifier.height(6.dp))
                    GlowProgress(pr.done / pr.total.toFloat())
                    Text("${pr.done}/${pr.total} milestones", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                }
                if (open) {
                    if (p.repoUrl.isNotBlank()) TextButton(onClick = { openLink(p.repoUrl) }) { Text(p.repoUrl, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    milestones.forEach { m ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Checkbox(m.done, { vm.saveMilestone(m.copy(done = it)) })
                            Column(Modifier.weight(1f)) {
                                Text(m.title, color = if (m.done) c.textSecondary else c.textPrimary)
                                m.dueAt?.let { Text("Due " + it.toLocalDateTime().toLocalDate().format(Fmt.dayShort), style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
                            }
                            IconButton(onClick = { vm.deleteMilestone(m.id) }) { Icon(Icons.Filled.Delete, "Delete milestone", tint = c.textSecondary) }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(newMilestone, { newMilestone = it }, Modifier.weight(1f), label = { Text("New milestone") }, singleLine = true)
                        TextButton(onClick = {
                            val d = milestoneDate ?: LocalDate.now()
                            DatePickerDialog(context, { _, y, mo, day -> milestoneDate = LocalDate.of(y, mo + 1, day) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
                        }) { Text(milestoneDate?.format(Fmt.dayShort) ?: "Date") }
                        IconButton(enabled = newMilestone.isNotBlank(), onClick = {
                            vm.saveMilestone(MilestoneEntity(projectId = p.id, title = newMilestone.trim(), dueAt = milestoneDate?.atTime(18, 0)?.toEpochMillis()))
                            newMilestone = ""; milestoneDate = null
                        }) { Icon(Icons.Filled.Add, "Add milestone") }
                    }
                    TextButton(onClick = { deleting = p }) { Text("Delete project", color = c.error) }
                }
            }
        }
    }
    editing?.let { p -> ProjectEditor(p, onSave = { vm.saveProject(it); editing = null }, onDismiss = { editing = null }) }
    deleting?.let { p -> ConfirmDialog("Delete “${p.name}”?", "Its milestones are deleted too.", "Delete", onConfirm = { vm.deleteProject(p.id) }, onDismiss = { deleting = null }) }
}

@Composable
private fun ProjectEditor(initial: ProjectEntity, onSave: (ProjectEntity) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial.name) }
    var desc by remember { mutableStateOf(initial.description) }
    var repo by remember { mutableStateOf(initial.repoUrl) }
    var status by remember { mutableStateOf(initial.status) }
    var deadline by remember { mutableStateOf(initial.deadline?.toLocalDateTime()?.toLocalDate()) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = LocalJarvisColors.current.panel,
        title = { Text(if (initial.id == 0L) "New project" else "Edit project") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(desc, { desc = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                OutlinedTextField(repo, { repo = it }, label = { Text("Repository URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("ACTIVE", "PAUSED", "DONE").forEach { s -> FilterChip(status == s, { status = s }, label = { Text(s.lowercase().replaceFirstChar { it.uppercase() }) }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = {
                        val d = deadline ?: LocalDate.now().plusWeeks(2)
                        DatePickerDialog(context, { _, y, m, day -> deadline = LocalDate.of(y, m + 1, day) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
                    }) { Text(deadline?.let { "Deadline " + it.format(Fmt.dayShort) } ?: "Set deadline") }
                    if (deadline != null) TextButton(onClick = { deadline = null }) { Text("Clear") }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onSave(initial.copy(name = name.trim(), description = desc.trim(), repoUrl = repo.trim(), status = status, deadline = deadline?.atTime(23, 59)?.toEpochMillis()))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ------------------------------------------------------------------ Learning trackers

private val statusLabel = mapOf("TODO" to "To do", "IN_PROGRESS" to "In progress", "DONE" to "Done", "REVISE" to "Revise")

@Composable
private fun LearningTab(vm: DeveloperViewModel) {
    val c = LocalJarvisColors.current
    val track by vm.track.collectAsStateWithLifecycle()
    val items by vm.learning.collectAsStateWithLifecycle()
    val progress by vm.trackProgress.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<LearningItemEntity?>(null) }
    val openLink = rememberLinkOpener()

    Column {
        ChipTabs(LearningTrack.entries.map { it.label }, LearningTrack.entries.indexOf(track), { vm.track.value = LearningTrack.entries[it] })
        val p = progress.firstOrNull { it.track == track.name }
        if (p != null && p.total > 0) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                GlowProgress(p.done / p.total.toFloat())
                Text("${p.done} of ${p.total} done", style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
            }
        }
        if (track == LearningTrack.DSA && items.isNotEmpty()) {
            val counts = items.filter { it.status == "DONE" }.groupingBy { it.difficulty.ifBlank { "UNRATED" } }.eachCount()
            Text(
                "Solved: easy ${counts["EASY"] ?: 0} · medium ${counts["MEDIUM"] ?: 0} · hard ${counts["HARD"] ?: 0}",
                style = MaterialTheme.typography.bodySmall, color = c.secondary, modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        ListWithFab(onAdd = { editing = LearningItemEntity(track = track.name, title = "") }, fabLabel = "Add item") {
            if (items.isEmpty()) item { EmptyHint(if (track == LearningTrack.DSA) "No problems yet. Tap + or say “Add DSA problem two sum easy”." else "Nothing here yet.", Modifier.padding(horizontal = 16.dp)) }
            items(items, key = { it.id }) { i ->
                Panel(Modifier.padding(horizontal = 16.dp), onClick = { editing = i }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(i.title, style = MaterialTheme.typography.bodyLarge, color = if (i.status == "DONE") c.textSecondary else c.textPrimary)
                            val meta = listOf(i.difficulty.lowercase(), i.topic).filter { it.isNotBlank() }.joinToString(" · ")
                            if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        }
                        val color = when (i.status) { "DONE" -> c.success; "IN_PROGRESS" -> c.primary; "REVISE" -> c.warning; else -> c.textSecondary }
                        TextButton(onClick = { vm.cycleStatus(i) }) { Text(statusLabel[i.status] ?: i.status, color = color) }
                    }
                    if (i.link.isNotBlank()) Text("↗ " + i.link, color = c.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable { openLink(i.link) })
                }
            }
        }
    }
    editing?.let { item -> LearningEditor(item, onSave = { vm.saveLearning(it); editing = null }, onDelete = { vm.deleteLearning(item.id); editing = null }, onDismiss = { editing = null }) }
}

@Composable
private fun LearningEditor(initial: LearningItemEntity, onSave: (LearningItemEntity) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(initial.title) }
    var topic by remember { mutableStateOf(initial.topic) }
    var link by remember { mutableStateOf(initial.link) }
    var notes by remember { mutableStateOf(initial.notes) }
    var difficulty by remember { mutableStateOf(initial.difficulty) }
    var status by remember { mutableStateOf(initial.status) }
    val isDsa = initial.track == LearningTrack.DSA.name
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = LocalJarvisColors.current.panel,
        title = { Text(if (initial.id == 0L) "Add item" else "Edit item") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(title, { title = it }, label = { Text(if (isDsa) "Problem" else "Topic") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(topic, { topic = it }, label = { Text(if (isDsa) "Pattern (e.g. two pointers)" else if (initial.track == "INTERVIEW") "Company" else "Area") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (isDsa) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("EASY", "MEDIUM", "HARD").forEach { d -> FilterChip(difficulty == d, { difficulty = if (difficulty == d) "" else d }, label = { Text(d.lowercase()) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    statusLabel.forEach { (k, v) -> FilterChip(status == k, { status = k }, label = { Text(v) }) }
                }
                OutlinedTextField(link, { link = it }, label = { Text("Link") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                if (initial.id != 0L) TextButton(onClick = onDelete) { Text("Delete", color = LocalJarvisColors.current.error) }
            }
        },
        confirmButton = { TextButton(enabled = title.isNotBlank(), onClick = { onSave(initial.copy(title = title.trim(), topic = topic.trim(), link = link.trim(), notes = notes.trim(), difficulty = difficulty, status = status)) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ------------------------------------------------------------------ Snippets

@Composable
private fun SnippetsTab(vm: DeveloperViewModel) {
    val c = LocalJarvisColors.current
    val context = LocalContext.current
    val q by vm.snippetQuery.collectAsStateWithLifecycle()
    val snippets by vm.snippets.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<SnippetEntity?>(null) }
    var deleting by remember { mutableStateOf<SnippetEntity?>(null) }
    Column {
        OutlinedTextField(q, { vm.snippetQuery.value = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), placeholder = { Text("Search snippets") }, singleLine = true)
        ListWithFab(onAdd = { editing = SnippetEntity(title = "", code = "") }, fabLabel = "Add snippet") {
            if (snippets.isEmpty()) item { EmptyHint("No snippets yet.", Modifier.padding(horizontal = 16.dp)) }
            items(snippets, key = { it.id }) { s ->
                Panel(Modifier.padding(horizontal = 16.dp), onClick = { editing = s }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.title, style = MaterialTheme.typography.titleMedium)
                            Text(listOf(s.language, s.tags).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        }
                        IconButton(onClick = { copyToClipboard(context, s.title, s.code) }) { Icon(Icons.Filled.ContentCopy, "Copy code", tint = c.primary) }
                        IconButton(onClick = { deleting = s }) { Icon(Icons.Filled.Delete, "Delete", tint = c.textSecondary) }
                    }
                    CodeBox(s.code.lines().take(8).joinToString("\n"), s.language)
                }
            }
        }
    }
    editing?.let { s -> SnippetEditor(s, onSave = { vm.saveSnippet(it); editing = null }, onDismiss = { editing = null }) }
    deleting?.let { s -> ConfirmDialog("Delete “${s.title}”?", "This can't be undone.", "Delete", onConfirm = { vm.deleteSnippet(s.id) }, onDismiss = { deleting = null }) }
}

@Composable
private fun CodeBox(code: String, language: String) {
    com.jarvis.assistant.ui.knowledge.MarkdownView("```$language\n$code\n```")
}

@Composable
private fun SnippetEditor(initial: SnippetEntity, onSave: (SnippetEntity) -> Unit, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(initial.title) }
    var lang by remember { mutableStateOf(initial.language) }
    var tags by remember { mutableStateOf(initial.tags) }
    var code by remember { mutableStateOf(initial.code) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = LocalJarvisColors.current.panel,
        title = { Text(if (initial.id == 0L) "New snippet" else "Edit snippet") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(lang, { lang = it }, label = { Text("Language") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(tags, { tags = it }, label = { Text("Tags") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(code, { code = it }, label = { Text("Code") }, modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp), textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
            }
        },
        confirmButton = { TextButton(enabled = title.isNotBlank() && code.isNotBlank(), onClick = { onSave(initial.copy(title = title.trim(), language = lang.trim().lowercase(), tags = tags.trim(), code = code)) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ------------------------------------------------------------------ Offline tools

private val toolTabs = listOf("JSON", "Compare JSON", "XML", "Base64", "UUID", "Cron")

@Composable
private fun ToolsTab() {
    var tool by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        ChipTabs(toolTabs, tool, { tool = it })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (tool) {
                0 -> JsonTool()
                1 -> JsonCompareTool()
                2 -> XmlTool()
                3 -> Base64Tool()
                4 -> UuidTool()
                else -> CronTool()
            }
            Text("All tools on this tab work offline.", style = MaterialTheme.typography.bodySmall, color = LocalJarvisColors.current.textSecondary)
        }
    }
}

@Composable
private fun ToolInput(value: String, onChange: (String) -> Unit, label: String, minLines: Int = 6) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, minLines = minLines,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
    )
}

@Composable
private fun ToolOutput(text: String, error: Boolean = false) {
    val c = LocalJarvisColors.current
    val context = LocalContext.current
    if (text.isEmpty()) return
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFF050B14)).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (error) "ERROR" else "RESULT", style = MaterialTheme.typography.labelSmall, color = if (error) c.error else c.success, modifier = Modifier.weight(1f))
            if (!error) IconButton(onClick = { copyToClipboard(context, "Result", text) }) { Icon(Icons.Filled.ContentCopy, "Copy result", tint = c.primary) }
        }
        Text(text, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = if (error) c.error else c.textPrimary, modifier = Modifier.horizontalScroll(rememberScrollState()))
    }
}

@Composable
private fun JsonTool() {
    var input by rememberSaveable { mutableStateOf("") }
    var out by remember { mutableStateOf("" to false) }
    ToolInput(input, { input = it }, "JSON")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { out = runCatching { Json.format(Json.parse(input)) to false }.getOrElse { (it.message ?: "Invalid JSON") to true } }) { Text("Format") }
        OutlinedButton(onClick = { out = runCatching { Json.minify(Json.parse(input)) to false }.getOrElse { (it.message ?: "Invalid JSON") to true } }) { Text("Minify") }
        OutlinedButton(onClick = { out = runCatching { Json.parse(input); "Valid JSON" to false }.getOrElse { (it.message ?: "Invalid JSON") to true } }) { Text("Validate") }
    }
    ToolOutput(out.first, out.second)
}

@Composable
private fun JsonCompareTool() {
    var a by rememberSaveable { mutableStateOf("") }
    var b by rememberSaveable { mutableStateOf("") }
    var out by remember { mutableStateOf("" to false) }
    ToolInput(a, { a = it }, "Left JSON", 4)
    ToolInput(b, { b = it }, "Right JSON", 4)
    OutlinedButton(onClick = {
        out = runCatching {
            val d = Json.diff(Json.parse(a), Json.parse(b))
            (if (d.isEmpty()) "No differences." else "${d.size} difference${if (d.size == 1) "" else "s"}:\n" + d.joinToString("\n")) to false
        }.getOrElse { (it.message ?: "Invalid JSON") to true }
    }) { Text("Compare") }
    ToolOutput(out.first, out.second)
}

@Composable
private fun XmlTool() {
    var input by rememberSaveable { mutableStateOf("") }
    var out by remember { mutableStateOf("" to false) }
    ToolInput(input, { input = it }, "XML")
    OutlinedButton(onClick = { out = runCatching { Xml.format(input) to false }.getOrElse { (it.message ?: "Invalid XML") to true } }) { Text("Format") }
    ToolOutput(out.first, out.second)
}

@Composable
private fun Base64Tool() {
    var input by rememberSaveable { mutableStateOf("") }
    var urlSafe by rememberSaveable { mutableStateOf(false) }
    var out by remember { mutableStateOf("" to false) }
    ToolInput(input, { input = it }, "Text", 4)
    Row(verticalAlignment = Alignment.CenterVertically) { Text("URL-safe", Modifier.weight(1f)); Switch(urlSafe, { urlSafe = it }) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { out = Codec.base64Encode(input, urlSafe) to false }) { Text("Encode") }
        OutlinedButton(onClick = { out = runCatching { Codec.base64Decode(input) to false }.getOrElse { "Not valid Base64" to true } }) { Text("Decode") }
    }
    ToolOutput(out.first, out.second)
}

@Composable
private fun UuidTool() {
    var count by rememberSaveable { mutableStateOf("1") }
    var out by remember { mutableStateOf(Codec.uuids(1).joinToString("\n")) }
    OutlinedTextField(count, { count = it.filter(Char::isDigit).take(2) }, label = { Text("How many") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    OutlinedButton(onClick = { out = Codec.uuids(count.toIntOrNull() ?: 1).joinToString("\n") }) { Text("Generate") }
    ToolOutput(out)
}

@Composable
private fun CronTool() {
    var input by rememberSaveable { mutableStateOf("0 9 * * 1-5") }
    val result = remember(input) {
        runCatching {
            val c = CronExpression.parse(input)
            (c.describe() + "\n\nNext runs:\n" + c.next(LocalDateTime.now(), 5).joinToString("\n") { it.format(Fmt.dateTime) + " (" + it.dayOfWeek.name.lowercase().replaceFirstChar { ch -> ch.uppercase() } + ")" }) to false
        }.getOrElse { (it.message ?: "Invalid expression") to true }
    }
    OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth(), label = { Text("Cron: minute hour day month weekday") }, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace))
    FlowRowSamples(listOf("*/15 * * * *", "0 9 * * 1-5", "30 2 1 * *", "0 0 * * 0", "@daily")) { input = it }
    ToolOutput(result.first, result.second)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowSamples(samples: List<String>, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        samples.forEach { s -> androidx.compose.material3.AssistChip(onClick = { onPick(s) }, label = { Text(s, fontFamily = FontFamily.Monospace) }) }
    }
}

// ------------------------------------------------------------------ REST client

@Composable
private fun ApiTab(vm: DeveloperViewModel) {
    val c = LocalJarvisColors.current
    val draft by vm.apiDraft.collectAsStateWithLifecycle()
    val resp by vm.apiResponse.collectAsStateWithLifecycle()
    val busy by vm.apiBusy.collectAsStateWithLifecycle()
    val history by vm.apiHistory.collectAsStateWithLifecycle()
    var methodMenu by remember { mutableStateOf(false) }
    var showHeaders by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    OutlinedButton(onClick = { methodMenu = true }) { Text(draft.method, fontFamily = FontFamily.Monospace) }
                    DropdownMenu(methodMenu, { methodMenu = false }) {
                        ApiClient.METHODS.forEach { m -> DropdownMenuItem(text = { Text(m) }, onClick = { vm.apiDraft.value = draft.copy(method = m); methodMenu = false }) }
                    }
                }
                Spacer(Modifier.width(8.dp))
                OutlinedTextField(draft.url, { vm.apiDraft.value = draft.copy(url = it) }, Modifier.weight(1f), singleLine = true, label = { Text("URL") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            }
            if (draft.url.startsWith("http://", true)) Text("Plain http: the request isn't encrypted.", style = MaterialTheme.typography.bodySmall, color = c.warning)
        }
        item {
            ToolInput(draft.headers, { vm.apiDraft.value = draft.copy(headers = it) }, "Headers (one per line, Name: value)", 3)
            Text("Authorization, cookies, API keys and tokens are masked in saved history.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        if (draft.method in setOf("POST", "PUT", "PATCH", "DELETE")) item { ToolInput(draft.body, { vm.apiDraft.value = draft.copy(body = it) }, "Body", 5) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.Button(onClick = vm::send, enabled = !busy && draft.url.length > 8) { Text(if (busy) "Sending…" else "Send") }
                if (busy) OutlinedButton(onClick = vm::cancelSend) { Text("Cancel") }
            }
            Text("Sending uses the internet. Nothing else in JARVIS does.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        resp?.let { r ->
            item {
                Panel(title = "Response") {
                    if (r.error != null) Text(r.error, color = c.error)
                    else {
                        Text("${r.status} ${r.statusText} · ${r.durationMs} ms", color = if (r.status in 200..299) c.success else if (r.status >= 400) c.error else c.warning, style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { showHeaders = !showHeaders }) { Text(if (showHeaders) "Hide headers" else "Show ${r.headers.size} headers") }
                        if (showHeaders) r.headers.forEach { (k, v) -> Text("$k: " + if (ApiClient.isSensitive(k)) "••••" else v, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = c.textSecondary) }
                        ToolOutput(r.body.ifEmpty { "(empty body)" })
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("HISTORY", style = MaterialTheme.typography.titleSmall, color = c.primary, modifier = Modifier.weight(1f))
                if (history.isNotEmpty()) TextButton(onClick = { confirmClear = true }) { Text("Clear") }
            }
        }
        if (history.isEmpty()) item { EmptyHint("No requests yet.") }
        items(history, key = { it.id }) { h ->
            Row(Modifier.fillMaxWidth().clickable { vm.loadFromHistory(h) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(h.method, fontFamily = FontFamily.Monospace, color = c.secondary, modifier = Modifier.width(64.dp))
                Column(Modifier.weight(1f)) {
                    Text(h.url, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${if (h.status == 0) "failed" else h.status.toString()} · ${h.durationMs} ms · ${h.at.toLocalDateTime().format(Fmt.dateTime)}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            }
        }
    }
    if (confirmClear) ConfirmDialog("Clear request history?", "All saved requests are deleted.", "Clear", onConfirm = { vm.clearHistory() }, onDismiss = { confirmClear = false })
}

// ------------------------------------------------------------------ Repos & links

@Composable
private fun LinksTab(vm: DeveloperViewModel) {
    val c = LocalJarvisColors.current
    val links by vm.bookmarks.collectAsStateWithLifecycle()
    val openLink = rememberLinkOpener()
    var editing by remember { mutableStateOf<BookmarkEntity?>(null) }
    var deleting by remember { mutableStateOf<BookmarkEntity?>(null) }
    ListWithFab(onAdd = { editing = BookmarkEntity(title = "", url = "https://github.com/") }, fabLabel = "Add link") {
        if (links.isEmpty()) item { EmptyHint("Save GitHub repositories and useful links here.", Modifier.padding(horizontal = 16.dp)) }
        items(links, key = { it.id }) { b ->
            Panel(Modifier.padding(horizontal = 16.dp), onClick = { openLink(b.url) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text((if (b.kind == "GITHUB") "⌥ " else "↗ ") + b.title, style = MaterialTheme.typography.titleMedium)
                        Text(b.url, style = MaterialTheme.typography.bodySmall, color = c.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (b.notes.isNotBlank()) Text(inline(b.notes, c), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    TextButton(onClick = { editing = b }) { Text("Edit") }
                    IconButton(onClick = { deleting = b }) { Icon(Icons.Filled.Delete, "Delete", tint = c.textSecondary) }
                }
            }
        }
    }
    editing?.let { b ->
        var title by remember(b) { mutableStateOf(b.title) }
        var url by remember(b) { mutableStateOf(b.url) }
        var notes by remember(b) { mutableStateOf(b.notes) }
        AlertDialog(
            onDismissRequest = { editing = null }, containerColor = c.panel,
            title = { Text(if (b.id == 0L) "Add link" else "Edit link") },
            text = {
                Column {
                    OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(url, { url = it }, label = { Text("URL") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    OutlinedTextField(notes, { notes = it }, label = { Text("Notes") })
                }
            },
            confirmButton = {
                TextButton(enabled = title.isNotBlank() && (url.startsWith("https://") || url.startsWith("http://")), onClick = {
                    vm.saveBookmark(b.copy(title = title.trim(), url = url.trim(), notes = notes.trim())); editing = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
    deleting?.let { b -> ConfirmDialog("Delete “${b.title}”?", "This removes the bookmark only.", "Delete", onConfirm = { vm.deleteBookmark(b.id) }, onDismiss = { deleting = null }) }
}

// ------------------------------------------------------------------ shared

@Composable
fun ListWithFab(onAdd: () -> Unit, fabLabel: String, content: LazyListScope.() -> Unit) {
    val c = LocalJarvisColors.current
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        FloatingActionButton(onClick = onAdd, modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp), containerColor = c.primary, contentColor = Color.Black) {
            Icon(Icons.Filled.Add, fabLabel)
        }
    }
}
