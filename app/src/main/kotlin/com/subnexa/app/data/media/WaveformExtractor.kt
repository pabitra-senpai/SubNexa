package com.subnexa.app.data.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject

/** Peak envelope used by the timeline waveform row. */
interface WaveformSource {
    suspend fun peaks(projectId: Long, videoUri: String, durationMs: Long): FloatArray
}

/**
 * Decodes audio once, computes up to 100 peaks per second into a cache file and
 * reuses it on later edits. No audio is held in memory beyond one codec buffer.
 */
class WaveformExtractor @Inject constructor(@ApplicationContext private val context: Context) : WaveformSource {
    override suspend fun peaks(projectId: Long, videoUri: String, durationMs: Long): FloatArray =
        withContext(Dispatchers.IO) {
            val file = File(File(context.cacheDir, "waveform"), "$projectId.peaks")
            val bucketMs = 10L
            val expected = (durationMs / bucketMs).coerceIn(1, 3_600_000).toInt()
            if (file.exists() && file.length() == (expected * 4L + 8L)) {
                return@withContext readCache(file, expected)
            }
            val computed = decode(videoUri.toUri(), durationMs, bucketMs, expected)
            file.parentFile?.mkdirs()
            DataOutputStream(file.outputStream().buffered()).use { out ->
                out.writeInt(computed.size)
                computed.forEach { out.writeFloat(it) }
            }
            computed
        }

    private fun readCache(file: File, expected: Int): FloatArray = DataInputStream(file.inputStream().buffered()).use {
        val size = it.readInt()
        if (size != expected) return FloatArray(0)
        FloatArray(size) { _ -> it.readFloat() }
    }

    private fun decode(uri: Uri, durationMs: Long, bucketMs: Long, buckets: Int): FloatArray {
        val peaks = FloatArray(buckets)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return peaks
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return peaks
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val timeoutUs = 10_000L
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            while (true) {
                if (!inputDone) {
                    val inputIndex = codec.dequeueInputBuffer(timeoutUs)
                    if (inputIndex >= 0) {
                        val buffer = codec.getInputBuffer(inputIndex) ?: break
                        buffer.clear()
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(
                                inputIndex, 0, size, extractor.sampleTime, extractor.sampleFlags
                            )
                            extractor.advance()
                        }
                    }
                }
                when (val outputIndex = codec.dequeueOutputBuffer(info, timeoutUs)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED, MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    else -> if (outputIndex >= 0) {
                        val reachedEnd = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        val bytes = codec.getOutputBuffer(outputIndex)
                        if (bytes != null && info.size >= 2) {
                            bytes.order(ByteOrder.LITTLE_ENDIAN)
                            bytes.position(info.offset)
                            bytes.limit(info.offset + info.size)
                            val samples = ShortArray(info.size / 2)
                            bytes.asShortBuffer().get(samples)
                            val timeMs = info.presentationTimeUs / 1000L
                            val bucket = (timeMs / bucketMs).toInt().coerceIn(0, peaks.lastIndex)
                            var max = 0f
                            samples.forEach { sample ->
                                val amplitude = kotlin.math.abs(sample.toInt()) / 32768f
                                if (amplitude > max) max = amplitude
                            }
                            peaks[bucket] = maxOf(peaks[bucket], max)
                        }
                        codec.releaseOutputBuffer(outputIndex, false)
                        if (reachedEnd) break
                    }
                }
            }
        } finally {
            codec?.stop()
            codec?.release()
            extractor.release()
        }
        return peaks
    }
}
