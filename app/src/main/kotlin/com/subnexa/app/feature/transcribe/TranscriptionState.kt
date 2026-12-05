package com.subnexa.app.feature.transcribe

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Explicit states for transcription (B6). */
sealed interface TranscriptionState {
    data object Idle : TranscriptionState
    data class PreparingAudio(val progress: Int) : TranscriptionState
    data object LoadingModel : TranscriptionState
    data object DetectingLanguage : TranscriptionState
    data class Transcribing(
        val percent: Int,
        val etaMs: Long,
        val detectedLanguage: String?
    ) : TranscriptionState
    data object Finalizing : TranscriptionState
    data class Done(val cueCount: Int) : TranscriptionState
    data class Failed(val reason: String) : TranscriptionState
    data object Cancelled : TranscriptionState
}

/** Process-wide state shared between the foreground service and the UI. */
@Singleton
class TranscriptionStateHolder @Inject constructor() {
    private val _state = MutableStateFlow<TranscriptionState>(TranscriptionState.Idle)
    val state: StateFlow<TranscriptionState> = _state.asStateFlow()

    @Volatile
    var cancelled: Boolean = false

    fun publish(state: TranscriptionState) {
        _state.value = state
    }

    fun reset() {
        cancelled = false
        _state.value = TranscriptionState.Idle
    }
}
