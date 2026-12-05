package com.subnexa.app.feature.editor

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.subnexa.app.data.db.CueEntity
import com.subnexa.app.data.db.ProjectEntity
import com.subnexa.app.data.media.ImportedSubtitles
import com.subnexa.app.data.media.SubtitleFileReader
import com.subnexa.app.data.media.WaveformSource
import com.subnexa.app.data.model.SubtitleStyle
import com.subnexa.app.data.prefs.SettingsDataStore
import com.subnexa.app.data.repo.CueRepository
import com.subnexa.app.data.repo.ProjectRepository
import com.subnexa.app.feature.export.ExportService
import com.subnexa.core.command.CueCommands
import com.subnexa.core.command.CommandHistory
import com.subnexa.core.command.EditCommand
import com.subnexa.core.format.SubtitleFormat
import com.subnexa.core.format.WriteOptions
import com.subnexa.core.model.Cue
import com.subnexa.core.model.SubtitleDocument
import com.subnexa.core.quality.QualityChecker
import com.subnexa.core.text.Normalizer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject

/** Everything the editor screen needs, hoisted into one stable state. */
data class EditorUiState(
    val project: ProjectEntity? = null,
    val cues: List<Cue> = emptyList(),
    val selection: Set<Int> = emptySet(),
    val positionMs: Long = 0L,
    val isPlaying: Boolean = false,
    val style: SubtitleStyle = SubtitleStyle.Default,
    val appearanceVisible: Boolean = false,
    val exportVisible: Boolean = false,
    val overviewVisible: Boolean = false,
    val previewVisible: Boolean = false,
    val pendingImport: ImportedSubtitles? = null,
    val waveform: FloatArray = FloatArray(0),
    val snapping: Boolean = true,
    val message: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false
)

/** Owns the command stack, autosave and all editor actions. */
@OptIn(FlowPreview::class)
@HiltViewModel
class EditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val projects: ProjectRepository,
    private val cues: CueRepository,
    private val subtitleFiles: SubtitleFileReader,
    private val waveforms: WaveformSource,
    private val settings: SettingsDataStore,
    private val exporter: ExportService
) : ViewModel() {
    private val projectId: Long = savedStateHandle.get<Long>("projectId") ?: -1L
    private val json = Json { ignoreUnknownKeys = true }
    private val history = CommandHistory()
    private val cueFlow = MutableStateFlow<List<Cue>>(emptyList())
    private var loaded = false

    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            settings.settings.onEach { prefs ->
                _state.update { it.copy(snapping = prefs.snapping) }
            }.launchIn(viewModelScope)

            val project = withContext(Dispatchers.IO) { projects.get(projectId) }
            val stored = withContext(Dispatchers.IO) { cues.list(projectId) }
            val waveform = if (project != null && project.videoUri.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    runCatching { waveforms.peaks(projectId, project.videoUri, project.durationMs) }
                        .getOrDefault(FloatArray(0))
                }
            } else FloatArray(0)
            val style = runCatching { json.decodeFromString<SubtitleStyle>(project?.styleJson.orEmpty()) }
                .getOrDefault(SubtitleStyle.Default)
            val initial = stored.mapIndexed { index, cue ->
                Cue(cue.startMs, cue.endMs, cue.text, index)
            }
            history.clear(initial)
            cueFlow.value = initial
            loaded = true
            _state.update {
                it.copy(
                    project = project,
                    cues = initial,
                    style = style,
                    waveform = waveform,
                    canUndo = history.canUndo,
                    canRedo = history.canRedo
                )
            }
        }

        cueFlow
            .debounce(500)
            .distinctUntilChanged()
            .onEach { list ->
                if (!loaded) return@onEach
                withContext(Dispatchers.IO) {
                    cues.replace(projectId, list.mapIndexed { index, cue ->
                        CueEntity(
                            projectId = projectId,
                            position = index,
                            startMs = cue.startMs,
                            endMs = cue.endMs,
                            text = cue.text
                        )
                    })
                }
            }
            .launchIn(viewModelScope)
    }

    /** Called by the player listener on every position change. */
    fun updatePosition(ms: Long) {
        _state.update { it.copy(positionMs = ms.coerceAtLeast(0)) }
    }

    /** Called by the player listener when play/pause changes. */
    fun updatePlaying(playing: Boolean) {
        _state.update { it.copy(isPlaying = playing) }
    }

    /** Selects one cue (or clears selection with null). */
    fun select(index: Int?) {
        _state.update { it.copy(selection = if (index == null) emptySet() else setOf(index)) }
    }

    /** Toggles selection for multi-select. */
    fun toggleSelection(index: Int) {
        _state.update { state ->
            val next = if (index in state.selection) state.selection - index else state.selection + index
            state.copy(selection = next)
        }
    }

    /** Applies a command and updates undo/redo availability. */
    fun execute(command: EditCommand) {
        history.execute(command)
        val list = history.state.cues
        cueFlow.value = list
        _state.update {
            it.copy(
                cues = list,
                selection = history.state.selection,
                canUndo = history.canUndo,
                canRedo = history.canRedo
            )
        }
    }

    /** Undoes the last edit. */
    fun undo() {
        if (history.undo()) publishHistory()
    }

    /** Redoes the last undone edit. */
    fun redo() {
        if (history.redo()) publishHistory()
    }

    private fun publishHistory() {
        val list = history.state.cues
        cueFlow.value = list
        _state.update {
            it.copy(
                cues = list,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                selection = history.state.selection
            )
        }
    }

    /** Adds a two-second cue at the current playhead. */
    fun addCue() {
        val position = _state.value.positionMs
        execute(CueCommands.insert(_state.value.cues, Cue(position, position + 2_000, "")))
    }

    /** Splits the cue at the playhead. */
    fun splitAtPlayhead() {
        val index = com.subnexa.app.feature.timeline.TimelineMath
            .findActiveCueIndex(_state.value.cues, _state.value.positionMs) ?: return
        execute(CueCommands.split(_state.value.cues, index, _state.value.positionMs))
    }

    /** Merges the selected cue with its successor. */
    fun mergeWithNext() {
        val index = _state.value.selection.firstOrNull() ?: return
        execute(CueCommands.mergeNext(_state.value.cues, index))
    }

    /** Deletes selected cues, or the cue at the playhead when nothing is selected. */
    fun deleteCues() {
        val state = _state.value
        val positions = state.selection.ifEmpty {
            com.subnexa.app.feature.timeline.TimelineMath
                .findActiveCueIndex(state.cues, state.positionMs)?.let { setOf(it) } ?: emptySet()
        }
        if (positions.isNotEmpty()) execute(CueCommands.delete(state.cues, positions))
    }

    /** Edits the text of the selected cue. */
    fun setText(text: String) {
        val index = _state.value.selection.firstOrNull() ?: return
        val cue = _state.value.cues.getOrNull(index) ?: return
        execute(CueCommands.editCue(_state.value.cues, index, cue.copy(text = text)))
    }

    /** Changes a cue boundary by a millisecond delta. */
    fun nudge(edge: TimingEdge, deltaMs: Long) {
        val index = _state.value.selection.firstOrNull() ?: return
        val cue = _state.value.cues.getOrNull(index) ?: return
        val updated = when (edge) {
            TimingEdge.START -> cue.copy(startMs = (cue.startMs + deltaMs).coerceIn(0, cue.endMs - 1))
            TimingEdge.END -> cue.copy(endMs = maxOf(cue.startMs + 1, cue.endMs + deltaMs))
        }
        execute(CueCommands.editCue(_state.value.cues, index, updated))
    }

    /** Moves a cue to an absolute start time, keeping its duration. */
    fun moveCue(index: Int, startMs: Long) {
        val cue = _state.value.cues.getOrNull(index) ?: return
        val start = startMs.coerceAtLeast(0)
        execute(CueCommands.editCue(_state.value.cues, index, cue.copy(startMs = start, endMs = start + cue.durationMs)))
    }

    /** Trims one boundary of a cue. */
    fun trimCue(index: Int, edge: TimingEdge, timeMs: Long) {
        val cue = _state.value.cues.getOrNull(index) ?: return
        val updated = when (edge) {
            TimingEdge.START -> cue.copy(startMs = timeMs.coerceIn(0, cue.endMs - 1))
            TimingEdge.END -> cue.copy(endMs = maxOf(cue.startMs + 1, timeMs))
        }
        execute(CueCommands.editCue(_state.value.cues, index, updated))
    }

    /** Selects every cue for bulk edits. */
    fun selectAll() {
        _state.update { it.copy(selection = it.cues.indices.toSet()) }
    }

    /** Clears the selection. */
    fun clearSelection() {
        _state.update { it.copy(selection = emptySet()) }
    }

    /** Find-and-replace across all cue texts. */
    fun replaceAllText(find: String, replacement: String) {
        if (find.isEmpty()) return
        val before = _state.value.cues
        val after = before.map { it.copy(text = it.text.replace(find, replacement)) }
        if (after != before) execute(CueCommands.replaceAll(before, after, "Find and replace"))
    }

    /** Shifts all cues or only the selection. */
    fun shiftTime(deltaMs: Long) {
        execute(CueCommands.shift(_state.value.cues, _state.value.selection, deltaMs))
    }

    /** Scales all cue times. */
    fun scaleTiming(factor: Double) {
        execute(CueCommands.scale(_state.value.cues, factor))
    }

    /** Replaces cue times and text after an explicit user decision about overlaps. */
    fun applyImport(normalize: Boolean) {
        val pending = _state.value.pendingImport ?: return
        val imported = pending.result.cues
        val final = if (normalize) Normalizer.normalize(imported).cues else imported
        val before = _state.value.cues
        execute(CueCommands.replaceAll(before, final.mapIndexed { i, cue -> cue.copy(position = i) }, "Import subtitles"))
        viewModelScope.launch {
            _state.value.project?.let { project ->
                projects.updateProject(project.copy(sourceType = com.subnexa.app.data.db.SourceType.IMPORTED))
            }
            _state.update { it.copy(pendingImport = null, message = "Imported ${final.size} cues") }
        }
    }

    /** Drops a pending import. */
    fun dismissImport() {
        _state.update { it.copy(pendingImport = null) }
    }

    /** Reads a subtitle file; an overlap decision is requested in the UI when needed. */
    fun import(uri: Uri) {
        viewModelScope.launch {
            val imported = withContext(Dispatchers.IO) {
                subtitleFiles.read(uri.toString(), _state.value.project?.durationMs)
            }
            _state.update { it.copy(pendingImport = imported) }
        }
    }

    /** Updates one style field and persists it into the project. */
    fun setStyle(style: SubtitleStyle) {
        _state.update { it.copy(style = style) }
        viewModelScope.launch {
            val project = _state.value.project ?: return@launch
            projects.updateProject(project.copy(styleJson = json.encodeToString(style)))
        }
    }

    /** Runs quality checks on the current cues. */
    fun qualityIssues() = QualityChecker.check(_state.value.cues)

    /** Applies safe fixes as a normal undoable command. */
    fun fixSafeIssues() {
        val before = _state.value.cues
        val fixed = QualityChecker.fixSafeIssues(before).cues
        if (fixed != before) execute(CueCommands.replaceAll(before, fixed, "Fix safe issues"))
    }

    /** Builds the export document from the current state. */
    private fun currentDocument(): SubtitleDocument {
        val state = _state.value
        return SubtitleDocument(
            cues = state.cues,
            style = state.style.let {
                com.subnexa.core.model.StyleSnapshot(
                    it.fontFamily, it.fontSizeSp, it.colorArgb, it.outlineDp,
                    it.backgroundBox, it.position.name, it.alignment.name
                )
            },
            language = state.project?.language,
            sourceType = state.project?.sourceType?.name ?: "MANUAL"
        )
    }

    /** Saves an export to a SAF URI. */
    fun exportTo(uri: Uri, format: SubtitleFormat, options: WriteOptions) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { exporter.saveTo(uri, currentDocument(), format, options) }
            _state.update { it.copy(message = "Exported ${format.name}") }
        }
    }

    /** Prepares a share intent off the main thread and hands it back to the UI. */
    fun share(format: SubtitleFormat, onIntent: (android.content.Intent) -> Unit) {
        viewModelScope.launch {
            val intent = withContext(Dispatchers.IO) { exporter.share(currentDocument(), format) }
            onIntent(intent)
        }
    }

    /** Visibility toggles for sheets. */
    fun setSheet(sheet: EditorSheet, visible: Boolean) {
        _state.update { state ->
            when (sheet) {
                EditorSheet.APPEARANCE -> state.copy(appearanceVisible = visible)
                EditorSheet.EXPORT -> state.copy(exportVisible = visible)
                EditorSheet.OVERVIEW -> state.copy(overviewVisible = visible)
                EditorSheet.PREVIEW -> state.copy(previewVisible = visible)
            }
        }
    }

    /** Clears a one-shot message after it has been shown. */
    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }
}

/** Which boundary a stepper changes. */
enum class TimingEdge { START, END }

/** Sheets owned by the editor. */
enum class EditorSheet { APPEARANCE, EXPORT, OVERVIEW, PREVIEW }
