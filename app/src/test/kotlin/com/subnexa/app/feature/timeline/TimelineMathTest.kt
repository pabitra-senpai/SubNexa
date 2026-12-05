package com.subnexa.app.feature.timeline

import com.subnexa.core.model.Cue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimelineMathTest {
    private val cues = listOf(
        Cue(0, 1_000, "A"),
        Cue(2_000, 4_000, "B"),
        Cue(5_000, 8_000, "C")
    )

    @Test
    fun `binary search finds active cue and gap fallback`() {
        assertEquals(0, TimelineMath.findActiveCueIndex(cues, 500))
        assertEquals(1, TimelineMath.findActiveCueIndex(cues, 2_500))
        assertEquals(2, TimelineMath.findActiveCueIndex(cues, 7_000))
        assertEquals(1, TimelineMath.findActiveCueIndex(cues, 4_500))
        assertNull(TimelineMath.findActiveCueIndex(emptyList(), 100))
        assertNull(TimelineMath.findActiveCueIndex(cues, -1))
    }

    @Test
    fun `coordinate conversion round trips`() {
        val x = TimelineMath.timeToX(3_000, 1_000, 10f)
        assertEquals(3_000L, TimelineMath.xToTime(x, 1_000, 10f))
    }

    @Test
    fun `hit test respects row bounds`() {
        assertEquals(1, TimelineMath.hitTestBlock(cues, 3_000, 5f, 0f, 40f))
        assertNull(TimelineMath.hitTestBlock(cues, 3_000, 80f, 0f, 40f))
        assertNull(TimelineMath.hitTestBlock(cues, 1_500, 5f, 0f, 40f))
    }

    @Test
    fun `snapping prefers targets then grid and can be disabled`() {
        assertEquals(2_000L, TimelineMath.snapTime(2_120, listOf(0, 2_000, 5_000)))
        assertEquals(1_200L, TimelineMath.snapTime(1_240, listOf(0, 5_000), gridMs = 100))
        assertEquals(1_237L, TimelineMath.snapTime(1_237, listOf(1_200), enabled = false))
    }

    @Test
    fun `edge hit test uses 48dp handles`() {
        assertEquals(TimelineMath.Edge.START, TimelineMath.hitTestEdge(100f, 90f, 300f, 48f))
        assertEquals(TimelineMath.Edge.END, TimelineMath.hitTestEdge(290f, 90f, 300f, 48f))
        assertNull(TimelineMath.hitTestEdge(190f, 90f, 300f, 48f))
    }

    @Test
    fun `clamp move prevents overlap`() {
        val (start, end) = TimelineMath.clampMove(2_000, 4_000, 50_000, 1_000, 5_000, 60_000)
        assertEquals(3_000L, start)
        assertEquals(5_000L, end)
    }
}
