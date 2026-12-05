package com.subnexa.app.feature.timeline

import com.subnexa.core.model.Cue
import kotlin.math.roundToLong

/** Pure geometry helpers for the timeline; unit-tested without Android. */
object TimelineMath {
    /** Index of the cue covering [positionMs], or the previous cue in a gap; null before the first cue. */
    fun findActiveCueIndex(cues: List<Cue>, positionMs: Long): Int? {
        if (cues.isEmpty()) return null
        var low = 0
        var high = cues.size - 1
        var candidate = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (cues[mid].startMs <= positionMs) {
                candidate = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        if (candidate < 0) return null
        if (positionMs < cues[candidate].endMs) return candidate
        return candidate
    }

    /** Converts a time to a canvas x offset inside the visible range. */
    fun timeToX(timeMs: Long, viewportStartMs: Long, pxPerSecond: Float): Float =
        (timeMs - viewportStartMs) / 1000f * pxPerSecond

    /** Converts a canvas x offset back to an absolute time. */
    fun xToTime(x: Float, viewportStartMs: Long, pxPerSecond: Float): Long =
        viewportStartMs + (x / pxPerSecond * 1000f).roundToLong()

    /** Returns the cue under a point in the subtitle row, or null. */
    fun hitTestBlock(
        cues: List<Cue>,
        timeMs: Long,
        y: Float,
        rowTop: Float,
        rowHeight: Float
    ): Int? {
        if (y !in rowTop..(rowTop + rowHeight)) return null
        return cues.indexOfFirst { timeMs in it.startMs..it.endMs }.takeIf { it >= 0 }
    }

    /** Clamps a drag result against neighbours so blocks never overlap. */
    fun clampMove(
        startMs: Long,
        endMs: Long,
        deltaMs: Long,
        previousEnd: Long,
        nextStart: Long?,
        durationMs: Long
    ): Pair<Long, Long> {
        val duration = endMs - startMs
        var newStart = (startMs + deltaMs).coerceAtLeast(0)
        if (durationMs > 0) newStart = minOf(newStart, maxOf(0, durationMs - duration))
        newStart = maxOf(newStart, previousEnd)
        if (nextStart != null) newStart = minOf(newStart, nextStart - duration)
        return newStart to newStart + duration
    }
}
