package com.subnexa.core.text

import com.subnexa.core.model.Cue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NormalizerTest {
    @Test
    fun `normalize sorts resolves overlaps and removes empty cues`() {
        val input = listOf(
            Cue(5_000, 7_000, "Third"),
            Cue(0, 2_000, "First"),
            Cue(1_500, 3_000, "Overlapping"),
            Cue(3_000, 3_100, "   ")
        )
        val result = Normalizer.normalize(input)
        assertEquals(listOf("First", "Overlapping", "Third"), result.cues.map { it.text })
        assertTrue(result.cues[1].startMs >= result.cues[0].endMs)
        assertEquals(1, result.removedEmpty)
        assertEquals(1, result.resolvedOverlaps)
    }

    @Test
    fun `normalize clamps to video duration`() {
        val result = Normalizer.normalize(
            listOf(Cue(9_000, 20_000, "Long"), Cue(21_000, 22_000, "Past end")),
            videoDurationMs = 10_000
        )
        assertEquals(listOf("Long"), result.cues.map { it.text })
        assertEquals(10_000L, result.cues[0].endMs)
        assertEquals(2, result.clampedPastVideo)
    }

    @Test
    fun `shift preserves durations and scale multiplies times`() {
        val cues = listOf(Cue(1_000, 3_000, "A"))
        assertEquals(2_000L, Normalizer.shift(cues, 1_000)[0].startMs)
        assertEquals(2_000L, Normalizer.shift(cues, 1_000)[0].durationMs)
        assertEquals(2_000L, Normalizer.scale(cues, 2.0)[0].startMs)
    }

    @Test
    fun `encoding detects bom utf16 and falls back`() {
        val utf8 = decodeSubtitleBytes("Hello".toByteArray())
        assertEquals(TextEncoding.UTF_8, utf8.encoding)
        val bom = decodeSubtitleBytes(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Hi".toByteArray())
        assertEquals(TextEncoding.UTF_8_BOM, bom.encoding)
        val utf16 = decodeSubtitleBytes(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Hi".toByteArray(Charsets.UTF_16LE))
        assertEquals(TextEncoding.UTF_16LE, utf16.encoding)
        val windows = decodeSubtitleBytes(byteArrayOf(0xE9.toByte(), 0x20.toByte()))
        assertEquals(TextEncoding.WINDOWS_1252, windows.encoding)
    }

    @Test
    fun `normalize text strips markup and keeps line breaks`() {
        assertEquals("Hello world\nsecond", normalizeText("{\\i1}Hello  <b>world</b>{\\i0}\\Nsecond"))
        assertTrue(isCjk("こんにちは世界"))
        assertTrue(usesSpaces("one two"))
    }
}
