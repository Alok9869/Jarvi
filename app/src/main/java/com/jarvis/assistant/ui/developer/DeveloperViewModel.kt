package com.jarvis.assistant.ui.developer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.data.db.ApiRequestEntity
import com.jarvis.assistant.data.db.BookmarkEntity
import com.jarvis.assistant.data.db.LearningItemEntity
import com.jarvis.assistant.data.db.MilestoneEntity
import com.jarvis.assistant.data.db.ProjectEntity
import com.jarvis.assistant.data.db.SnippetEntity
import com.jarvis.assistant.data.repo.DevRepository
import com.jarvis.assistant.engine.LearningTrack
import com.jarvis.assistant.tools.ApiClient
import com.jarvis.assistant.tools.ApiResponse
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ApiDraft(val method: String = "GET", val url: String = "https://", val headers: String = "Accept: application/json", val body: String = "")

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DeveloperViewModel @Inject constructor(private val repo: DevRepository) : ViewModel() {
    private fun <T> hot(f: kotlinx.coroutines.flow.Flow<T>, init: T) = f.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), init)

    val projects = hot(repo.projects(), emptyList())
    val projectProgress = hot(repo.projectProgress(), emptyList())
    val bookmarks = hot(repo.bookmarks(), emptyList())
    val apiHistory = hot(repo.apiHistory(), emptyList())
    val trackProgress = hot(repo.trackProgress(), emptyList())

    val track = MutableStateFlow(LearningTrack.JAVA)
    val learning: StateFlow<List<LearningItemEntity>> = hot(track.flatMapLatest { repo.learning(it) }, emptyList())

    val snippetQuery = MutableStateFlow("")
    val snippets: StateFlow<List<SnippetEntity>> = hot(snippetQuery.flatMapLatest { repo.snippets(it) }, emptyList())

    val selectedProject = MutableStateFlow<Long?>(null)
    val milestones: StateFlow<List<MilestoneEntity>> = hot(selectedProject.flatMapLatest { id -> repo.milestones(id ?: -1) }, emptyList())

    val apiDraft = MutableStateFlow(ApiDraft())
    val apiResponse = MutableStateFlow<ApiResponse?>(null)
    val apiBusy = MutableStateFlow(false)
    private var apiJob: Job? = null

    init { viewModelScope.launch { repo.seedRoadmapsIfEmpty() } }

    fun saveProject(p: ProjectEntity) = viewModelScope.launch { repo.saveProject(p) }
    fun deleteProject(id: Long) = viewModelScope.launch { repo.deleteProject(id); if (selectedProject.value == id) selectedProject.value = null }
    fun saveMilestone(m: MilestoneEntity) = viewModelScope.launch { repo.saveMilestone(m) }
    fun deleteMilestone(id: Long) = viewModelScope.launch { repo.deleteMilestone(id) }

    fun saveLearning(i: LearningItemEntity) = viewModelScope.launch { repo.saveLearning(i) }
    fun cycleStatus(i: LearningItemEntity) = viewModelScope.launch {
        val next = when (i.status) { "TODO" -> "IN_PROGRESS"; "IN_PROGRESS" -> "DONE"; "DONE" -> "REVISE"; else -> "TODO" }
        repo.saveLearning(i.copy(status = next))
    }
    fun deleteLearning(id: Long) = viewModelScope.launch { repo.deleteLearning(id) }

    fun saveSnippet(s: SnippetEntity) = viewModelScope.launch { repo.saveSnippet(s) }
    fun deleteSnippet(id: Long) = viewModelScope.launch { repo.deleteSnippet(id) }

    fun saveBookmark(b: BookmarkEntity) = viewModelScope.launch { repo.saveBookmark(b) }
    fun deleteBookmark(id: Long) = viewModelScope.launch { repo.deleteBookmark(id) }

    fun send() {
        val d = apiDraft.value
        apiJob?.cancel()
        apiBusy.value = true
        apiResponse.value = null
        apiJob = viewModelScope.launch {
            val r = ApiClient.send(d.method, d.url, d.headers, d.body)
            apiResponse.value = r
            apiBusy.value = false
            repo.recordApi(
                ApiRequestEntity(
                    method = d.method, url = d.url, headers = ApiClient.maskHeaders(d.headers), body = d.body.take(20_000),
                    status = r.status, durationMs = r.durationMs, responsePreview = (r.error ?: r.body).take(2_000),
                ),
            )
        }
    }
    fun cancelSend() { apiJob?.cancel(); apiBusy.value = false }
    fun loadFromHistory(h: ApiRequestEntity) {
        // Masked credentials are not restored; the user re-enters them.
        apiDraft.value = ApiDraft(h.method, h.url, h.headers.lines().filterNot { it.endsWith("••••") }.joinToString("\n"), h.body)
    }
    fun clearHistory() = viewModelScope.launch { repo.clearApiHistory() }
}
