package com.subnexa.core.model

/**
 * One subtitle cue. Times are milliseconds; [startMs] is always strictly less
 * than [endMs] after [com.subnexa.core.text.Normalizer.normalize].
 */
data class Cue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val position: Int = 0
) {
    /** Duration in milliseconds. */
    val durationMs: Long get() = endMs - startMs

    /** Number of visible lines in the cue text. */
    val lineCount: Int get() = text.lineSequence().count()
}

/** Serialized style values exported with a project. */
data class StyleSnapshot(
    val fontFamily: String = "system",
    val fontSizeSp: Int = 24,
    val colorArgb: Long = 0xFFE8EAFF,
    val outlineDp: Int = 2,
    val backgroundBox: Boolean = false,
    val position: String = "BOTTOM",
    val alignment: String = "CENTER"
)

/** A complete subtitle document, independent of any container format. */
data class SubtitleDocument(
    val cues: List<Cue>,
    val style: StyleSnapshot? = null,
    val language: String? = null,
    val sourceType: String = "MANUAL"
)

/** Parse diagnostics that are shown to the user but never block import. */
data class ParseWarning(val line: Int, val message: String)

/** Result of parsing a subtitle file. */
data class ParseResult(
    val cues: List<Cue>,
    val warnings: List<ParseWarning> = emptyList(),
    val style: StyleSnapshot? = null
)
