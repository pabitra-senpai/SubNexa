package com.subnexa.core.audio

import com.subnexa.core.model.Cue
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPipelineTest {
    @Test
    fun `identity resampling keeps samples`() {
        val input = ShortArray(100) { (it * 100).toShort() }
        val output = Resampler.resample(input, 16_000, 16_000)
        assertEquals(input.size, output.size)
        assertEquals(input[50] / 32768f, output[50], 1e-5f)
    }

    @Test
    fun `upsampling doubles the sample count`() {
        val input = ShortArray(1_000) { it.toShort() }
        val output = Resampler.resample(input, 8_000, 16_000)
        assertEquals(2_000, output.size)
    }

    @Test
    fun `tone stays at the same frequency after resampling`() {
        val rate = 8_000
        val input = ShortArray(rate) { (sin(2 * PI * 440 * it / rate) * 20000).toInt().toShort() }
        val output = Resampler.resample(input, rate, 16_000)
        val crossings = (1 until output.size).count { output[it - 1] < 0 && output[it] >= 0 }
        assertTrue(crossings in 430..450)
    }

    @Test
    fun `downmix averages channels`() {
        val stereo = shortArrayOf(1000, -1000, 2000, 0)
        val mono = Resampler.downmix(stereo, 2)
        assertEquals(2, mono.size)
        assertEquals(0, mono[0].toInt())
        assertEquals(1000, mono[1].toInt())
    }

    @Test
    fun `windows cover long audio with five second overlap`() {
        val sampleRate = 16_000
        val windows = Windowing.computeWindows(1_000L * sampleRate * 30, sampleRate)
        assertTrue(windows.size > 1)
        assertEquals(0L, windows.first().startSample)
        assertEquals(0L, windows.first().startMs)
        assertEquals(5_000L, windows.first().overlapMs)
        val step = (windows[1].startSample - windows[0].startSample) / sampleRate
        assertEquals(595L, step)
        assertTrue(windows.last().endSample == 1_000L * sampleRate * 30)
    }

    @Test
    fun `merge offsets times and deduplicates overlap`() {
        val groups = listOf(
            WindowCues(0, 5_000, listOf(Cue(0, 2_000, "first"))),
            WindowCues(595_000, 5_000, listOf(Cue(0, 2_000, "duplicate"), Cue(6_000, 8_000, "second")))
        )
        val merged = Windowing.merge(groups)
        assertEquals(2, merged.size)
        assertEquals("first", merged[0].text)
        assertEquals(601_000L, merged[1].startMs)
    }
}
