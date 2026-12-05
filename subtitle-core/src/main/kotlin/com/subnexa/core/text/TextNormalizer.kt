package com.subnexa.core.text

private val HTML_TAG = Regex("<[^>]+>")
private val ASS_TAG = Regex("\\{[^}]*\\}")
private val CONTROL_CHARS = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]")
private val ZERO_WIDTH = Regex("[\\u200B-\\u200D\\uFEFF]")
private val MULTI_SPACE = Regex(" +")

/**
 * Removes markup and invisible characters while keeping meaningful line breaks.
 * Used by every parser so exported text is plain and WYSIWYG in the app.
 */
fun normalizeText(input: String): String = input
    .replace(ASS_TAG, "")
    .replace(HTML_TAG, "")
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

/** True when the text contains CJK characters (word-boundary splitting is unsafe). */
fun isCjk(text: String): Boolean = text.any { codePoint ->
    val cp = codePoint.code
    cp in 0x3040..0x30FF || cp in 0x3400..0x4DBF || cp in 0x4E00..0x9FFF ||
        cp in 0xAC00..0xD7AF || cp in 0xF900..0xFAFF
}

/** True when the text uses space-delimited words. */
fun usesSpaces(text: String): Boolean = text.any { it == ' ' }
