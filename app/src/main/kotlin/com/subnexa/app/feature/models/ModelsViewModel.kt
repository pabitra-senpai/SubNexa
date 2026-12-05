package com.subnexa.app.feature.models

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.subnexa.app.BuildConfig
import com.subnexa.app.data.models.ModelAvailability
import com.subnexa.app.data.models.ModelEntry
import com.subnexa.app.data.models.ModelRepository
import com.subnexa.app.data.prefs.SettingsDataStore
import com.subnexa.app.data.update.UpdateInfo
import com.subnexa.app.data.update.UpdateLogic
import com.subnexa.app.service.DownloadWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import javax.inject.Inject

/** Model manager state. */
data class ModelsUiState(
    val models: List<ModelAvailability> = emptyList(),
    val wifiOnly: Boolean = true,
    val storageUsed: Long = 0L,
    val progress: Map<String, Int> = emptyMap(),
    val pendingImportEntry: String? = null,
    val updateRequired: Boolean = false,
    val message: String? = null
)

/** Downloads, imports and deletes models through WorkManager. */
@HiltViewModel
class ModelsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val models: ModelRepository,
    private val settings: SettingsDataStore
) : ViewModel() {
    private val workManager = WorkManager.getInstance(context)
    private val _state = MutableStateFlow(ModelsUiState())
    val state: StateFlow<ModelsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            settings.settings.collectLatest { prefs ->
                val required = runCatching {
                    Json.decodeFromString<UpdateInfo>(prefs.cachedUpdateJson)
                }.getOrNull()?.let {
                    UpdateLogic.isBelowMinimum(BuildConfig.VERSION_CODE, it.minVersionCode)
                } ?: false
                _state.update { it.copy(wifiOnly = prefs.wifiOnly, updateRequired = required) }
            }
        }
        viewModelScope.launch {
            models.models.collectLatest { list -> _state.update { it.copy(models = list) } }
        }
        refresh()
    }

    /** Reloads the manifest and storage usage. */
    fun refresh() {
        viewModelScope.launch {
            models.refresh()
            _state.update { it.copy(storageUsed = models.storageUsed()) }
        }
    }

    /** Starts a resumable download; Wi-Fi only is enforced with a WorkManager constraint. */
    fun download(entry: ModelEntry) {
        if (!models.isRamSufficient(entry)) {
            _state.update { it.copy(message = "This model needs ${entry.minRamMb / 1024} GB of RAM. Choose a smaller one.") }
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(
                if (_state.value.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            )
            .build()
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(DownloadWorker.input(entry.url, entry.fileName, entry.sizeBytes, entry.sha256))
            .setConstraints(constraints)
            .addTag(entry.id)
            .build()
        workManager.enqueueUniqueWork(entry.id, androidx.work.ExistingWorkPolicy.KEEP, request)
        viewModelScope.launch {
            workManager.getWorkInfosByTagFlow(entry.id).collectLatest { infos ->
                val percent = infos.firstOrNull()?.progress?.getInt(DownloadWorker.KEY_PROGRESS, -1) ?: -1
                _state.update { it.copy(progress = it.progress + (entry.id to percent)) }
            }
        }
    }

    /** Sets the Wi-Fi only preference. */
    fun setWifiOnly(enabled: Boolean) {
        viewModelScope.launch { settings.setWifiOnly(enabled) }
    }

    /** Deletes an installed model. */
    fun delete(entry: ModelEntry) {
        viewModelScope.launch { models.delete(entry) }
    }

    /** Records which model entry a local file is being imported for. */
    fun startImport(entryId: String) {
        _state.update { it.copy(pendingImportEntry = entryId) }
    }

    /** Imports a local model file after validating its header and checksum. */
    fun import(uri: Uri) {
        val id = _state.value.pendingImportEntry ?: return
        val entry = _state.value.models.firstOrNull { it.entry.id == id }?.entry ?: return
        viewModelScope.launch {
            val ok = models.importLocal(uri.toString(), entry)
            _state.update {
                it.copy(
                    pendingImportEntry = null,
                    message = if (ok) "Model imported" else "That model file is not valid for this entry"
                )
            }
        }
    }

    /** Clears a one-shot message. */
    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }
}
