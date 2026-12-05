package com.subnexa.core.format

import com.subnexa.core.model.SubtitleDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleFormatTest {
    private val cues = listOf(
        com.subnexa.core.model.Cue(1_200, 4_500, "Hello <i>world</i>\nsecond line"),
        com.subnexa.core.model.Cue(5_000, 8_000, "Another cue")
    )

    @Test
    fun `srt parses indexes multiline text and html`() {
        val input = """
            1
            00:00:01,200 --> 00:00:04,500
            Hello <i>world</i>
            second line

            2
            00:00:05,000 --> 00:00:08,000
            Another cue
        """.trimIndent()
        val result = SubtitleParser.parse(input, SubtitleFormat.SRT)
        assertEquals(2, result.cues.size)
        // Basic inline markup is preserved for lossless storage/export.
        assertEquals("Hello <i>world</i>\nsecond line", result.cues[0].text)
        assertEquals(1_200L, result.cues[0].startMs)
        assertEquals(4_500L, result.cues[0].endMs)
    }

    @Test
    fun `srt tolerates bom crlf missing index and malformed times`() {
        val input = "\uFEFF00:00:01,000 --> 00:00:02,000\r\nGood\r\n\r\n" +
            "not a time\r\n\r\n99\r\n00:99:xx,000 --> bad\r\nBroken\r\n\r\n" +
            "00:00:03,000 --> 00:00:04,000\r\nFine\r\n"
        val result = SubtitleParser.parse(input, SubtitleFormat.SRT)
        assertEquals(2, result.cues.size)
        assertEquals("Good", result.cues[0].text)
        assertEquals("Fine", result.cues[1].text)
        assertTrue(result.warnings.isNotEmpty())
    }

    @Test
    fun `srt round trip`() {
        val text = SubtitleWriter.write(SubtitleDocument(cues), SubtitleFormat.SRT)
        val parsed = SubtitleParser.parse(text, SubtitleFormat.SRT)
        assertEquals(cues.map { it.text }, parsed.cues.map { it.text })
        assertEquals(cues.map { it.startMs }, parsed.cues.map { it.startMs })
    }

    @Test
    fun `vtt parses settings and ignores notes`() {
        val input = """
            WEBVTT

            NOTE this is ignored

            00:00:01.200 --> 00:00:04.500 align:start position:10%
            Hello world

            00:00:05.000 --> 00:00:08.000
            Another cue
        """.trimIndent()
        val result = SubtitleParser.parse(input, SubtitleFormat.VTT)
        assertEquals(2, result.cues.size)
        assertEquals("Hello world", result.cues[0].text)
    }

    @Test
    fun `ass parses override tags and N newline`() {
        val input = """
            [Script Info]
            Script Type: v4.00+

            [V4+ Styles]
            Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
            Style: Default,Inter,28,&H00FFFFFF&,&H000000FF&,&H00000000&,&H80000000&,0,0,0,0,100,100,0,0,1,2,0,2,10,10,10,1

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.20,0:00:04.50,Default,,0,0,0,,{\i1}Hello{\i0}\Nworld
            Dialogue: 0,0:00:05.00,0:00:08.00,Default,,0,0,0,,Another, with comma
        """.trimIndent()
        val result = SubtitleParser.parse(input, SubtitleFormat.ASS)
        assertEquals(2, result.cues.size)
        // ASS italic overrides map to <i> for lossless storage/export.
        assertEquals("<i>Hello</i>\nworld", result.cues[0].text)
        assertEquals("Another, with comma", result.cues[1].text)
        assertEquals(1_200L, result.cues[0].startMs)
        assertTrue(result.style != null)
    }

    @Test
    fun `ass round trip`() {
        val text = SubtitleWriter.write(SubtitleDocument(cues), SubtitleFormat.ASS)
        val parsed = SubtitleParser.parse(text, SubtitleFormat.ASS)
        assertEquals(cues.map { it.text }, parsed.cues.map { it.text })
    }

    @Test
    fun `txt auto spaces cues`() {
        val result = SubtitleParser.parse("One\n\nTwo\nThree", SubtitleFormat.TXT)
        assertEquals(3, result.cues.size)
        assertEquals(0L, result.cues[0].startMs)
        assertEquals(2_100L, result.cues[1].startMs)
    }

    @Test
    fun `json project round trip`() {
        val document = SubtitleDocument(cues, language = "en", sourceType = "WHISPER")
        val text = SubtitleWriter.write(document, SubtitleFormat.JSON)
        val parsed = SubtitleParser.parseProjectJson(text)
        assertEquals(cues.map { it.text }, parsed.cues.map { it.text })
        assertEquals("en", parsed.language)
        assertEquals("WHISPER", parsed.sourceType)
    }

    @Test
    fun `bom option and crlf`() {
        val text = SubtitleWriter.write(SubtitleDocument(cues), SubtitleFormat.SRT, WriteOptions(bom = true, crlf = true))
        assertTrue(text.startsWith("\uFEFF"))
        assertTrue(text.contains("\r\n"))
    }
}
