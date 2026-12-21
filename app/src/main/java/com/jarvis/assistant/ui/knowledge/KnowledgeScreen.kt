package com.jarvis.assistant.ui.knowledge

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.data.db.NoteEntity
import com.jarvis.assistant.ui.components.ConfirmDialog
import com.jarvis.assistant.ui.components.EmptyHint
import com.jarvis.assistant.ui.components.Panel
import com.jarvis.assistant.ui.components.ScreenTitle
import com.jarvis.assistant.ui.theme.LocalJarvisColors
import com.jarvis.assistant.util.Fmt
import com.jarvis.assistant.util.toLocalDateTime
import kotlinx.coroutines.launch

@Composable
fun KnowledgeScreen(vm: NotesViewModel, onOpenNote: (Long) -> Unit, onOpenMemory: () -> Unit) {
    val c = LocalJarvisColors.current
    val notes by vm.list.collectAsStateWithLifecycle()
    val tags by vm.tags.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val tag by vm.tag.collectAsStateWithLifecycle()
    val fav by vm.favoritesOnly.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                ScreenTitle("Knowledge", "Notes & vault") {
                    TextButton(onClick = onOpenMemory) { Text("Memory") }
                }
            }
            item {
                OutlinedTextField(query, { vm.query.value = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), placeholder = { Text("Search all notes") }, singleLine = true)
            }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(fav, { vm.favoritesOnly.value = !fav }, label = { Text("★ Favorites") }) }
                    items(tags) { t -> FilterChip(tag == t, { vm.tag.value = if (tag == t) null else t }, label = { Text("#$t") }) }
                }
            }
            if (notes.isEmpty()) item { EmptyHint(if (query.isBlank()) "No notes yet. Tap + or say “Take a note…”." else "No notes match “$query”.", Modifier.padding(horizontal = 16.dp)) }
            items(notes, key = { it.id }) { n ->
                Panel(Modifier.padding(horizontal = 16.dp), onClick = { onOpenNote(n.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(n.title.ifBlank { "Untitled" }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { vm.toggleFavorite(n) }) {
                            Icon(if (n.favorite) Icons.Filled.Star else Icons.Filled.StarBorder, if (n.favorite) "Unfavorite" else "Favorite", tint = if (n.favorite) c.warning else c.textSecondary)
                        }
                    }
                    Text(n.body.replace('\n', ' ').take(140), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        n.updatedAt.toLocalDateTime().format(Fmt.dateTime) + if (n.tags.isNotBlank()) "  ·  " + n.tags.split(',').joinToString(" ") { "#$it" } else "",
                        style = MaterialTheme.typography.labelSmall, color = c.textSecondary,
                    )
                }
            }
        }
        FloatingActionButton(onClick = { onOpenNote(0) }, modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp), containerColor = c.primary, contentColor = Color.Black) {
            Icon(Icons.Filled.Add, "New note")
        }
    }
}

@Composable
fun NoteEditorScreen(vm: NotesViewModel, noteId: Long, onBack: () -> Unit, onOpenNote: (Long) -> Unit) {
    val c = LocalJarvisColors.current
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(noteId == 0L) }
    var note by remember { mutableStateOf(NoteEntity(title = "", body = "")) }
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var tags by rememberSaveable { mutableStateOf("") }
    var preview by rememberSaveable { mutableStateOf(noteId != 0L) }
    var confirmDelete by remember { mutableStateOf(false) }
    var missingLink by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(noteId) {
        if (noteId != 0L) vm.load(noteId)?.let { note = it; title = it.title; body = it.body; tags = it.tags.replace(",", ", ") }
        loaded = true
    }

    fun saveAndExit() {
        scope.launch {
            if (title.isNotBlank() || body.isNotBlank()) vm.save(note.copy(title = title.trim().ifBlank { body.lineSequence().first().take(60) }, body = body, tags = tags))
            onBack()
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::saveAndExit) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Save and go back", tint = c.textPrimary) }
            Text(if (noteId == 0L) "NEW NOTE" else "NOTE", style = MaterialTheme.typography.titleSmall, color = c.primary, modifier = Modifier.weight(1f))
            IconButton(onClick = { preview = !preview }) { Icon(if (preview) Icons.Filled.Edit else Icons.Filled.Visibility, if (preview) "Edit" else "Preview", tint = c.textSecondary) }
            if (noteId != 0L) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete note", tint = c.textSecondary) }
        }
        if (!loaded) return@Column
        if (preview) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text(title.ifBlank { "Untitled" }, style = MaterialTheme.typography.headlineSmall)
                if (tags.isNotBlank()) Text(tags.split(',').map { it.trim() }.filter { it.isNotBlank() }.joinToString(" ") { "#$it" }, color = c.secondary, style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.height(12.dp))
                MarkdownView(body)
                val links = noteLinks(body)
                if (links.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text("LINKED NOTES", style = MaterialTheme.typography.titleSmall, color = c.primary)
                    links.forEach { l ->
                        Text("↗ $l", color = c.primary, modifier = Modifier.padding(vertical = 6.dp).clickable {
                            scope.launch { vm.findByTitle(l)?.let { onOpenNote(it.id) } ?: run { missingLink = l } }
                        })
                    }
                }
            }
        } else {
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true)
                OutlinedTextField(tags, { tags = it }, Modifier.fillMaxWidth(), label = { Text("Tags (comma separated)") }, singleLine = true)
                OutlinedTextField(
                    body, { body = it }, Modifier.fillMaxWidth().weight(1f).padding(vertical = 8.dp),
                    label = { Text("Markdown — # heading, **bold**, - list, ```code```, [[Note link]]") },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                )
            }
        }
    }

    if (confirmDelete) ConfirmDialog("Delete this note?", "This can't be undone.", "Delete", onConfirm = { vm.delete(noteId); onBack() }, onDismiss = { confirmDelete = false })
    missingLink?.let { l ->
        ConfirmDialog("No note called “$l”", "Create it now?", "Create", destructive = false, onConfirm = {
            scope.launch { val id = vm.save(NoteEntity(title = l, body = "")); onOpenNote(id) }
        }, onDismiss = { missingLink = null })
    }
}
