package com.subnexa.app.data.media

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Metadata for one subtitle track; cue count is filled by a quick extraction pass. */
data class SubtitleTrackInfo(
    val index: Int,
    val mime: String,
    val language: String?,
    val title: String?,
    val isDefault: Boolean,
    val isForced: Boolean,
    val isText: Boolean,
    val isCe: Boolean = false,
    val cueCountEstimate: Int? = null
)

/** Sealed scan state used by the track picker sheet. */
sealed interface TrackScanState {
    data object Scanning : TrackScanState
    data class Found(val tracks: List<SubtitleTrackInfo>) : TrackScanState
    data object NoneFound : TrackScanState
    data class Error(val reason: String) : TrackScanState
}

/** Scans track metadata only; never reads samples. */
interface TrackScanner {
    suspend fun scan(uri: String): TrackScanState
}

private val TEXT_MIMES = setOf(
    "application/x-subrip", "text/vtt", "application/x-quicktime-tx3g",
    "text/x-ssa", "application/x-ssa", "application/x-ass", "application/ttml+xml",
    "text/plain"
)
private val IMAGE_MIMES = setOf(
    "application/pgs", "application/vobsub", "application/dvbsubs", "application/x-subtitle-image"
)
private val CE_MIMES = setOf("application/cea-608", "application/cea-708")

/** MediaExtractor metadata scan; quick and cancellable because it reads headers only. */
class MediaExtractorTrackScanner @Inject constructor(
    @ApplicationContext private val context: Context
) : TrackScanner {
    override suspend fun scan(uri: String): TrackScanState = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri.toUri(), null)
            val tracks = (0 until extractor.trackCount).mapNotNull { index ->
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: return@mapNotNull null
                if (!mime.contains("subtitle") && !mime.startsWith("text/") &&
                    mime !in TEXT_MIMES && mime !in IMAGE_MIMES && mime !in CE_MIMES
                ) return@mapNotNull null
                SubtitleTrackInfo(
                    index = index,
                    mime = mime,
                    language = runCatching { format.getString(MediaFormat.KEY_LANGUAGE) }.getOrNull(),
                    title = runCatching { format.getString("title") }.getOrNull(),
                    isDefault = format.hasFlag("default"),
                    isForced = format.hasFlag("forced"),
                    isText = mime in TEXT_MIMES || mime.startsWith("text/"),
                    isCe = mime in CE_MIMES
                )
            }
            if (tracks.isEmpty()) TrackScanState.NoneFound else TrackScanState.Found(tracks)
        } catch (exception: Exception) {
            TrackScanState.Error(exception.message ?: "Could not read track information")
        } finally {
            extractor.release()
        }
    }
}

/** Reads optional 32-bit flags stored under a MediaFormat key. */
private fun MediaFormat.hasFlag(key: String): Boolean =
    containsKey(key) && runCatching { getInteger(key) != 0 }.getOrDefault(false)
