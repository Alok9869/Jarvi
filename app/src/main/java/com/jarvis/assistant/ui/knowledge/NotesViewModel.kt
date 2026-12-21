package com.jarvis.assistant.ui.knowledge

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.data.db.NoteEntity
import com.jarvis.assistant.data.repo.NoteRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NotesViewModel @Inject constructor(private val notes: NoteRepository) : ViewModel() {
    val query = MutableStateFlow("")
    val tag = MutableStateFlow<String?>(null)
    val favoritesOnly = MutableStateFlow(false)

    private val base = query.flatMapLatest { notes.observe(it) }

    val list: StateFlow<List<NoteEntity>> = combine(base, tag, favoritesOnly) { all, t, fav ->
        all.filter { n -> (t == null || n.tags.split(',').contains(t)) && (!fav || n.favorite) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val tags: StateFlow<List<String>> = notes.observe("").map { all ->
        all.flatMap { it.tags.split(',') }.filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    suspend fun findByTitle(title: String): NoteEntity? = notes.search(title).firstOrNull { it.title.equals(title, ignoreCase = true) }
    suspend fun load(id: Long): NoteEntity? = notes.get(id)
    suspend fun save(n: NoteEntity): Long = notes.save(n)
    fun delete(id: Long) = viewModelScope.launch { notes.delete(id) }
    fun toggleFavorite(n: NoteEntity) = viewModelScope.launch { notes.save(n.copy(favorite = !n.favorite)) }
}
