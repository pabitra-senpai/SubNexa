package com.subnexa.app.feature.transcribe

import android.content.Context
import android.os.PowerManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.subnexa.app.BuildConfig
import com.subnexa.app.data.db.SourceType
import com.subnexa.app.data.models.ModelAvailability
import com.subnexa.app.data.models.ModelRepository
import com.subnexa.app.data.prefs.SettingsDataStore
import com.subnexa.app.data.repo.ProjectRepository
import com.subnexa.app.service.TranscriptionService
import com.subnexa.engine.whisper.WhisperLanguage
import com.subnexa.engine.whisper.WhisperLanguages
import com.subnexa.engine.whisper.WhisperNative
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Whisper setup sheet state. */
data class WhisperSetupUiState(
    val models: List<ModelAvailability> = emptyList(),
    val languages: List<WhisperLanguage> = emptyList(),
    val languageQuery: String = "",
    val selectedLanguage: String = "auto",
    val task: String = "transcribe",
    val background: Boolean = true,
    val batterySaver: Boolean = false,
    val interruptedWindows: Int = 0,
    val progress: TranscriptionState = TranscriptionState.Idle,
    val startedProjectId: Long? = null,
    val message: String? = null
)

/** Builds transcription options and starts the foreground service. */
@HiltViewModel
class WhisperSetupViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val projects: ProjectRepository,
    private val models: ModelRepository,
    private val settings: SettingsDataStore,
    private val holder: TranscriptionStateHolder
) : ViewModel() {
    private val _state = MutableStateFlow(WhisperSetupUiState())
    val state: StateFlow<WhisperSetupUiState> = _state.asStateFlow()
    private var videoUri: String? = null

    init {
        runCatching { WhisperNative.loadLibrary(BuildConfig.NATIVE_LIB_NAME) }
        viewModelScope.launch {
            models.refresh()
            val power = context.getSystemService(PowerManager::class.java)
            val available = models.models.value.filter { it.installed }
            val prefs = settings.settings.first()
            val interrupted = settings.interruptedWindow.first()
            val ordered = available.sortedByDescending { it.entry.id == prefs.defaultModelId }
            _state.update {
                it.copy(
                    models = ordered,
                    languages = runCatching { WhisperLanguages.all() }.getOrDefault(emptyList()),
                    selectedLanguage = prefs.language,
                    batterySaver = power?.isPowerSaveMode == true,
                    interruptedWindows = interrupted
                )
            }
        }
        viewModelScope.launch {
            holder.state.collect { state -> _state.update { it.copy(progress = state) } }
        }
    }

    /** Prepares the sheet for one video. */
    fun prepare(uri: String) {
        videoUri = uri
    }

    /** Filters the native language list by code or name. */
    fun setLanguageQuery(query: String) {
        _state.update { it.copy(languageQuery = query) }
    }

    /** Chooses a language code, or "auto". */
    fun setLanguage(code: String) {
        _state.update { it.copy(selectedLanguage = code) }
        viewModelScope.launch { settings.setLanguage(code) }
    }

    /** Switches between transcribe and translate-to-English. */
    fun setTask(task: String) {
        _state.update { it.copy(task = task) }
    }

    /** Controls the background toggle. */
    fun setBackground(enabled: Boolean) {
        _state.update { it.copy(background = enabled) }
    }

    /** Starts transcription for a newly created project. */
    fun start() {
        val uri = videoUri ?: return
        val entry = _state.value.models.firstOrNull()?.entry
        if (entry == null) {
            _state.update { it.copy(message = "Download a Whisper model first.") }
            return
        }
        viewModelScope.launch {
            val project = projects.getByVideoUri(uri)
                ?: projects.create(uri, SourceType.WHISPER)
            settings.setLanguage(_state.value.selectedLanguage)
            holder.reset()
            _state.update { it.copy(startedProjectId = project) }
            TranscriptionService.start(
                context,
                project,
                uri,
                entry.id,
                _state.value.selectedLanguage,
                _state.value.task == "translate",
                BuildConfig.DEFAULT_THREADS
            )
        }
    }

    /** Requests cancellation; completed windows are already saved. */
    fun cancel() {
        TranscriptionService.cancel(context)
    }

    /** Clears a one-shot message. */
    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }
}

