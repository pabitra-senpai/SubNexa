package com.subnexa.app.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.subnexa.app.BuildConfig
import com.subnexa.app.core.designsystem.ThemeMode
import com.subnexa.app.data.model.SubtitleStyle
import com.subnexa.app.data.models.ModelAvailability
import com.subnexa.app.data.models.ModelRepository
import com.subnexa.app.data.prefs.AppSettings
import com.subnexa.app.data.prefs.SettingsDataStore
import com.subnexa.app.data.update.UpdateInfo
import com.subnexa.app.data.update.UpdateLogic
import com.subnexa.app.data.update.UpdateManager
import com.subnexa.app.diagnostics.DiagnosticsReporter
import com.subnexa.app.di.IoDispatcher
import com.subnexa.app.service.UpdateScheduler
import com.subnexa.engine.whisper.WhisperLanguage
import com.subnexa.engine.whisper.WhisperLanguages
import com.subnexa.engine.whisper.WhisperNative
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import javax.inject.Inject

/** Settings screen state. */
data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val models: List<ModelAvailability> = emptyList(),
    val languages: List<WhisperLanguage> = emptyList(),
    val modelStorageBytes: Long = 0L,
    val cacheBytes: Long = 0L,
    val updateRequired: Boolean = false,
    val message: String? = null
)

/** Reads and writes every persisted setting, storage stats and diagnostics. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsDataStore,
    private val models: ModelRepository,
    private val updates: UpdateManager,
    private val diagnostics: DiagnosticsReporter,
    @IoDispatcher private val dispatcher: CoroutineDispatcher
) : ViewModel() {
    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            settings.settings.collectLatest { prefs ->
                val required = runCatching {
                    Json.decodeFromString<UpdateInfo>(prefs.cachedUpdateJson)
                }.getOrNull()?.let {
                    UpdateLogic.isBelowMinimum(BuildConfig.VERSION_CODE, it.minVersionCode)
                } ?: false
                _state.update { it.copy(settings = prefs, updateRequired = required) }
            }
        }
        viewModelScope.launch {
            models.refresh()
            _state.update { it.copy(models = models.models.value) }
        }
        viewModelScope.launch {
            val languages = runCatching {
                WhisperNative.loadLibrary(BuildConfig.NATIVE_LIB_NAME)
                WhisperLanguages.all()
            }.getOrDefault(emptyList())
            _state.update { it.copy(languages = languages) }
        }
        refreshStorage()
    }

    fun setTheme(mode: ThemeMode) {
        viewModelScope.launch { settings.setThemeMode(mode) }
    }

    fun setSnapping(enabled: Boolean) {
        viewModelScope.launch { settings.setSnapping(enabled) }
    }

    fun setLanguage(code: String) {
        viewModelScope.launch { settings.setLanguage(code) }
    }

    fun setDefaultModel(id: String) {
        viewModelScope.launch { settings.setDefaultModel(id) }
    }

    fun setDefaultStyle(style: SubtitleStyle) {
        viewModelScope.launch { settings.setDefaultStyleJson(Json.encodeToString(style)) }
    }

    fun setChannel(channel: String) {
        viewModelScope.launch { settings.setUpdateChannel(channel) }
    }

    fun setWifiOnly(enabled: Boolean) {
        viewModelScope.launch {
            settings.setWifiOnly(enabled)
            if (settings.settings.first().dailyUpdateCheck) {
                UpdateScheduler.schedule(context, enabled)
            }
        }
    }

    fun setDailyUpdateCheck(enabled: Boolean) {
        viewModelScope.launch {
            settings.setDailyUpdateCheck(enabled)
            if (enabled) {
                UpdateScheduler.schedule(context, settings.settings.first().wifiOnly)
            } else {
                UpdateScheduler.cancel(context)
            }
        }
    }

    /** Manual check; the app-level update sheet opens when there is a result. */
    fun checkForUpdates() {
        viewModelScope.launch { updates.check(force = true, userInitiated = true) }
    }

    /** Recomputes model and cache sizes. */
    fun refreshStorage() {
        viewModelScope.launch {
            val modelsBytes = models.storageUsed()
            val cacheBytes = withContext(dispatcher) {
                context.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            }
            _state.update { it.copy(modelStorageBytes = modelsBytes, cacheBytes = cacheBytes) }
        }
    }

    /** Deletes cache files but keeps a downloaded update APK that is waiting to install. */
    fun clearCache() {
        viewModelScope.launch {
            withContext(dispatcher) {
                context.cacheDir.listFiles()?.forEach { entry ->
                    if (entry.name != "updates") entry.deleteRecursively()
                }
            }
            refreshStorage()
            _state.update { it.copy(message = "Cache cleared") }
        }
    }

    /** Builds the report off the main thread and opens the share sheet. */
    fun shareDiagnostics() {
        viewModelScope.launch {
            val report = withContext(dispatcher) { diagnostics.buildReport() }
            diagnostics.share(report)
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    /** Human-readable size used by the storage section. */
    fun formatBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024L * 1024L -> "%.1f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
        bytes >= 1024L * 1024L -> "%d MB".format(bytes / (1024L * 1024L))
        bytes >= 1024L -> "%d KB".format(bytes / 1024L)
        else -> "$bytes B"
    }
}
