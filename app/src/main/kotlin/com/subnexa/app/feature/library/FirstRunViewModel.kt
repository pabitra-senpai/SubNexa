package com.subnexa.app.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.subnexa.app.data.prefs.SettingsDataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Remembers whether the three intro cards have been shown. */
@HiltViewModel
class FirstRunViewModel @Inject constructor(private val settings: SettingsDataStore) : ViewModel() {
    val done: StateFlow<Boolean> = settings.settings.map { it.firstRunDone }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun complete() {
        viewModelScope.launch { settings.setFirstRunDone() }
    }
}
