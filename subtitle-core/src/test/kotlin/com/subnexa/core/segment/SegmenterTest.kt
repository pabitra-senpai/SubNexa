package com.subnexa.core.segment

import com.subnexa.core.model.Cue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmenterTest {
    private val options = SegmentationOptions(maxLineChars = 42, maxLines = 2, maxDurationMs = 7_000, minDurationMs = 1_000)

    @Test
    fun `english long cue splits at sentence boundaries`() {
        val text = "This is the first sentence. This is the second sentence. And this is the third sentence."
        val result = Segmenter.segment(listOf(Cue(0, 9_000, text)), options)
        assertTrue(result.size >= 2)
        result.forEach {
            assertTrue(it.durationMs <= options.maxDurationMs)
            assertTrue(it.lineCount <= 2)
            assertTrue(it.text.length <= 84)
        }
        assertTrue(result.first().text.startsWith("This is the first sentence"))
    }

    @Test
    fun `bengali sample keeps words`() {
        val text = "আমি আজ বইটি পড়েছি। এটি খুব আকর্ষণীয় ছিল।"
        val result = Segmenter.segment(listOf(Cue(0, 6_000, text)), options)
        assertTrue(result.isNotEmpty())
        assertTrue(result.all { it.text.isNotBlank() })
    }

    @Test
    fun `cjk sample splits on character boundaries`() {
        val text = "你好世界这是一个很长的字幕需要被正确地分割以便阅读".repeat(5)
        val result = Segmenter.segment(listOf(Cue(0, 10_000, text)), options)
        assertTrue(result.size > 1)
        result.forEach { assertTrue(it.text.length <= 84) }
    }

    @Test
    fun `tiny cues are merged and gaps enforced`() {
        val input = listOf(
            Cue(0, 200, "Hi"),
            Cue(280, 320, "There"),
            Cue(2_000, 9_000, "A longer cue that should remain on its own")
        )
        val result = Segmenter.segment(input, options)
        assertTrue(result.all { it.durationMs >= options.minDurationMs || result.size == 1 })
        result.forEachIndexed { index, cue ->
            if (index > 0) assertTrue(cue.startMs >= result[index - 1].endMs)
        }
    }

    @Test
    fun `wrap lines respects limits`() {
        val wrapped = Segmenter.wrapLines("one two three four five six seven eight", 12, 2)
        assertTrue(wrapped.lines().size <= 2)
        assertTrue(wrapped.lines().all { it.length <= 12 })
    }
}
