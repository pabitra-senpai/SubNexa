package com.subnexa.app.feature.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.subnexa.app.core.designsystem.ThemeMode
import com.subnexa.app.data.prefs.SettingsDataStore
import com.subnexa.app.data.update.UpdateInfo
import com.subnexa.app.data.update.UpdateManager
import com.subnexa.app.data.update.UpdateState
import com.subnexa.app.data.update.WhatsNew
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

/** App-level state: persisted theme, updater state and the one-time What's new. */
@HiltViewModel
class AppViewModel @Inject constructor(
    settings: SettingsDataStore,
    private val updates: UpdateManager
) : ViewModel() {
    private val _themeMode = MutableStateFlow(ThemeMode.SYSTEM)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    val updateState: StateFlow<UpdateState> = updates.state
    val updateSheetOpen: StateFlow<Boolean> = updates.sheetOpen

    private val _whatsNew = MutableStateFlow<WhatsNew?>(null)
    val whatsNew: StateFlow<WhatsNew?> = _whatsNew.asStateFlow()

    init {
        viewModelScope.launch {
            settings.settings.collectLatest { prefs -> _themeMode.value = prefs.themeMode }
        }
        viewModelScope.launch {
            _whatsNew.value = updates.pendingWhatsNew()
        }
        viewModelScope.launch {
            updates.check(force = false, userInitiated = false)
        }
    }

    /** Manual check from Settings. */
    fun checkNow() {
        viewModelScope.launch { updates.check(force = true, userInitiated = true) }
    }

    fun updateNow(info: UpdateInfo) = updates.download(info)
    fun install() = updates.install()
    fun retry() = updates.retry()
    fun later() = updates.later()
    fun skip() = updates.skip()
    fun dismissSheet() = updates.dismiss()

    fun dismissWhatsNew() {
        viewModelScope.launch {
            updates.consumeWhatsNew()
            _whatsNew.value = null
        }
    }
}
