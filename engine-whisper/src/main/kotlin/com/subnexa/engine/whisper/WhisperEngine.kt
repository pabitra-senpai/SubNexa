package com.subnexa.engine.whisper

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Result of loading a model. */
sealed interface LoadResult {
    data object Success : LoadResult
    data class Failed(val reason: String) : LoadResult
}

/** One native subtitle segment, in milliseconds. */
data class Segment(val startMs: Long, val endMs: Long, val text: String)

/** Options for one transcription call. */
data class TranscribeOptions(
    val language: String = "auto",
    val translate: Boolean = false,
    val threads: Int = 4,
    val offsetMs: Int = 0,
    val initialPrompt: String? = null
)

/** Callbacks for streaming transcription (B9). */
interface TranscribeCallbacks {
    fun onProgress(percent: Int)
    fun onSegment(segment: Segment)
    fun isCancelled(): Boolean
}

/** Result of one transcription call. */
data class TranscribeResult(
    val segments: List<Segment>,
    val detectedLanguage: String?
)

/** A language from whisper.cpp's own table. */
data class WhisperLanguage(val code: String, val name: String)

/** Public on-device engine contract. */
interface WhisperEngine {
    suspend fun load(modelPath: String, threads: Int): LoadResult
    suspend fun detectLanguage(pcm16k: FloatArray): DetectedLanguage?
    fun transcribe(
        pcm16k: FloatArray,
        options: TranscribeOptions,
        callbacks: TranscribeCallbacks
    ): TranscribeResult
    fun release()
}

/** Detected language with a human-readable name. */
data class DetectedLanguage(val code: String, val name: String)

/** All languages exposed by the pinned whisper.cpp language table. */
object WhisperLanguages {
    /** Codes and names come from native `whisper_lang_str`/`whisper_lang_str_full`. */
    fun all(): List<WhisperLanguage> = (0 until WhisperNative.nativeLanguageCount()).mapNotNull { id ->
        val code = WhisperNative.nativeLanguageCode(id)
        val name = WhisperNative.nativeLanguageName(id)
        if (code.isNullOrBlank() || name.isNullOrBlank()) null else WhisperLanguage(code, name)
    }

    /** Finds a language by code, case-insensitively. */
    fun find(code: String): WhisperLanguage? = all().firstOrNull { it.code.equals(code, true) }
}

/** JNI-backed engine. One context per process, guarded against concurrent use. */
class WhisperEngineImpl : WhisperEngine {
    @Volatile
    private var pointer: Long = 0L
    private val lock = Any()

    override suspend fun load(modelPath: String, threads: Int): LoadResult = withContext(Dispatchers.IO) {
        synchronized(lock) {
            if (pointer != 0L) WhisperNative.nativeFree(pointer)
            pointer = WhisperNative.nativeInit(modelPath, threads)
            if (pointer != 0L) LoadResult.Success else LoadResult.Failed("The model could not be loaded")
        }
    }

    override suspend fun detectLanguage(pcm16k: FloatArray): DetectedLanguage? = withContext(Dispatchers.IO) {
        if (pointer == 0L || pcm16k.isEmpty()) return@withContext null
        val sample = pcm16k.copyOf(minOf(pcm16k.size, 30 * 16000))
        val noOp = object : NativeTranscribeCallbacks {
            override fun onProgress(percent: Int) = Unit
            override fun onSegment(startMs: Long, endMs: Long, text: String) = Unit
            override fun isCancelled(): Boolean = false
        }
        synchronized(lock) {
            WhisperNative.nativeTranscribe(pointer, sample, "auto", false, 1, 0, null, noOp)
            val id = WhisperNative.nativeDetectedLanguage(pointer)
            val code = WhisperNative.nativeLanguageCode(id)
            val name = WhisperNative.nativeLanguageName(id)
            if (code.isNullOrBlank()) null else DetectedLanguage(code, name ?: code)
        }
    }

    override fun transcribe(
        pcm16k: FloatArray,
        options: TranscribeOptions,
        callbacks: TranscribeCallbacks
    ): TranscribeResult = synchronized(lock) {
        check(pointer != 0L) { "Load a model before transcribing" }
        val nativeCallbacks = object : NativeTranscribeCallbacks {
            override fun onProgress(percent: Int) = callbacks.onProgress(percent)
            override fun onSegment(startMs: Long, endMs: Long, text: String) =
                callbacks.onSegment(Segment(startMs, endMs, text))
            override fun isCancelled(): Boolean = callbacks.isCancelled()
        }
        val status = WhisperNative.nativeTranscribe(
            pointer,
            pcm16k,
            options.language,
            options.translate,
            options.threads,
            options.offsetMs,
            options.initialPrompt,
            nativeCallbacks
        )
        if (status < 0) return@synchronized TranscribeResult(emptyList(), null)
        val count = WhisperNative.nativeSegmentCount(pointer)
        val segments = (0 until count).map { index ->
            Segment(
                WhisperNative.nativeSegmentStart(pointer, index),
                WhisperNative.nativeSegmentEnd(pointer, index),
                WhisperNative.nativeSegmentText(pointer, index)
            )
        }
        val id = WhisperNative.nativeDetectedLanguage(pointer)
        val code = WhisperNative.nativeLanguageCode(id)
        TranscribeResult(segments, code)
    }

    override fun release() = synchronized(lock) {
        if (pointer != 0L) {
            WhisperNative.nativeFree(pointer)
            pointer = 0L
        }
    }
}
