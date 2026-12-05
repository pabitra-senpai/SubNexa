package com.subnexa.app.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.subnexa.app.data.prefs.AppSettings
import com.subnexa.app.data.prefs.SettingsDataStore
import com.subnexa.app.data.repo.DeletedProject
import com.subnexa.app.data.repo.ProjectRepository
import com.subnexa.app.data.repo.ProjectSort
import com.subnexa.app.data.repo.ProjectSummary
import com.subnexa.app.data.repo.VideoAccessChecker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** One-shot UI effects (messages and navigation). */
sealed interface LibraryEvent {
    data class Message(val text: String) : LibraryEvent
    data class OpenEditor(val projectId: Long) : LibraryEvent
}

/** Library state, including the deleted project kept for snackbar undo. */
data class LibraryUiState(
    val sort: ProjectSort = ProjectSort.RECENT,
    val needsRelink: Set<Long> = emptySet(),
    val pendingUndo: DeletedProject? = null,
    val renameTarget: Long? = null,
    val renameText: String = ""
)

/** Project CRUD and sorting for the library screen. */
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: ProjectRepository,
    private val settings: SettingsDataStore,
    private val access: VideoAccessChecker
) : ViewModel() {

    private val sort = settings.settings.map { it.sort }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings().sort
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val projects: StateFlow<List<ProjectSummary>> = sort.flatMapLatest { option ->
        repository.observeProjects(option)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<LibraryEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<LibraryEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            projects.collect { list ->
                val missing = withContext(Dispatchers.IO) {
                    list.filter { it.project.videoUri.isNotBlank() && !access.canRead(it.project.videoUri) }
                        .map { it.project.id }.toSet()
                }
                _uiState.value = _uiState.value.copy(needsRelink = missing)
            }
        }
        viewModelScope.launch {
            sort.collect { option -> _uiState.value = _uiState.value.copy(sort = option) }
        }
    }

    fun setSort(option: ProjectSort) {
        viewModelScope.launch { settings.setSort(option) }
    }

    fun openVideo(videoUri: String) {
        viewModelScope.launch {
            val id = repository.create(videoUri)
            _events.tryEmit(LibraryEvent.OpenEditor(id))
        }
    }

    fun createManual(name: String) {
        viewModelScope.launch {
            val id = repository.createManual(name)
            _events.tryEmit(LibraryEvent.OpenEditor(id))
        }
    }

    fun startRename(projectId: Long, currentName: String) {
        _uiState.value = _uiState.value.copy(renameTarget = projectId, renameText = currentName)
    }

    fun changeRenameText(text: String) {
        _uiState.value = _uiState.value.copy(renameText = text)
    }

    fun confirmRename() {
        val state = _uiState.value
        val id = state.renameTarget
        val name = state.renameText.trim()
        if (id != null && name.isNotEmpty()) {
            viewModelScope.launch { repository.rename(id, name) }
        }
        _uiState.value = state.copy(renameTarget = null, renameText = "")
    }

    fun cancelRename() {
        _uiState.value = _uiState.value.copy(renameTarget = null, renameText = "")
    }

    fun duplicate(projectId: Long) {
        viewModelScope.launch { repository.duplicate(projectId) }
    }

    fun delete(projectId: Long) {
        viewModelScope.launch {
            val deleted = repository.delete(projectId)
            if (deleted != null) _uiState.value = _uiState.value.copy(pendingUndo = deleted)
        }
    }

    fun undoDelete() {
        val deleted = _uiState.value.pendingUndo ?: return
        _uiState.value = _uiState.value.copy(pendingUndo = null)
        viewModelScope.launch { repository.restore(deleted) }
    }

    fun dismissUndo() {
        _uiState.value = _uiState.value.copy(pendingUndo = null)
    }

    fun relink(projectId: Long, videoUri: String) {
        viewModelScope.launch {
            repository.relink(projectId, videoUri)
            _uiState.value = _uiState.value.copy(
                needsRelink = _uiState.value.needsRelink - projectId
            )
        }
    }

}
