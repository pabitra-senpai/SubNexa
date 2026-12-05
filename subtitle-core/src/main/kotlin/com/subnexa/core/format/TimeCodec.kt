package com.subnexa.core.format

/** Supported subtitle file formats. */
enum class SubtitleFormat { SRT, VTT, ASS, TXT, JSON }

private const val MS_PER_HOUR = 3_600_000L
private const val MS_PER_MINUTE = 60_000L
private const val MS_PER_SECOND = 1_000L

/** Parses `HH:MM:SS,mmm` or `HH:MM:SS.mmm` (hours may exceed two digits). */
fun parseSubRipTime(value: String): Long? = parseTime(value, ',')

/** Parses a WebVTT timestamp, optionally with trailing cue settings. */
fun parseWebVttTime(value: String): Long? = parseTime(value.substringBefore(' '), '.')

/** Parses an ASS/SSA timestamp `H:MM:SS.cc`. */
fun parseAssTime(value: String): Long? {
    val parts = value.trim().split(':')
    if (parts.size != 3) return null
    val hours = parts[0].toLongOrNull() ?: return null
    val minutes = parts[1].toLongOrNull() ?: return null
    val secondsPart = parts[2]
    val dot = secondsPart.indexOf('.')
    val comma = secondsPart.indexOf(',')
    val separator = maxOf(dot, comma)
    if (separator < 0) return null
    val seconds = secondsPart.substring(0, separator).toLongOrNull() ?: return null
    val fraction = secondsPart.substring(separator + 1)
    val hundredths = (fraction + "00").take(2).toLongOrNull() ?: return null
    return hours * MS_PER_HOUR + minutes * MS_PER_MINUTE + seconds * MS_PER_SECOND + hundredths * 10L
}

private fun parseTime(value: String, fractionSeparator: Char): Long? {
    val text = value.trim()
    val parts = text.split(':', limit = 3)
    if (parts.size != 3) return null
    val hours = parts[0].toLongOrNull() ?: return null
    val minutes = parts[1].toLongOrNull() ?: return null
    val last = parts[2]
    val index = last.indexOf(fractionSeparator)
    if (index < 0) return null
    val seconds = last.substring(0, index).toLongOrNull() ?: return null
    var fraction = last.substring(index + 1).take(3)
    fraction = (fraction + "000").take(3)
    val millis = fraction.toLongOrNull() ?: return null
    return hours * MS_PER_HOUR + minutes * MS_PER_MINUTE + seconds * MS_PER_SECOND + millis
}

/** Formats milliseconds as `HH:MM:SS,mmm`. Negative values are clamped to zero. */
fun formatSubRipTime(ms: Long): String = formatWithSeparator(ms, ',')

/** Formats milliseconds as `HH:MM:SS.mmm`. */
fun formatWebVttTime(ms: Long): String = formatWithSeparator(ms, '.')

/** Formats milliseconds as `H:MM:SS.cc`. */
fun formatAssTime(ms: Long): String {
    val value = ms.coerceAtLeast(0)
    val hours = value / MS_PER_HOUR
    val minutes = (value % MS_PER_HOUR) / MS_PER_MINUTE
    val seconds = (value % MS_PER_MINUTE) / MS_PER_SECOND
    val centis = (value % MS_PER_SECOND) / 10L
    return "%d:%02d:%02d.%02d".format(hours, minutes, seconds, centis)
}

private fun formatWithSeparator(ms: Long, separator: Char): String {
    val value = ms.coerceAtLeast(0)
    val hours = value / MS_PER_HOUR
    val minutes = (value % MS_PER_HOUR) / MS_PER_MINUTE
    val seconds = (value % MS_PER_MINUTE) / MS_PER_SECOND
    val millis = value % MS_PER_SECOND
    return "%02d:%02d:%02d%c%03d".format(hours, minutes, seconds, separator, millis)
}

/** Editor timecode `M:SS.d` with one decimal, using tabular figures in the UI. */
fun formatEditorTime(ms: Long): String {
    val value = ms.coerceAtLeast(0)
    val minutes = value / MS_PER_MINUTE
    val seconds = (value % MS_PER_MINUTE) / MS_PER_SECOND
    val tenths = (value % MS_PER_SECOND) / 100L
    return "%d:%02d.%d".format(minutes, seconds, tenths)
}
