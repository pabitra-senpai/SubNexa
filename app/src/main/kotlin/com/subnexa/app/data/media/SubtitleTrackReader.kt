package com.subnexa.app.data.media

import android.content.Context
import androidx.core.net.toUri
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.mkv.MatroskaExtractor
import com.subnexa.app.BuildConfig
import com.subnexa.core.format.CodecPayloads
import com.subnexa.core.format.SubtitleFormat
import com.subnexa.core.format.SubtitleParser
import com.subnexa.core.model.Cue
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject

/** Result of one extraction strategy, with the strategy name for debug logs. */
data class ExtractedCues(val cues: List<Cue>, val strategy: String)

/** One strategy for reading a chosen subtitle track. */
interface SubtitleTrackStrategy {
    suspend fun read(
        uri: String,
        track: SubtitleTrackInfo,
        onProgress: (Float) -> Unit
    ): ExtractedCues?
}

/** A raw sample with its container timestamp and decoded payload. */
internal data class Sample(
    val timeUs: Long,
    val text: String,
    val startMs: Long?,
    val endMs: Long?,
    val durationMs: Long?
)

/**
 * Converts samples to cues, preferring payload timing and falling back to the
 * next sample time. Media3's TrackOutput.sampleMetadata supplies a timestamp
 * and size but no duration, so durations are inferred here or come from the
 * codec payload parsers. This is the F3 strategy contract.
 */
internal fun samplesToCues(samples: List<Sample>): List<Cue> {
    val sorted = samples.sortedBy { it.timeUs }
    return sorted.mapIndexed { index, sample ->
        val start = sample.startMs ?: (sample.timeUs / 1000L)
        val end = sample.endMs
            ?: sample.durationMs?.let { start + it }
            ?: sorted.getOrNull(index + 1)?.timeUs?.div(1000L)?.minus(50L)
            ?: start + 3_000L
        Cue(start, maxOf(end, start + 1), sample.text, index)
    }.filter { it.text.isNotBlank() }
}

/** Decodes a sample payload according to its MIME type. */
internal fun decodePayload(mime: String, bytes: ByteArray): List<Sample> {
    val timeUs = 0L
    return when {
        mime.contains("vtt", true) -> listOf(CodecPayloads.parseWebVtt(bytes)).map {
            Sample(timeUs, it.text, it.startMs, it.endMs, it.durationMs)
        }
        mime.contains("tx3g", true) -> listOf(CodecPayloads.parseTx3g(bytes)).map {
            Sample(timeUs, it.text, it.startMs, it.endMs, it.durationMs)
        }
        mime.contains("subrip", true) -> listOf(CodecPayloads.parseSubrip(bytes)).map {
            Sample(timeUs, it.text, it.startMs, it.endMs, it.durationMs)
        }
        mime.contains("ssa", true) || mime.contains("ass", true) -> listOf(CodecPayloads.parseAss(bytes)).map {
            Sample(timeUs, it.text, it.startMs, it.endMs, it.durationMs)
        }
        mime.contains("ttml", true) -> CodecPayloads.parseTtml(bytes).map {
            Sample(timeUs, it.text, it.startMs, it.endMs, it.durationMs)
        }
        else -> listOf(
            Sample(
                timeUs,
                SubtitleParser.parse(bytes.toString(Charsets.UTF_8), SubtitleFormat.TXT)
                    .cues.joinToString("\n") { it.text },
                null, null, null
            )
        )
    }
}

/**
 * Strategy 1: Media3 extractors (Matroska/MP4). Sample start times come from
 * TrackOutput.sampleMetadata(timeUs, ...); durations come from inline payload
 * timing when present, otherwise from the next sample time in [samplesToCues].
 * Verified against Media3 1.11.1 sources: TrackOutput.sampleData(DataReader,
 * Int, Boolean, Int), sampleData(ParsableByteArray, Int, Int), sampleMetadata(
 * Long, Int, Int, Int, TrackOutput.CryptoData?), ExtractorOutput.track/endTracks/
 * seekMap, Extractor.read(ExtractorInput, PositionHolder), RESULT_SEEK and
 * DefaultExtractorInput(DataReader, Long, Long).
 */
class Media3SubtitleTrackReader @Inject constructor(
    @ApplicationContext private val context: Context
) : SubtitleTrackStrategy {
    override suspend fun read(uri: String, track: SubtitleTrackInfo, onProgress: (Float) -> Unit): ExtractedCues? =
        withContext(Dispatchers.IO) {
            var dataSource = DefaultDataSource.Factory(context).createDataSource()
            var dataSpec = DataSpec(uri.toUri())
            var length = dataSource.open(dataSpec)
            var input: ExtractorInput = DefaultExtractorInput(dataSource, dataSpec.position, length)
            val extractor = listOf(MatroskaExtractor(), Mp4Extractor()).firstOrNull { candidate ->
                input.resetPeekPosition()
                runCatching { candidate.sniff(input) }.getOrDefault(false)
            } ?: run {
                dataSource.close()
                return@withContext null
            }

            val samples = mutableListOf<Sample>()
            val formats = mutableMapOf<Int, Format>()
            val output = object : ExtractorOutput {
                override fun track(id: Int, type: Int): TrackOutput {
                    val buffer = ByteArrayOutputStream()
                    return object : TrackOutput {
                        override fun format(format: Format) { formats[id] = format }

                        override fun sampleData(
                            input: DataReader,
                            length: Int,
                            allowEndOfInput: Boolean,
                            sampleDataPart: Int
                        ): Int {
                            val bytes = ByteArray(length)
                            val read = input.read(bytes, 0, length)
                            if (read > 0) buffer.write(bytes, 0, read)
                            return read
                        }

                        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
                            buffer.write(data.data, data.position, length)
                            data.skipBytes(length)
                        }

                        override fun sampleMetadata(
                            timeUs: Long,
                            flags: Int,
                            size: Int,
                            offset: Int,
                            cryptoData: TrackOutput.CryptoData?
                        ) {
                            val format = formats[id]
                            val mime = format?.sampleMimeType ?: track.mime
                            if (mime == track.mime || formats.size == 1) {
                                samples.addAll(decodePayload(mime, buffer.toByteArray()).map { sample ->
                                    sample.copy(timeUs = timeUs)
                                })
                            }
                            buffer.reset()
                            onProgress(samples.size.coerceAtMost(100).toFloat() / 100f)
                        }
                    }
                }

                override fun endTracks() = Unit
                override fun seekMap(seekMap: SeekMap) = Unit
            }

            try {
                extractor.init(output)
                val holder = PositionHolder()
                while (true) {
                    when (extractor.read(input, holder)) {
                        Extractor.RESULT_SEEK -> {
                            // Media3 asks for a fresh input positioned elsewhere.
                            dataSource.close()
                            dataSource = DefaultDataSource.Factory(context).createDataSource()
                            dataSpec = DataSpec.Builder()
                                .setUri(uri.toUri())
                                .setPosition(holder.position)
                                .build()
                            length = dataSource.open(dataSpec)
                            input = DefaultExtractorInput(dataSource, holder.position, length)
                        }
                        Extractor.RESULT_END_OF_INPUT -> break
                        else -> Unit
                    }
                }
                ExtractedCues(samplesToCues(samples), "Media3")
            } finally {
                extractor.release()
                dataSource.close()
            }
        }
}

/** Strategy 2: platform MediaExtractor, using sample times and payload timing. */
class PlatformSubtitleTrackReader @Inject constructor(
    @ApplicationContext private val context: Context
) : SubtitleTrackStrategy {
    override suspend fun read(uri: String, track: SubtitleTrackInfo, onProgress: (Float) -> Unit): ExtractedCues? =
        withContext(Dispatchers.IO) {
            val extractor = android.media.MediaExtractor()
            try {
                extractor.setDataSource(context, uri.toUri(), null)
                extractor.selectTrack(track.index)
                val samples = mutableListOf<Sample>()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val size = extractor.readSampleData(java.nio.ByteBuffer.wrap(buffer), 0)
                    if (size <= 0) break
                    samples.addAll(decodePayload(track.mime, buffer.copyOf(size)).map { sample ->
                        sample.copy(timeUs = extractor.sampleTime)
                    })
                    onProgress(samples.size.coerceAtMost(100).toFloat() / 100f)
                    if (!extractor.advance()) break
                }
                ExtractedCues(samplesToCues(samples), "MediaExtractor")
            } catch (_: Exception) {
                null
            } finally {
                extractor.release()
            }
        }
}

/** Tries both strategies and keeps the one that yields cue durations. */
class CompositeSubtitleTrackReader @Inject constructor(
    private val media3: Media3SubtitleTrackReader,
    private val platform: PlatformSubtitleTrackReader
) {
    suspend fun read(
        uri: String,
        track: SubtitleTrackInfo,
        onProgress: (Float) -> Unit
    ): ExtractedCues? {
        val first = runCatching { media3.read(uri, track, onProgress) }.getOrNull()
        if (first != null && first.cues.isNotEmpty() && first.cues.all { it.durationMs > 0 }) {
            if (BuildConfig.DEBUG) android.util.Log.d("SubNexaTrack", "Used Media3 strategy")
            return first
        }
        val second = runCatching { platform.read(uri, track, onProgress) }.getOrNull()
        if (second != null && second.cues.isNotEmpty()) {
            if (BuildConfig.DEBUG) android.util.Log.d("SubNexaTrack", "Used MediaExtractor strategy")
            return second
        }
        return first?.takeIf { it.cues.isNotEmpty() }
    }
}
