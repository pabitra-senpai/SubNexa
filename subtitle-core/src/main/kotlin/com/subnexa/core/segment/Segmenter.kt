package com.subnexa.core.segment

import com.subnexa.core.model.Cue
import com.subnexa.core.text.isCjk
import com.subnexa.core.text.normalizeText
import com.subnexa.core.text.usesSpaces

/** Limits applied to generated and imported cues (F4). */
data class SegmentationOptions(
    val maxLineChars: Int = 42,
    val maxLines: Int = 2,
    val maxDurationMs: Long = 7_000L,
    val minDurationMs: Long = 1_000L,
    val minGapMs: Long = 80L
)

/** Post-processing for Whisper output and for imported long cues. */
object Segmenter {
    /** Returns cues with at most [maxLines] lines, sensible durations and no overlaps. */
    fun segment(cues: List<Cue>, options: SegmentationOptions = SegmentationOptions()): List<Cue> {
        val expanded = mutableListOf<Cue>()
        var cursor = 0L
        cues.filter { it.text.isNotBlank() }.forEach { cue ->
            val start = maxOf(cursor, cue.startMs)
            val chunks = splitText(normalizeText(cue.text), options)
            val weights = chunks.map { it.length.coerceAtLeast(1) }
            val total = weights.sum().toDouble()
            var chunkStart = start
            chunks.forEachIndexed { index, chunk ->
                val duration = if (chunks.size == 1) {
                    cue.durationMs.coerceIn(options.minDurationMs, options.maxDurationMs)
                } else {
                    (cue.durationMs * weights[index] / total)
                        .toLong()
                        .coerceIn(options.minDurationMs, options.maxDurationMs)
                }
                val lines = wrapLines(chunk, options.maxLineChars, options.maxLines)
                expanded.add(Cue(chunkStart, chunkStart + duration, lines, expanded.size))
                chunkStart += duration + options.minGapMs
            }
            cursor = chunkStart
        }
        return mergeTiny(expanded, options)
    }

    /** Merges cues shorter than the minimum into their predecessor when safe. */
    private fun mergeTiny(cues: List<Cue>, options: SegmentationOptions): List<Cue> {
        val result = mutableListOf<Cue>()
        cues.forEach { cue ->
            val previous = result.lastOrNull()
            if (previous != null && cue.durationMs < options.minDurationMs &&
                previous.durationMs + options.minGapMs + cue.durationMs <= options.maxDurationMs
            ) {
                result[result.lastIndex] = previous.copy(
                    endMs = cue.endMs,
                    text = listOf(previous.text, cue.text).joinToString("\n")
                )
            } else {
                result.add(cue)
            }
        }
        return result.mapIndexed { index, cue -> cue.copy(position = index) }
    }

    /** Splits text into sentence-aware chunks that fit the line budget. */
    internal fun splitText(text: String, options: SegmentationOptions): List<String> {
        // Reserve one character per line separator; otherwise wrapping a CJK
        // chunk produces maxLineChars*maxLines+1 characters and breaks the budget.
        val budget = (options.maxLineChars * options.maxLines - (options.maxLines - 1)).coerceAtLeast(1)
        if (text.length <= budget) return listOf(text)

        val sentences = Regex("(?<=[.!?।။…])\\s+|(?<=[।။])\\s*")
            .split(text)
            .filter { it.isNotBlank() }
        val chunks = mutableListOf<String>()
        sentences.forEach { sentence ->
            if (sentence.length <= budget) {
                chunks.add(sentence)
                return@forEach
            }
            var rest = sentence
            while (rest.length > budget) {
                val cut = findCut(rest, budget)
                chunks.add(rest.substring(0, cut).trim())
                rest = rest.substring(cut).trimStart()
            }
            if (rest.isNotBlank()) chunks.add(rest)
        }
        return chunks.ifEmpty { listOf(text) }
    }

    /** Finds a natural cut point; prefers spaces, falls back to characters for CJK. */
    private fun findCut(text: String, budget: Int): Int {
        val window = text.take(budget)
        val sentenceEnd = window.indexOfLast { it == '.' || it == '!' || it == '?' || it == '।' || it == '।' }
        if (sentenceEnd > budget / 2) return sentenceEnd + 1
        if (usesSpaces(text) && !isCjk(text)) {
            val space = window.lastIndexOf(' ')
            if (space > budget / 2) return space
        }
        return budget
    }

    /** Wraps text into at most [maxLines] lines, never exceeding [maxChars]. */
    internal fun wrapLines(text: String, maxChars: Int, maxLines: Int): String {
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return text
        if (!usesSpaces(text) || isCjk(text)) {
            return text.chunked(maxChars).take(maxLines).joinToString("\n")
        }
        val lines = mutableListOf<String>()
        var current = ""
        words.forEach { word ->
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (candidate.length <= maxChars) {
                current = candidate
            } else {
                if (current.isNotEmpty()) lines.add(current)
                current = word.take(maxChars)
            }
        }
        if (current.isNotEmpty()) lines.add(current)
        return lines.take(maxLines).joinToString("\n")
    }
}
