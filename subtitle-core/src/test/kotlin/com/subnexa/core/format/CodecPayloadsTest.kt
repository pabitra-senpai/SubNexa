package com.subnexa.core.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CodecPayloadsTest {
    @Test
    fun `webvtt payload with inline timing`() {
        val bytes = "00:00:01.000 --> 00:00:03.500\n<i>Hello</i>".toByteArray()
        val sample = CodecPayloads.parseWebVtt(bytes)
        assertEquals(1_000L, sample.startMs)
        assertEquals(3_500L, sample.endMs)
        // Inline markup is preserved for lossless storage/export.
        assertEquals("<i>Hello</i>", sample.text)
    }

    @Test
    fun `webvtt mp4 length prefixed payload`() {
        val id = "c1".toByteArray()
        val settings = "".toByteArray()
        val body = "Second cue".toByteArray()
        val bytes = ByteArray(2 + id.size + 2 + settings.size + body.size)
        bytes[0] = (id.size shr 8).toByte(); bytes[1] = id.size.toByte()
        id.copyInto(bytes, 2)
        val settingsOffset = 2 + id.size
        bytes[settingsOffset] = 0; bytes[settingsOffset + 1] = 0
        body.copyInto(bytes, settingsOffset + 2)
        val sample = CodecPayloads.parseWebVtt(bytes)
        assertEquals("Second cue", sample.text)
        assertNull(sample.durationMs)
    }

    @Test
    fun `tx3g skips style atoms and reads text`() {
        // total length includes the 2-byte header itself:
        // 2 + (style atom 2+4) + (text atom 2+5) = 15
        val bytes = byteArrayOf(
            0, 15,
            2, 4, 0, 1, 0, 2,
            1, 5, 'H'.code.toByte(), 'i'.code.toByte(), 0, '!'.code.toByte(), ' '.code.toByte()
        )
        val sample = CodecPayloads.parseTx3g(bytes)
        assertEquals("Hi!", sample.text.trim())
    }

    @Test
    fun `subrip and ass payloads carry their own timing`() {
        val srt = CodecPayloads.parseSubrip("00:00:02,000 --> 00:00:04,000\nText".toByteArray())
        assertEquals(2_000L, srt.startMs)
        assertEquals("Text", srt.text)
        val ass = CodecPayloads.parseAss(
            "Dialogue: 0,0:00:01.20,0:00:02.50,Default,,0,0,0,,Hello\\Nworld".toByteArray()
        )
        assertEquals(1_200L, ass.startMs)
        assertEquals("Hello\nworld", ass.text)
    }
}
