package com.subnexa.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.subnexa.app.BuildConfig
import com.subnexa.app.R
import com.subnexa.app.data.db.CueEntity
import com.subnexa.app.data.media.AudioSource
import com.subnexa.app.data.models.ModelRepository
import com.subnexa.app.data.prefs.SettingsDataStore
import com.subnexa.app.data.repo.CueRepository
import com.subnexa.app.feature.transcribe.TranscriptionState
import com.subnexa.app.feature.transcribe.TranscriptionStateHolder
import com.subnexa.core.audio.Windowing
import com.subnexa.core.audio.WindowCues
import com.subnexa.core.model.Cue
import com.subnexa.core.segment.Segmenter
import com.subnexa.engine.whisper.LoadResult
import com.subnexa.engine.whisper.Segment
import com.subnexa.engine.whisper.TranscribeCallbacks
import com.subnexa.engine.whisper.TranscribeOptions
import com.subnexa.engine.whisper.WhisperEngine
import com.subnexa.engine.whisper.WhisperNative
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import javax.inject.Inject

/** Foreground transcription service: decodes, transcribes in windows and persists cues. */
@AndroidEntryPoint
class TranscriptionService : Service() {
    @Inject lateinit var engine: WhisperEngine
    @Inject lateinit var audio: AudioSource
    @Inject lateinit var models: ModelRepository
    @Inject lateinit var cues: CueRepository
    @Inject lateinit var settings: SettingsDataStore
    @Inject lateinit var holder: TranscriptionStateHolder

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> holder.cancelled = true
            ACTION_START -> {
                val projectId = intent.getLongExtra(EXTRA_PROJECT_ID, -1L)
                val videoUri = intent.getStringExtra(EXTRA_VIDEO_URI).orEmpty()
                val modelId = intent.getStringExtra(EXTRA_MODEL_ID).orEmpty()
                val language = intent.getStringExtra(EXTRA_LANGUAGE) ?: "auto"
                val translate = intent.getBooleanExtra(EXTRA_TRANSLATE, false)
                val threads = intent.getIntExtra(EXTRA_THREADS, BuildConfig.DEFAULT_THREADS)
                if (projectId < 0 || videoUri.isBlank()) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                startForegroundWithType()
                scope.launch { runTranscription(projectId, videoUri, modelId, language, translate, threads, startId) }
            }
        }
        return START_STICKY
    }

    private fun startForegroundWithType() {
        val type = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            else -> 0
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification(0), type)
        } else {
            @Suppress("DEPRECATION")
            startForeground(NOTIFICATION_ID, notification(0))
        }
    }

    private suspend fun runTranscription(
        projectId: Long, videoUri: String, modelId: String, language: String,
        translate: Boolean, threads: Int, startId: Int
    ) {
        try {
            holder.cancelled = false
            WhisperNative.loadLibrary(BuildConfig.NATIVE_LIB_NAME)
            holder.publish(TranscriptionState.PreparingAudio(0))
            val decoded = audio.decode(projectId, videoUri)
            if (decoded == null) {
                holder.publish(TranscriptionState.Failed("This video has no audio track. Import subtitles or add them manually."))
                stopSelf(startId)
                return
            }
            val entry = models.models.value.firstOrNull { it.entry.id == modelId }?.entry
                ?: models.models.value.firstOrNull { it.installed }?.entry
            if (entry == null) {
                holder.publish(TranscriptionState.Failed("Download a Whisper model first."))
                stopSelf(startId)
                return
            }
            val modelPath = File(models.modelDirectory(), entry.fileName).absolutePath
            holder.publish(TranscriptionState.LoadingModel)
            val load = engine.load(modelPath, threads)
            if (load is LoadResult.Failed) {
                holder.publish(TranscriptionState.Failed(load.reason))
                stopSelf(startId)
                return
            }

            holder.publish(TranscriptionState.DetectingLanguage)
            val windows = Windowing.computeWindows(decoded.sampleCount, decoded.sampleRate)
            val merged = mutableListOf<Cue>()
            var totalProcessed = 0L
            var initialPrompt: String? = null
            var detected: String? = null

            windows.forEachIndexed { windowIndex, window ->
                if (holder.cancelled) return@forEachIndexed
                val pcm = readWindow(decoded.file, window.startSample, window.endSample - window.startSample)
                val callbacks = object : TranscribeCallbacks {
                    override fun onProgress(percent: Int) {
                        val overall = ((totalProcessed + percent * (window.endSample - window.startSample) / 100) *
                            100 / decoded.sampleCount).toInt()
                        holder.publish(
                            TranscriptionState.Transcribing(
                                overall.coerceIn(0, 100),
                                estimateRemaining(decoded.sampleCount, totalProcessed),
                                detected
                            )
                        )
                    }
                    override fun onSegment(segment: Segment) = Unit
                    override fun isCancelled(): Boolean = holder.cancelled
                }
                val result = engine.transcribe(
                    pcm,
                    TranscribeOptions(language, translate, threads, 0, initialPrompt),
                    callbacks
                )
                detected = result.detectedLanguage ?: detected
                initialPrompt = result.segments.takeLast(2).joinToString(" ") { it.text }
                val relative = result.segments.map { segment ->
                    Cue(segment.startMs.coerceAtLeast(0), segment.endMs.coerceAtLeast(1), segment.text.trim())
                }.filter { it.text.isNotBlank() }
                merged.addAll(
                    Windowing.merge(
                        listOf(
                            WindowCues(
                                window.startMs,
                                if (windowIndex == 0) 0L else window.overlapMs,
                                relative
                            )
                        )
                    )
                )
                totalProcessed = window.endSample
                settings.setInterruptedWindow(windowIndex + 1)
                val segmented = Segmenter.segment(merged)
                cues.replace(projectId, segmented.mapIndexed { index, cue ->
                    CueEntity(projectId = projectId, position = index, startMs = cue.startMs, endMs = cue.endMs, text = cue.text)
                })
            }

            if (holder.cancelled) {
                holder.publish(TranscriptionState.Cancelled)
            } else {
                holder.publish(TranscriptionState.Finalizing)
                val finalCues = Segmenter.segment(merged)
                cues.replace(projectId, finalCues.mapIndexed { index, cue ->
                    CueEntity(projectId = projectId, position = index, startMs = cue.startMs, endMs = cue.endMs, text = cue.text)
                })
                settings.clearInterruptedWindow()
                holder.publish(TranscriptionState.Done(finalCues.size))
            }
            decoded.file.delete()
        } catch (error: Exception) {
            holder.publish(TranscriptionState.Failed(error.message ?: "Transcription failed"))
        } finally {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
    }

    private fun readWindow(file: File, startSample: Long, count: Long): FloatArray {
        if (count <= 0) return FloatArray(0)
        val result = FloatArray(count.toInt())
        RandomAccessFile(file, "r").use { input ->
            input.seek(startSample * 2)
            val buffer = ByteArray(64 * 1024)
            var written = 0
            while (written < result.size) {
                val read = input.read(buffer, 0, minOf(buffer.size, (result.size - written) * 2))
                if (read < 0) break
                for (i in read / 2 - 1 downTo 0) {
                    if (written + i >= result.size) continue
                    val value = ((buffer[i * 2].toInt() and 0xFF) or (buffer[i * 2 + 1].toInt() shl 8)).toShort()
                    result[written + i] = value / 32768f
                }
                written += read / 2
            }
        }
        return result
    }

    private fun estimateRemaining(totalSamples: Long, doneSamples: Long): Long {
        if (doneSamples <= 0) return -1L
        return (totalSamples - doneSamples) / 16000L * 1000L
    }

    private fun notification(percent: Int): android.app.Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.transcription_channel_name), NotificationManager.IMPORTANCE_LOW)
            )
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(getString(R.string.transcription_notification_title))
            .setContentText(if (percent in 0..100) "$percent%" else getString(R.string.transcription_notification_body))
            .setProgress(100, percent.coerceAtLeast(0), percent < 0)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.subnexa.app.TRANSCRIBE"
        const val ACTION_CANCEL = "com.subnexa.app.CANCEL_TRANSCRIBE"
        const val EXTRA_PROJECT_ID = "projectId"
        const val EXTRA_VIDEO_URI = "videoUri"
        const val EXTRA_MODEL_ID = "modelId"
        const val EXTRA_LANGUAGE = "language"
        const val EXTRA_TRANSLATE = "translate"
        const val EXTRA_THREADS = "threads"
        private const val CHANNEL_ID = "transcription"
        private const val NOTIFICATION_ID = 1301

        /** Starts transcription for one project. */
        fun start(
            context: Context, projectId: Long, videoUri: String,
            modelId: String, language: String, translate: Boolean, threads: Int
        ) {
            val intent = Intent(context, TranscriptionService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PROJECT_ID, projectId)
                putExtra(EXTRA_VIDEO_URI, videoUri)
                putExtra(EXTRA_MODEL_ID, modelId)
                putExtra(EXTRA_LANGUAGE, language)
                putExtra(EXTRA_TRANSLATE, translate)
                putExtra(EXTRA_THREADS, threads)
            }
            context.startForegroundService(intent)
        }

        /** Requests cancellation; partial cues are already persisted. */
        fun cancel(context: Context) {
            val intent = Intent(context, TranscriptionService::class.java).apply { action = ACTION_CANCEL }
            context.startService(intent)
        }
    }
}
