package com.subnexa.app.data.media

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import com.subnexa.core.format.ParseOptions
import com.subnexa.core.format.SubtitleFormat
import com.subnexa.core.format.SubtitleParser
import com.subnexa.core.model.ParseResult
import com.subnexa.core.text.decodeSubtitleBytes
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Result of reading a subtitle file, including the detected encoding. */
data class ImportedSubtitles(val result: ParseResult, val format: SubtitleFormat, val encoding: String)

/** Reads and decodes subtitle files through SAF. */
interface SubtitleFileReader {
    suspend fun read(uri: String, videoDurationMs: Long? = null): ImportedSubtitles
}

/** Detects format from the file extension, decodes bytes and parses with :subtitle-core. */
class AndroidSubtitleFileReader @Inject constructor(
    @ApplicationContext private val context: Context
) : SubtitleFileReader {
    override suspend fun read(uri: String, videoDurationMs: Long?): ImportedSubtitles =
        withContext(Dispatchers.IO) {
            val parsedUri: Uri = uri.toUri()
            val name = parsedUri.lastPathSegment.orEmpty()
            val bytes = context.contentResolver.openInputStream(parsedUri)?.use { it.readBytes() }
                ?: throw IllegalArgumentException("Cannot open the selected subtitle file")
            val decoded = decodeSubtitleBytes(bytes)
            val format = formatFromName(name)
            val result = SubtitleParser.parse(
                decoded.text,
                format,
                ParseOptions(videoDurationMs = videoDurationMs)
            )
            ImportedSubtitles(result, format, decoded.confidence)
        }

    private fun formatFromName(name: String): SubtitleFormat = when {
        name.endsWith(".srt", true) -> SubtitleFormat.SRT
        name.endsWith(".vtt", true) -> SubtitleFormat.VTT
        name.endsWith(".ass", true) || name.endsWith(".ssa", true) -> SubtitleFormat.ASS
        name.endsWith(".json", true) -> SubtitleFormat.JSON
        else -> SubtitleFormat.TXT
    }
}
