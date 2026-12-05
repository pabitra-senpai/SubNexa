package com.subnexa.app.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.subnexa.app.data.db.CueEntity
import com.subnexa.app.data.db.SourceType
import com.subnexa.app.data.media.CompositeSubtitleTrackReader
import com.subnexa.app.data.media.SubtitleFileReader
import com.subnexa.app.data.media.SubtitleTrackInfo
import com.subnexa.app.data.media.TrackScanState
import com.subnexa.app.data.media.TrackScanner
import com.subnexa.app.data.prefs.AppSettings
import com.subnexa.app.data.prefs.SettingsDataStore
import com.subnexa.app.data.repo.CueRepository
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
    val renameText: String = "",
    val scanState: TrackScanState? = null,
    val trackPickerUri: String? = null,
    val extractionProgress: Float = 0f,
    val trackMessage: String? = null,
    val trackCounts: Map<Int, Int> = emptyMap(),
    val whisperSetupUri: String? = null
)

/** Project CRUD and sorting for the library screen. */
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: ProjectRepository,
    private val cueRepository: CueRepository,
    private val settings: SettingsDataStore,
    private val access: VideoAccessChecker,
    private val trackScanner: TrackScanner,
    private val trackReader: CompositeSubtitleTrackReader,
    private val subtitleFiles: SubtitleFileReader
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

    /** Scans tracks first; text tracks open the picker, other videos open the editor directly. */
    fun openVideo(videoUri: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(scanState = TrackScanState.Scanning, trackPickerUri = videoUri)
            val scan = withContext(Dispatchers.IO) { trackScanner.scan(videoUri) }
            val textTracks = (scan as? TrackScanState.Found)?.tracks?.filter { it.isText && !it.isCe }
            if (!textTracks.isNullOrEmpty()) {
                _uiState.value = _uiState.value.copy(scanState = scan)
                return@launch
            }
            _uiState.value = _uiState.value.copy(
                scanState = null, trackPickerUri = null, whisperSetupUri = videoUri
            )
        }
    }

    /** Creates a project without transcription when the person skips Whisper setup. */
    fun skipWhisperSetup() {
        val uri = _uiState.value.whisperSetupUri ?: return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(whisperSetupUri = null)
            val id = repository.create(uri)
            _events.tryEmit(LibraryEvent.OpenEditor(id))
        }
    }

    /** Navigates to an existing project, used after transcription starts. */
    fun openExistingProject(id: Long) {
        _uiState.value = _uiState.value.copy(whisperSetupUri = null)
        _events.tryEmit(LibraryEvent.OpenEditor(id))
    }

    /** Clears the Whisper setup sheet without creating a project. */
    fun dismissWhisperSetup() {
        _uiState.value = _uiState.value.copy(whisperSetupUri = null)
    }

    /** Quick count for one track, shown in the picker row. */
    fun estimateCues(track: SubtitleTrackInfo) {
        val uri = _uiState.value.trackPickerUri ?: return
        if (_uiState.value.trackCounts.containsKey(track.index)) return
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) {
                runCatching { trackReader.read(uri, track) {} }.getOrNull()?.cues?.size ?: 0
            }
            _uiState.value = _uiState.value.copy(
                trackCounts = _uiState.value.trackCounts + (track.index to count)
            )
        }
    }

    /** Extracts the chosen embedded track into a new project. */
    fun useTrack(track: SubtitleTrackInfo) {
        val uri = _uiState.value.trackPickerUri ?: return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(trackMessage = "Extracting subtitles")
            val extracted = withContext(Dispatchers.IO) {
                trackReader.read(uri, track) { progress ->
                    _uiState.value = _uiState.value.copy(extractionProgress = progress)
                }
            }
            if (extracted == null || extracted.cues.isEmpty()) {
                _uiState.value = _uiState.value.copy(
                    trackMessage = "This track could not be extracted. Try another track or import a file."
                )
                return@launch
            }
            val id = repository.create(uri, SourceType.EMBEDDED)
            withContext(Dispatchers.IO) {
                repository.updateProject(repository.get(id)!!.copy(language = track.language))
                cueRepository.replace(
                    id,
                    extracted.cues.mapIndexed { index, cue ->
                        CueEntity(projectId = id, position = index, startMs = cue.startMs, endMs = cue.endMs, text = cue.text)
                    }
                )
            }
            _uiState.value = _uiState.value.copy(
                scanState = null, trackPickerUri = null, extractionProgress = 0f, trackMessage = null
            )
            _events.tryEmit(LibraryEvent.OpenEditor(id))
        }
    }

    /** Closes the picker so the person can choose a subtitle file instead. */
    fun importFileInstead() {
        _uiState.value = _uiState.value.copy(scanState = null, trackMessage = null)
    }

    /** Creates a project from a subtitle file chosen during the track picker flow. */
    fun importIntoNewProject(uri: String) {
        val videoUri = _uiState.value.trackPickerUri ?: return
        viewModelScope.launch {
            val imported = withContext(Dispatchers.IO) {
                runCatching { subtitleFiles.read(uri) }.getOrNull()
            }
            if (imported == null || imported.result.cues.isEmpty()) {
                _uiState.value = _uiState.value.copy(trackMessage = "That file has no usable cues.")
                return@launch
            }
            val id = repository.create(videoUri, SourceType.IMPORTED)
            withContext(Dispatchers.IO) {
                cueRepository.replace(
                    id,
                    imported.result.cues.mapIndexed { index, cue ->
                        CueEntity(
                            projectId = id, position = index,
                            startMs = cue.startMs, endMs = cue.endMs, text = cue.text
                        )
                    }
                )
            }
            _uiState.value = _uiState.value.copy(
                scanState = null, trackPickerUri = null, trackMessage = null
            )
            _events.tryEmit(LibraryEvent.OpenEditor(id))
        }
    }

    /** Phase 7 replacement path: Whisper setup. */
    fun whisperInstead() {
        _uiState.value = _uiState.value.copy(
            scanState = null,
            trackMessage = "Whisper setup is added in Phase 7. You can import a subtitle file now."
        )
    }

    /** Dismisses the informational message. */
    fun dismissTrackMessage() {
        _uiState.value = _uiState.value.copy(trackMessage = null)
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
