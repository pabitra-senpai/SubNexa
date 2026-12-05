package com.subnexa.core.format

/** One decoded subtitle sample; timing may be carried by the payload or by the container. */
data class DecodedSubtitleSample(
    val text: String,
    val startMs: Long? = null,
    val endMs: Long? = null,
    val durationMs: Long? = null
)

/** Parsers for the raw payloads carried inside video subtitle tracks (F3). */
object CodecPayloads {
    /**
     * Parses a WebVTT sample. Matroska carries full `HH:MM:SS.mmm --> ...` blocks;
     * MP4 carries a length-prefixed payload with timing in the sample metadata.
     */
    fun parseWebVtt(bytes: ByteArray): DecodedSubtitleSample {
        val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF").trim()
        val arrow = text.indexOf("-->")
        if (arrow >= 0) {
            val line = text.lineSequence().first { it.contains("-->") }
            val start = parseWebVttTime(line.substring(0, arrow))
            val end = parseWebVttTime(line.substring(arrow + 3).trim())
            val body = text.substringAfter('\n').trim()
            return DecodedSubtitleSample(normalizeBody(body), start, end, end?.minus(start ?: 0))
        }
        var offset = 0
        if (bytes.size >= 2) {
            val idLength = u16(bytes, 0)
            offset = 2 + idLength
            if (offset + 2 <= bytes.size) offset += 2 + u16(bytes, offset)
        }
        val body = bytes.copyOfRange(offset.coerceAtMost(bytes.size), bytes.size).toString(Charsets.UTF_8)
        return DecodedSubtitleSample(normalizeBody(body))
    }

    /**
     * Parses an MP4 `tx3g` sample: a 16-bit total length followed by type/length atoms.
     * Style and other atoms are skipped; only the text atom (type 1) is kept.
     */
    fun parseTx3g(bytes: ByteArray): DecodedSubtitleSample {
        if (bytes.size < 2) return DecodedSubtitleSample("")
        val total = u16(bytes, 0).coerceAtMost(bytes.size)
        var position = 2
        val text = StringBuilder()
        while (position + 2 <= total) {
            val type = bytes[position].toInt() and 0xFF
            val length = bytes[position + 1].toInt() and 0xFF
            position += 2
            if (length == 0 || position + length > total) break
            if (type == 1) {
                text.append(bytes.copyOfRange(position, position + length).toString(Charsets.UTF_8))
            }
            position += length
        }
        return DecodedSubtitleSample(normalizeBody(text.toString()))
    }

    /** Parses a raw SubRip sample that includes its own timing line. */
    fun parseSubrip(bytes: ByteArray): DecodedSubtitleSample {
        val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        val arrow = text.indexOf("-->")
        if (arrow < 0) return DecodedSubtitleSample(normalizeBody(text))
        val line = text.lineSequence().first { it.contains("-->") }
        val start = parseSubRipTime(line.substring(0, arrow))
        val end = parseSubRipTime(line.substring(arrow + 3).substringBefore('\n').trim())
        val body = text.substringAfter('\n')
        return DecodedSubtitleSample(normalizeBody(body), start, end, end?.minus(start ?: 0))
    }

    /** Parses a plain ASS Dialogue payload without the section header. */
    fun parseAss(bytes: ByteArray): DecodedSubtitleSample {
        val text = bytes.toString(Charsets.UTF_8)
        val fields = text.split(',', limit = 10)
        if (fields.size < 10) return DecodedSubtitleSample(normalizeBody(text))
        val start = parseAssTime(fields[1])
        val end = parseAssTime(fields[2])
        return DecodedSubtitleSample(normalizeBody(fields[9]), start, end, end?.minus(start ?: 0))
    }

    /** Parses a basic TTML `<p begin="..." end="...">` payload into zero or more cues. */
    fun parseTtml(bytes: ByteArray): List<DecodedSubtitleSample> {
        val text = bytes.toString(Charsets.UTF_8)
        val pattern = Regex("<p[^>]*begin=\"([^\"]+)\"[^>]*end=\"([^\"]+)\"[^>]*>(.*?)</p>", RegexOption.DOT_MATCHES_ALL)
        return pattern.findAll(text).mapNotNull { match ->
            val start = parseClock(match.groupValues[1])
            val end = parseClock(match.groupValues[2])
            if (start == null || end == null || end <= start) null
            else DecodedSubtitleSample(normalizeBody(match.groupValues[3]), start, end, end - start)
        }.toList()
    }

    private fun parseClock(value: String): Long? = when {
        value.endsWith("s") -> value.removeSuffix("s").toDoubleOrNull()?.let { (it * 1000).toLong() }
        else -> parseWebVttTime(value)
    }

    private fun normalizeBody(value: String): String = com.subnexa.core.text.normalizeText(value)

    private fun u16(bytes: ByteArray, index: Int): Int =
        ((bytes[index].toInt() and 0xFF) shl 8) or (bytes[index + 1].toInt() and 0xFF)
}
