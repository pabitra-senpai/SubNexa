package com.subnexa.engine.whisper

/**
 * Low-level access to the native whisper.cpp bridge.
 *
 * The library name is supplied by the app flavour after the CPU guard has
 * decided whether the baseline or the ARMv8.2 build is safe on this device.
 */
object WhisperNative {
    private const val TAG = "WhisperNative"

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

    /** Returns true once [loadLibrary] has completed successfully. */
    fun isLoaded(): Boolean = loadedLibrary != null

    /** Native whisper.cpp version string, e.g. "v1.9.6". */
    @JvmStatic
    external fun nativeVersion(): String

    /** Number of languages in the whisper.cpp language table. */
    @JvmStatic
    external fun nativeLanguageCount(): Int

    /** Short language code for a table index, e.g. "bn". */
    @JvmStatic
    external fun nativeLanguageCode(id: Int): String?

    /** Full language name for a table index, e.g. "bengali". */
    @JvmStatic
    external fun nativeLanguageName(id: Int): String?
}
