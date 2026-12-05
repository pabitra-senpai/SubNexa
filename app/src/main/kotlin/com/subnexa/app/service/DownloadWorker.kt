package com.subnexa.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.subnexa.app.R
import com.subnexa.app.data.models.DownloadEngine
import com.subnexa.app.data.models.DownloadState
import com.subnexa.app.data.models.ModelRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.takeWhile
import java.io.File

/** Downloads one model in the foreground with progress and resumable `.part` files. */
@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val engine: DownloadEngine,
    private val models: ModelRepository
) : CoroutineWorker(context, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo = notification(0)

    override suspend fun doWork(): Result {
        val url = inputData.getString(KEY_URL) ?: return Result.failure()
        val fileName = inputData.getString(KEY_FILE) ?: return Result.failure()
        val size = inputData.getLong(KEY_SIZE, -1L).takeIf { it > 0 }
        val sha = inputData.getString(KEY_SHA)
        val destination = File(models.modelDirectory(), fileName)

        setForeground(notification(0))
        val result = CompletableDeferred<Boolean>()
        engine.start(url, destination, size, sha, { result.complete(true) }, { result.complete(false) })

        var lastProgress = -1
        engine.state.takeWhile { !result.isCompleted }.collect { state ->
            when (state) {
                is DownloadState.Downloading -> {
                    val percent = if (state.total > 0) (state.bytes * 100 / state.total).toInt() else -1
                    if (percent != lastProgress) {
                        lastProgress = percent
                        setProgress(workDataOf(KEY_PROGRESS to percent))
                        setForeground(notification(percent))
                    }
                }
                is DownloadState.Failed -> result.complete(false)
                else -> Unit
            }
        }

        return if (runCatching { result.await() }.getOrDefault(false)) {
            models.refresh()
            Result.success()
        } else {
            // Pausing on timeout keeps the .part file; WorkManager reschedules.
            engine.pause()
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    private fun notification(percent: Int): ForegroundInfo {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.download_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }
        val title = context.getString(R.string.download_notification_title)
        val text = if (percent in 0..100) "$percent%" else context.getString(R.string.download_notification_body)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(title)
            .setContentText(text)
            .setProgress(100, percent.coerceAtLeast(0), percent < 0)
            .setOngoing(true)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification)
    }

    companion object {
        const val KEY_URL = "url"
        const val KEY_FILE = "file"
        const val KEY_SIZE = "size"
        const val KEY_SHA = "sha"
        const val KEY_PROGRESS = "progress"
        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 1201

        /** Input data for one model download. */
        fun input(url: String, fileName: String, size: Long, sha: String?): Data =
            workDataOf(KEY_URL to url, KEY_FILE to fileName, KEY_SIZE to size, KEY_SHA to sha)
    }
}
