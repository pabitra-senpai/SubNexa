package com.subnexa.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.subnexa.engine.whisper.WhisperNative
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Verifies that the flavour's native library can be loaded (Phase 1 acceptance). */
@RunWith(AndroidJUnit4::class)
class NativeLibrarySmokeTest {
    @Test
    fun nativeLibraryLoadsAndReportsVersion() {
        WhisperNative.loadLibrary(BuildConfig.NATIVE_LIB_NAME)
        assertTrue(WhisperNative.isLoaded())
        assertTrue(WhisperNative.nativeVersion().isNotBlank())
        assertTrue(WhisperNative.nativeLanguageCount() > 0)
        assertNotNull(WhisperNative.nativeLanguageCode(0))
    }
}
