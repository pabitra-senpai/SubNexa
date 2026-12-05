package com.subnexa.core.audio

/** One overlapping processing window over a decoded PCM file. */
data class AudioWindow(
    val startSample: Long,
    val endSample: Long,
    val startMs: Long,
    val overlapMs: Long
)

/** Cues produced by one window, still relative to that window's start. */
data class WindowCues(val windowStartMs: Long, val overlapMs: Long, val cues: List<com.subnexa.core.model.Cue>)

/** Splits long audio into ~10 minute windows with 5 second overlap (C5). */
object Windowing {
    /** Computes windows over [totalSamples] at [sampleRate]. */
    fun computeWindows(
        totalSamples: Long,
        sampleRate: Int,
        windowSeconds: Int = 600,
        overlapSeconds: Int = 5
    ): List<AudioWindow> {
        require(sampleRate > 0 && windowSeconds > overlapSeconds) { "Invalid window configuration" }
        if (totalSamples <= 0) return emptyList()
        val windowSamples = windowSeconds.toLong() * sampleRate
        val stepSamples = (windowSeconds - overlapSeconds).toLong() * sampleRate
        val windows = mutableListOf<AudioWindow>()
        var start = 0L
        while (start < totalSamples) {
            val end = minOf(start + windowSamples, totalSamples)
            windows.add(
                AudioWindow(
                    startSample = start,
                    endSample = end,
                    startMs = start * 1000 / sampleRate,
                    overlapMs = overlapSeconds * 1000L
                )
            )
            if (end == totalSamples) break
            start += stepSamples
        }
        return windows
    }

    /**
     * Shifts window-relative cues to absolute time and drops duplicates in the
     * overlap by cutting at its midpoint. Previous-window cues win the overlap.
     */
    fun merge(groups: List<WindowCues>): List<com.subnexa.core.model.Cue> {
        val result = mutableListOf<com.subnexa.core.model.Cue>()
        groups.forEachIndexed { index, group ->
            // The first window has no predecessor, so none of its cues are
            // duplicates. Only later windows lose cues inside the overlap.
            val cutoff = if (index == 0) Long.MIN_VALUE
            else group.windowStartMs + group.overlapMs / 2
            group.cues.forEach { cue ->
                val start = cue.startMs + group.windowStartMs
                val end = cue.endMs + group.windowStartMs
                if (start < cutoff) return@forEach
                result.add(cue.copy(startMs = start, endMs = maxOf(end, start + 1)))
            }
        }
        return result.sortedBy { it.startMs }.mapIndexed { index, cue -> cue.copy(position = index) }
    }
}
