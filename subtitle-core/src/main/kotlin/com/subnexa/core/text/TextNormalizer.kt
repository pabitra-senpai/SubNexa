package com.subnexa.core.text

private val HTML_TAG = Regex("<[^>]+>")
private val ASS_TAG = Regex("\\{[^}]*\\}")
private val ASS_TAGS = listOf(
    "{\\i1}" to "<i>", "{\\i0}" to "</i>",
    "{\\b1}" to "<b>", "{\\b0}" to "</b>",
    "{\\u1}" to "<u>", "{\\u0}" to "</u>"
)
private val CONTROL_CHARS = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]")
private val ZERO_WIDTH = Regex("[\\u200B-\\u200D\\uFEFF]")
private val MULTI_SPACE = Regex(" +")

/**
 * Normalizes line endings, invisible characters and whitespace while preserving
 * basic inline formatting for lossless storage and export. ASS style overrides
 * for italic/bold/underline are mapped to their HTML equivalents; other ASS
 * override blocks are dropped because they cannot be represented in plain cues.
 */
fun sanitizeText(input: String): String {
    var text = input
    ASS_TAGS.forEach { (from, to) -> text = text.replace(from, to, ignoreCase = true) }
    return text
        .replace(ASS_TAG, "")
        .replace(ZERO_WIDTH, "")
        .replace(CONTROL_CHARS, "")
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace("{\\N}", "\n")
        .replace("\\N", "\n")
        .replace("\\n", "\n")
        .replace("\\h", " ")
        .lines()
        .joinToString("\n") { line -> line.replace(MULTI_SPACE, " ").trim() }
        .trim('\n')
}

/**
 * Plain text for display and quality checks only. Stored cues keep their basic
 * inline markup so export does not silently lose italic/bold/underline.
 */
fun normalizeText(input: String): String = sanitizeText(input)
    .replace(HTML_TAG, "")
    .lines()
    .joinToString("\n") { it.trim() }
    .trim('\n')

/** True when the text contains CJK characters (word-boundary splitting is unsafe). */
fun isCjk(text: String): Boolean = text.any { codePoint ->
    val cp = codePoint.code
    cp in 0x3040..0x30FF || cp in 0x3400..0x4DBF || cp in 0x4E00..0x9FFF ||
        cp in 0xAC00..0xD7AF || cp in 0xF900..0xFAFF
}

/** True when the text uses space-delimited words. */
fun usesSpaces(text: String): Boolean = text.any { it == ' ' }
