package com.subnexa.core.text

import com.subnexa.core.model.Cue

/** Result of normalizing a cue list, including counts for the notice shown to the user. */
data class NormalizedCues(
    val cues: List<Cue>,
    val removedEmpty: Int = 0,
    val clampedPastVideo: Int = 0,
    val resolvedOverlaps: Int = 0
)

/** All timing invariants are enforced here, never in the UI layer. */
object Normalizer {
    /** Sorts cues, removes empty ones, clamps against [videoDurationMs] and resolves overlaps. */
    fun normalize(cues: List<Cue>, videoDurationMs: Long? = null): NormalizedCues {
        var removed = 0
        var clamped = 0
        var overlaps = 0
        val sorted = cues.sortedWith(compareBy<Cue> { it.startMs }.thenBy { it.endMs })
        val result = mutableListOf<Cue>()

        for ((index, cue) in sorted.withIndex()) {
            if (cue.text.isBlank()) {
                removed++
                continue
            }
            var start = cue.startMs.coerceAtLeast(0)
            var end = cue.endMs
            if (end <= start) end = start + 1_000L
            if (videoDurationMs != null && end > videoDurationMs) {
                end = videoDurationMs
                clamped++
            }
            if (end <= start) {
                removed++
                continue
            }
            if (result.isNotEmpty()) {
                val previous = result.last()
                if (start < previous.endMs) {
                    start = previous.endMs
                    overlaps++
                }
                if (end <= start) end = start + 1L
            }
            result.add(cue.copy(startMs = start, endMs = end, position = index))
        }
        return NormalizedCues(result, removed, clamped, overlaps)
    }

    /** Adds a millisecond offset to every cue, clamping start at zero. */
    fun shift(cues: List<Cue>, offsetMs: Long): List<Cue> = cues.map { cue ->
        val start = (cue.startMs + offsetMs).coerceAtLeast(0)
        val duration = cue.durationMs
        cue.copy(startMs = start, endMs = start + duration)
    }

    /** Scales all times around zero; minimum duration is one millisecond. */
    fun scale(cues: List<Cue>, factor: Double): List<Cue> = cues.map { cue ->
        val start = (cue.startMs * factor).toLong().coerceAtLeast(0)
        val end = maxOf(start + 1, (cue.endMs * factor).toLong())
        cue.copy(startMs = start, endMs = end)
    }

    /** Clamps every cue to the video duration, dropping cues that start past it. */
    fun clampToVideo(cues: List<Cue>, durationMs: Long): List<Cue> = cues.mapNotNull { cue ->
        if (cue.startMs >= durationMs) null
        else cue.copy(endMs = minOf(cue.endMs, durationMs))
    }
}
