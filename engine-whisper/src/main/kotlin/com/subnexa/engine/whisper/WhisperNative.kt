package com.subnexa.engine.whisper

/** Callbacks invoked from native code while a window is being transcribed. */
interface NativeTranscribeCallbacks {
    /** Progress within the current window, 0..100. */
    fun onProgress(percent: Int)

    /** One finalized native segment, times in milliseconds. */
    fun onSegment(startMs: Long, endMs: Long, text: String)

    /** Return true to abort the current native call. */
    fun isCancelled(): Boolean
}

/** Low-level access to the native whisper.cpp bridge. */
object WhisperNative {
    @Volatile
    private var loadedLibrary: String? = null

    /** Loads one of the shipped native libraries exactly once. */
    @Synchronized
    fun loadLibrary(name: String) {
        val current = loadedLibrary
        if (current != null) {
            check(current == name) { "Whisper native library already loaded: $current" }
            return
        }
        System.loadLibrary(name)
        loadedLibrary = name
    }

    /** True once [loadLibrary] has completed successfully. */
    fun isLoaded(): Boolean = loadedLibrary != null

    /** Native whisper.cpp version string. */
    @JvmStatic external fun nativeVersion(): String

    /** Number of languages in the whisper.cpp language table. */
    @JvmStatic external fun nativeLanguageCount(): Int

    /** Short language code for a table index. */
    @JvmStatic external fun nativeLanguageCode(id: Int): String?

    /** Full language name for a table index. */
    @JvmStatic external fun nativeLanguageName(id: Int): String?

    /** Loads a model and returns a native context pointer, or 0 on failure. */
    @JvmStatic external fun nativeInit(modelPath: String, threads: Int): Long

    /** Frees a native context. */
    @JvmStatic external fun nativeFree(contextPointer: Long)

    /** Runs transcription on one PCM window; returns 0 on success, negative on error. */
    @JvmStatic external fun nativeTranscribe(
        contextPointer: Long,
        pcm16k: FloatArray,
        language: String?,
        translate: Boolean,
        threads: Int,
        offsetMs: Int,
        initialPrompt: String?,
        callbacks: NativeTranscribeCallbacks
    ): Int

    /** Number of native segments produced by the last call. */
    @JvmStatic external fun nativeSegmentCount(contextPointer: Long): Int

    /** Start of one native segment in milliseconds. */
    @JvmStatic external fun nativeSegmentStart(contextPointer: Long, index: Int): Long

    /** End of one native segment in milliseconds. */
    @JvmStatic external fun nativeSegmentEnd(contextPointer: Long, index: Int): Long

    /** Text of one native segment. */
    @JvmStatic external fun nativeSegmentText(contextPointer: Long, index: Int): String

    /** Language id detected by the last call. */
    @JvmStatic external fun nativeDetectedLanguage(contextPointer: Long): Int
}
