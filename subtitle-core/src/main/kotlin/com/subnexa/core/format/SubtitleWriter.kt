package com.subnexa.core.format

import com.subnexa.core.model.Cue
import com.subnexa.core.model.StyleSnapshot
import com.subnexa.core.model.SubtitleDocument
import com.subnexa.core.text.sanitizeText
import com.subnexa.core.text.withBom
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Export options. */
data class WriteOptions(
    val bom: Boolean = false,
    val crlf: Boolean = false,
    val includeStyle: Boolean = true
)

private val exportJson = Json { prettyPrint = true; encodeDefaults = true }

/** Writes cues in any supported format. Output is always UTF-8 (optionally with a BOM). */
object SubtitleWriter {
    /** Serializes [document]; [lineEnding] is applied after format-specific content is built. */
    fun write(document: SubtitleDocument, format: SubtitleFormat, options: WriteOptions = WriteOptions()): String {
        val newline = if (options.crlf) "\r\n" else "\n"
        val body = when (format) {
            SubtitleFormat.SRT -> writeSrt(document.cues)
            SubtitleFormat.VTT -> writeVtt(document.cues)
            SubtitleFormat.ASS -> writeAss(document.cues, document.style)
            SubtitleFormat.TXT -> document.cues.joinToString(newline) { it.text }
            SubtitleFormat.JSON -> writeJson(document, options.includeStyle)
        }
        val normalized = body.replace("\r\n", "\n").replace('\r', '\n')
            .let { if (options.crlf) it.replace("\n", "\r\n") else it }
        return withBom(normalized, options.bom)
    }

    private fun writeSrt(cues: List<Cue>): String = buildString {
        cues.forEachIndexed { index, cue ->
            if (index > 0) append("\n\n")
            append(index + 1).append('\n')
            append(formatSubRipTime(cue.startMs)).append(" --> ").append(formatSubRipTime(cue.endMs)).append('\n')
            append(sanitizeText(cue.text))
        }
    }

    private fun writeVtt(cues: List<Cue>): String = buildString {
        append("WEBVTT").append('\n').append('\n')
        cues.forEachIndexed { index, cue ->
            if (index > 0) append("\n\n")
            append(formatWebVttTime(cue.startMs)).append(" --> ").append(formatWebVttTime(cue.endMs)).append('\n')
            append(sanitizeText(cue.text))
        }
    }

    private fun writeAss(cues: List<Cue>, style: StyleSnapshot?): String = buildString {
        val color = style?.colorArgb ?: 0xFFE8EAFF
        val abgr = ((color shr 24) and 0xFF) or (color and 0xFFFFFF)
        append("[Script Info]\nScript Type: v4.00+\nWrapStyle: 0\nScaledBorderAndShadow: yes\nPlayResX: 1080\nPlayResY: 1920\n\n")
        append("[V4+ Styles]\n")
        append("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n")
        append("Style: Default,").append(style?.fontFamily ?: "system").append(',')
            .append(style?.fontSizeSp ?: 24).append(',')
            .append("&H").append("%06X".format(abgr)).append("&,")
            .append("&H000000FF&,&H00000000&,&H80000000&,")
            .append("0,0,0,0,100,100,0,0,1,")
            .append(style?.outlineDp ?: 2).append(",0,")
            .append(assAlignment(style?.position)).append(",10,10,20,1\n\n")
        append("[Events]\n")
        append("Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")
        cues.forEach { cue ->
            append("Dialogue: 0,").append(formatAssTime(cue.startMs)).append(',')
                .append(formatAssTime(cue.endMs)).append(",Default,,0,0,0,,")
                .append(toAssInline(sanitizeText(cue.text))).append('\n')
        }
    }

    /** Maps stored inline markup back to ASS override tags before writing Dialogue lines. */
    private fun toAssInline(text: String): String = text
        .replace("<i>", "{\\i1}").replace("</i>", "{\\i0}")
        .replace("<b>", "{\\b1}").replace("</b>", "{\\b0}")
        .replace("<u>", "{\\u1}").replace("</u>", "{\\u0}")
        .replace("\n", "\\N")

    private fun assAlignment(position: String?): Int = when (position) {
        "TOP" -> 8
        "CENTER" -> 5
        else -> 2
    }

    private fun writeJson(document: SubtitleDocument, includeStyle: Boolean): String {
        val payload = ProjectJson(
            version = 1,
            language = document.language,
            sourceType = document.sourceType,
            style = if (includeStyle) document.style?.let {
                StyleJson(
                    it.fontFamily, it.fontSizeSp, it.colorArgb, it.outlineDp,
                    it.backgroundBox, it.position, it.alignment
                )
            } else null,
            cues = document.cues.map { CueJson(it.startMs, it.endMs, it.text, it.position) }
        )
        return exportJson.encodeToString(payload)
    }
}
