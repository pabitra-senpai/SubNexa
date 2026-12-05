package com.subnexa.core.quality

import com.subnexa.core.model.Cue
import com.subnexa.core.segment.SegmentationOptions
import com.subnexa.core.segment.Segmenter
import com.subnexa.core.text.Normalizer
import com.subnexa.core.text.normalizeText

/** Kinds of inline warnings shown in the editor. */
enum class IssueType {
    EMPTY, OVERLAP, TOO_SHORT, TOO_LONG, TOO_MANY_LINES, LONG_LINE, READING_SPEED
}

/** A warning attached to one cue (zero-based position). */
data class QualityIssue(
    val position: Int,
    val type: IssueType,
    val detail: String
)

/** Result of the "Fix safe issues" action. */
data class FixResult(
    val cues: List<Cue>,
    val fixed: List<IssueType>
)

/** Non-destructive checks; nothing here modifies cues. */
object QualityChecker {
    /** Returns every issue found in [cues], ordered by cue position. */
    fun check(cues: List<Cue>, maxCharsPerLine: Int = 42): List<QualityIssue> {
        val issues = mutableListOf<QualityIssue>()
        cues.forEachIndexed { index, cue ->
            val visible = normalizeText(cue.text)
            if (visible.isBlank()) issues.add(QualityIssue(index, IssueType.EMPTY, "Empty cue"))
            val chars = visible.count { !it.isWhitespace() }
            val seconds = cue.durationMs / 1_000.0
            if (seconds > 0 && chars / seconds > 20.0) {
                issues.add(QualityIssue(index, IssueType.READING_SPEED, "Reading speed over 20 characters per second"))
            }
            visible.lines().forEach { line ->
                if (line.length > maxCharsPerLine) {
                    issues.add(QualityIssue(index, IssueType.LONG_LINE, "Line longer than $maxCharsPerLine characters"))
                }
            }
            if (cue.lineCount > 2) {
                issues.add(QualityIssue(index, IssueType.TOO_MANY_LINES, "More than two lines"))
            }
            if (cue.durationMs in 1..999) {
                issues.add(QualityIssue(index, IssueType.TOO_SHORT, "Duration under one second"))
            }
            if (cue.durationMs > 7_000) {
                issues.add(QualityIssue(index, IssueType.TOO_LONG, "Duration over seven seconds"))
            }
            if (index > 0 && cue.startMs < cues[index - 1].endMs) {
                issues.add(QualityIssue(index, IssueType.OVERLAP, "Cue overlaps the previous one"))
            }
        }
        return issues
    }

    /**
     * Applies only fixes that cannot lose meaning: remove empties, resolve
     * overlaps, merge sub-second cues. Text rewrapping is left to [Segmenter].
     */
    fun fixSafeIssues(cues: List<Cue>, options: SegmentationOptions = SegmentationOptions()): FixResult {
        val normalized = Normalizer.normalize(cues)
        val fixed = mutableListOf<IssueType>()
        if (normalized.removedEmpty > 0) fixed.add(IssueType.EMPTY)
        if (normalized.resolvedOverlaps > 0) fixed.add(IssueType.OVERLAP)
        if (normalized.clampedPastVideo > 0) fixed.add(IssueType.TOO_LONG)

        val merged = Segmenter.segment(normalized.cues, options)
        if (merged.size != normalized.cues.size) fixed.add(IssueType.TOO_SHORT)
        return FixResult(merged, fixed.distinct())
    }
}
