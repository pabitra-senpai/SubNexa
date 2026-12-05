package com.subnexa.core.format

import com.subnexa.core.model.Cue
import com.subnexa.core.model.ParseResult
import com.subnexa.core.model.ParseWarning
import com.subnexa.core.model.StyleSnapshot
import com.subnexa.core.model.SubtitleDocument
import com.subnexa.core.text.normalizeText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Options that affect import when the source has no timing information. */
data class ParseOptions(
    val autoSpacingMs: Long = 2_000L,
    val gapMs: Long = 100L,
    val videoDurationMs: Long? = null
)

/** Portable DTO for whole-project JSON import/export. */
@Serializable
data class ProjectJson(
    val version: Int = 1,
    val language: String? = null,
    val sourceType: String = "MANUAL",
    val style: StyleJson? = null,
    val cues: List<CueJson> = emptyList()
)

/** Serializable cue payload. */
@Serializable
data class CueJson(val startMs: Long, val endMs: Long, val text: String, val position: Int = 0)

/** Serializable style payload. */
@Serializable
data class StyleJson(
    val fontFamily: String = "system",
    val fontSizeSp: Int = 24,
    val colorArgb: Long = 0xFFE8EAFF,
    val outlineDp: Int = 2,
    val backgroundBox: Boolean = false,
    val position: String = "BOTTOM",
    val alignment: String = "CENTER"
)

private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

/** Parses all supported subtitle formats into plain cues. */
object SubtitleParser {
    /** Parses [text] according to [format]; BOM, CRLF and malformed lines are tolerated. */
    fun parse(text: String, format: SubtitleFormat, options: ParseOptions = ParseOptions()): ParseResult {
        val clean = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        return when (format) {
            SubtitleFormat.SRT -> parseSubRip(clean)
            SubtitleFormat.VTT -> parseWebVtt(clean)
            SubtitleFormat.ASS -> parseAss(clean)
            SubtitleFormat.TXT -> fromLines(clean, options)
            SubtitleFormat.JSON -> parseJson(clean)
        }
    }

    private fun parseSubRip(text: String): ParseResult {
        val cues = mutableListOf<Cue>()
        val warnings = mutableListOf<ParseWarning>()
        var lineNumber = 0
        text.split("\n").forEach { line ->
            lineNumber++
            if (line.isBlank()) return@forEach
            if (line.trim().toIntOrNull() != null && !line.contains("-->")) return@forEach
            val arrow = line.indexOf("-->")
            if (arrow < 0) {
                warnings.add(ParseWarning(lineNumber, "Skipped a line without cue timing"))
                return@forEach
            }
            val start = parseSubRipTime(line.substring(0, arrow))
            val endText = line.substring(arrow + 3).trim().substringBefore(' ')
            val end = parseSubRipTime(endText)
            if (start == null || end == null || end <= start) {
                warnings.add(ParseWarning(lineNumber, "Skipped a cue with malformed timing"))
                return@forEach
            }
            // The cue text follows on subsequent lines; collected below.
            cues.add(Cue(start, end, ""))
        }
        // Re-walk blocks so multi-line cue bodies are preserved.
        val result = mutableListOf<Cue>()
        val blocks = text.split(Regex("\\n\\s*\\n"))
        var blockLine = 0
        blocks.forEach { block ->
            blockLine++
            val lines = block.lines().filter { it.isNotBlank() }
            val timeIndex = lines.indexOfFirst { it.contains("-->") }
            if (timeIndex < 0) return@forEach
            val start = parseSubRipTime(lines[timeIndex].substring(0, lines[timeIndex].indexOf("-->")))
            val endText = lines[timeIndex].substring(lines[timeIndex].indexOf("-->") + 3)
                .trim().substringBefore(' ')
            val end = parseSubRipTime(endText)
            if (start == null || end == null || end <= start) return@forEach
            val body = normalizeText(lines.drop(timeIndex + 1).joinToString("\n"))
            if (body.isNotBlank()) result.add(Cue(start, end, body, result.size))
        }
        if (result.isEmpty() && cues.isNotEmpty()) {
            warnings.add(ParseWarning(0, "No cue text could be read"))
        }
        return ParseResult(result, warnings)
    }

    private fun parseWebVtt(text: String): ParseResult {
        val cues = mutableListOf<Cue>()
        val warnings = mutableListOf<ParseWarning>()
        var skipping = false
        var lineNumber = 0
        text.lines().forEach { raw ->
            lineNumber++
            val line = raw.trim()
            if (line.startsWith("WEBVTT") || line.isEmpty()) return@forEach
            if (line.startsWith("NOTE") || line.startsWith("STYLE") || line.startsWith("REGION")) {
                skipping = true
                return@forEach
            }
            if (skipping) return@forEach
            val arrow = line.indexOf("-->")
            if (arrow < 0) {
                // Cue identifier line; ignore it.
                return@forEach
            }
            val start = parseWebVttTime(line.substring(0, arrow))
            val end = parseWebVttTime(line.substring(arrow + 3).trim())
            if (start == null || end == null || end <= start) {
                warnings.add(ParseWarning(lineNumber, "Skipped a cue with malformed timing"))
                return@forEach
            }
            cues.add(Cue(start, end, "", cues.size))
        }
        // VTT bodies are the lines following each timing line.
        val lines = text.lines()
        val timed = mutableListOf<Pair<Int, LongRange>>()
        lines.forEachIndexed { index, raw ->
            val line = raw.trim()
            val arrow = line.indexOf("-->")
            if (arrow >= 0) {
                val start = parseWebVttTime(line.substring(0, arrow))
                val end = parseWebVttTime(line.substring(arrow + 3).trim())
                if (start != null && end != null && end > start) timed.add(index to (start..end))
            }
        }
        val result = timed.mapIndexed { i, (lineIndex, range) ->
            val endLine = if (i + 1 < timed.size) timed[i + 1].first else lines.size
            val bodyLines = (lineIndex + 1 until endLine)
                .map { lines[it] }
                .takeWhile { it.isNotBlank() }
            Cue(range.start, range.endInclusive, normalizeText(bodyLines.joinToString("\n")), i)
        }.filter { it.text.isNotBlank() }
        skippableWarnings(skipping, warnings)
        return ParseResult(result, warnings)
    }

    private fun skippableWarnings(skipping: Boolean, warnings: MutableList<ParseWarning>) {
        if (skipping) warnings.add(ParseWarning(0, "Ignored WebVTT notes and style blocks"))
    }

    private fun parseAss(text: String): ParseResult {
        val styleFormat = mutableListOf<String>()
        val styles = mutableMapOf<String, StyleSnapshot>()
        var eventFormat = mutableListOf<String>()
        val cues = mutableListOf<Cue>()
        var section = ""
        var lineNumber = 0

        text.lines().forEach { raw ->
            lineNumber++
            val line = raw.trim()
            when {
                line.startsWith("[") && line.endsWith("]") -> section = line
                section.equals("[V4+ Styles]", true) || section.equals("[V4 Styles]", true) -> {
                    when {
                        line.startsWith("Format:", true) ->
                            styleFormat.addAll(line.substringAfter(':').split(',').map { it.trim() })
                        line.startsWith("Style:", true) -> {
                            val values = line.substringAfter(':').split(',')
                            val map = styleFormat.zip(values).toMap()
                            val name = map["Name"]?.trim() ?: return@forEach
                            val color = map["PrimaryColour"]?.trim()
                                ?.removePrefix("&H")?.removeSuffix("&")
                                ?.toLongOrNull(radix = 16)
                            val fontSize = map["Fontsize"]?.trim()?.toIntOrNull() ?: 24
                            val font = map["Fontname"]?.trim() ?: "system"
                            val abgr = color ?: 0xFFE8EAFF
                            val argb = ((abgr and 0xFF) shl 24) or (abgr and 0xFFFFFF)
                            styles[name] = StyleSnapshot(
                                fontFamily = font,
                                fontSizeSp = fontSize,
                                colorArgb = argb,
                                backgroundBox = map["BackColour"]?.contains("&H") == true
                            )
                        }
                    }
                }
                section.equals("[Events]", true) -> {
                    when {
                        line.startsWith("Format:", true) ->
                            eventFormat.addAll(line.substringAfter(':').split(',').map { it.trim() })
                        line.startsWith("Dialogue:", true) || line.startsWith("Comment:", true) -> {
                            if (line.startsWith("Comment:", true)) return@forEach
                            val values = line.substringAfter(':').split(',', limit = maxOf(10, eventFormat.size))
                            val map = eventFormat.zip(values).toMap()
                            val start = map["Start"]?.let { parseAssTime(it) } ?: return@forEach
                            val end = map["End"]?.let { parseAssTime(it) } ?: return@forEach
                            if (end <= start) return@forEach
                            val body = normalizeText(map["Text"] ?: "")
                            if (body.isNotBlank()) cues.add(Cue(start, end, body, cues.size))
                        }
                    }
                }
            }
        }
        val style = styles.values.firstOrNull()
        return ParseResult(cues, emptyList(), style)
    }

    private fun fromLines(text: String, options: ParseOptions): ParseResult {
        var cursor = 0L
        val cues = text.lines().mapNotNull { line ->
            val body = normalizeText(line)
            if (body.isBlank()) null
            else {
                val cue = Cue(cursor, cursor + options.autoSpacingMs, body)
                cursor += options.autoSpacingMs + options.gapMs
                cue
            }
        }
        return ParseResult(cues)
    }

    private fun parseJson(text: String): ParseResult {
        val document = json.decodeFromString<ProjectJson>(text)
        val cues = document.cues.map { Cue(it.startMs, it.endMs, normalizeText(it.text), it.position) }
        return ParseResult(
            cues = cues,
            style = document.style?.let {
                StyleSnapshot(
                    it.fontFamily, it.fontSizeSp, it.colorArgb, it.outlineDp,
                    it.backgroundBox, it.position, it.alignment
                )
            }
        )
    }

    /** Parses a whole-project JSON file (F-5). */
    fun parseProjectJson(text: String): SubtitleDocument {
        val document = json.decodeFromString<ProjectJson>(text.removePrefix("\uFEFF"))
        return SubtitleDocument(
            cues = document.cues.map { Cue(it.startMs, it.endMs, it.text, it.position) },
            style = document.style?.let {
                StyleSnapshot(
                    it.fontFamily, it.fontSizeSp, it.colorArgb, it.outlineDp,
                    it.backgroundBox, it.position, it.alignment
                )
            },
            language = document.language,
            sourceType = document.sourceType
        )
    }
}
