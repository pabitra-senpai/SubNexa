package com.subnexa.app.data.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.core.net.toUri
import com.subnexa.core.audio.Resampler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject

/** Result of decoding a video's audio to a 16 kHz mono PCM cache file. */
data class DecodedAudio(val file: File, val sampleCount: Long, val sampleRate: Int = 16_000)

/** Decodes audio without holding the whole file in memory. */
interface AudioSource {
    suspend fun decode(projectId: Long, videoUri: String, targetRate: Int = 16_000): DecodedAudio?
}

/** MediaExtractor + MediaCodec to 16-bit PCM at 16 kHz, written to app cache. */
class AudioDecoder @Inject constructor(@ApplicationContext private val context: Context) : AudioSource {
    override suspend fun decode(projectId: Long, videoUri: String, targetRate: Int): DecodedAudio? =
        withContext(Dispatchers.IO) {
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            val directory = File(context.cacheDir, "audio").apply { mkdirs() }
            val file = File(directory, "$projectId.pcm")
            try {
                extractor.setDataSource(context, videoUri.toUri(), null)
                val track = (0 until extractor.trackCount).firstOrNull { index ->
                    extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                } ?: return@withContext null
                val format = extractor.getTrackFormat(track)
                extractor.selectTrack(track)
                val sourceRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: return@withContext null
                codec = MediaCodec.createDecoderByType(mime)
                codec.configure(format, null, null, 0)
                codec.start()

                var written = 0L
                DataOutputStream(file.outputStream().buffered()).use { out ->
                    val info = MediaCodec.BufferInfo()
                    var inputDone = false
                    while (true) {
                        if (!inputDone) {
                            val inputIndex = codec.dequeueInputBuffer(10_000L)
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
                        when (val outputIndex = codec.dequeueOutputBuffer(info, 10_000L)) {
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
                                    val mono = Resampler.downmix(samples, channels)
                                    val output = Resampler.resample(mono, sourceRate, targetRate)
                                    output.forEach { value ->
                                        out.writeShort((value.coerceIn(-1f, 1f) * 32767).toInt())
                                        written++
                                    }
                                }
                                codec.releaseOutputBuffer(outputIndex, false)
                                if (reachedEnd) break
                            }
                        }
                    }
                }
                DecodedAudio(file, written, targetRate)
            } finally {
                codec?.stop()
                codec?.release()
                extractor.release()
            }
        }
}
