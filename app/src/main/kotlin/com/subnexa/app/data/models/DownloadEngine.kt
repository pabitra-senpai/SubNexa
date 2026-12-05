package com.subnexa.app.data.models

import com.subnexa.app.di.DownloadClient
import com.subnexa.app.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlin.math.min
import kotlin.random.Random
import javax.inject.Inject
import javax.inject.Singleton

/** Download states shared by model downloads and app updates (B6). */
sealed interface DownloadState {
    data object Idle : DownloadState
    data object Queued : DownloadState
    data class Downloading(val bytes: Long, val total: Long, val bytesPerSecond: Long) : DownloadState
    data object Paused : DownloadState
    data object Verifying : DownloadState
    data object Installed : DownloadState
    data class Failed(val reason: String, val retryable: Boolean) : DownloadState
    data object Cancelled : DownloadState
}

/** Result of a completed download. */
data class DownloadResult(val file: File, val size: Long, val sha256: String)

/** Streaming, resumable, verified downloader used by models and updates. */
@Singleton
class DownloadEngine @Inject constructor(
    @DownloadClient private val client: OkHttpClient,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
    @ApplicationScope private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val state: StateFlow<DownloadState> = _state.asStateFlow()

    @Volatile
    private var activeJob: Job? = null

    /** Starts a download; calling again replaces any active download. */
    fun start(
        url: String,
        destination: File,
        expectedSize: Long?,
        sha256: String?,
        onComplete: (DownloadResult) -> Unit,
        onError: (String) -> Unit,
        onProgress: (bytes: Long, total: Long, bytesPerSecond: Long) -> Unit = { _, _, _ -> }
    ) {
        activeJob?.cancel()
        activeJob = launchOnDispatcher {
            runCatching { perform(url, destination, expectedSize, sha256, onProgress) }
                .onSuccess { onComplete(it) }
                .onFailure { error ->
                    if (error is CancellationException) {
                        _state.value = DownloadState.Cancelled
                    } else {
                        _state.value = DownloadState.Failed(
                            error.message ?: "Download failed", error !is IllegalArgumentException
                        )
                        onError(error.message ?: "Download failed")
                    }
                }
        }
    }

    private fun launchOnDispatcher(block: suspend () -> Unit): Job =
        scope.launch(dispatcher) { block() }

    /** Pauses the active download, keeping the `.part` file. */
    fun pause() {
        activeJob?.cancel()
        activeJob = null
        _state.value = DownloadState.Paused
    }

    /** Cancels the active download: the `.part` file is kept for a later retry. */
    fun cancel() {
        activeJob?.cancel()
        activeJob = null
        _state.value = DownloadState.Cancelled
    }

    /** State reset when a new target is selected. */
    fun reset() { _state.value = DownloadState.Idle }

    private suspend fun perform(
        url: String,
        destination: File,
        expectedSize: Long?,
        sha256: String?,
        onProgress: (bytes: Long, total: Long, bytesPerSecond: Long) -> Unit
    ): DownloadResult = withContext(dispatcher) {
        val part = File(destination.parentFile, "${destination.name}.part")
        destination.parentFile?.mkdirs()
        var responseCode = 0
        var attempt = 0
        var lastError: Throwable? = null

        while (isActive && attempt < 4) {
            try {
                val offset = if (part.exists()) part.length() else 0L
                val requestBuilder = Request.Builder().url(url)
                if (offset > 0) requestBuilder.header("Range", "bytes=$offset-")
                client.newCall(requestBuilder.build()).execute().use { response ->
                    responseCode = response.code
                    if (responseCode == 416) {
                        // The server says the range cannot be satisfied: restart.
                        part.delete()
                        continue
                    }
                    if (responseCode !in 200..299) throw IOException("HTTP $responseCode")
                    val body = response.body ?: throw IOException("Empty response body")
                    val append = responseCode == 206
                    if (!append && offset > 0) part.delete()
                    val contentLength = body.contentLength()
                    val total = if (append && contentLength > 0) offset + contentLength
                    else expectedSize ?: if (contentLength > 0) contentLength else -1L

                    val digest = MessageDigest.getInstance("SHA-256")
                    if (append && part.exists()) {
                        part.inputStream().use { existing ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = existing.read(buffer)
                                if (read < 0) break
                                digest.update(buffer, 0, read)
                            }
                        }
                    }
                    val stream = body.byteStream()
                    var bytes = if (append && part.exists()) part.length() else 0L
                    var lastReport = System.currentTimeMillis()
                    var windowBytes = 0L

                    RandomAccessFile(part, "rws").use { file ->
                        if (append && part.exists()) file.seek(part.length())
                        val buffer = ByteArray(64 * 1024)
                        while (isActive) {
                            val read = stream.read(buffer)
                            if (read < 0) break
                            if (read == 0) continue
                            file.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            bytes += read
                            windowBytes += read
                            val now = System.currentTimeMillis()
                            if (now - lastReport >= 250) {
                                val speed = windowBytes * 1000 / min(now - lastReport, 1L)
                                _state.value = DownloadState.Downloading(bytes, total, speed)
                                onProgress(bytes, total, speed)
                                lastReport = now
                                windowBytes = 0
                            }
                        }
                    }
                    if (!isActive) throw CancellationException()

                    val actual = part.length()
                    if (expectedSize != null && actual != expectedSize) {
                        throw IOException("Downloaded size does not match the manifest")
                    }
                    _state.value = DownloadState.Verifying
                    val hash = digest.digest().joinToString("") { "%02x".format(it) }
                    if (sha256 != null && !hash.equals(sha256, ignoreCase = true)) {
                        part.delete()
                        throw IllegalArgumentException("Checksum mismatch")
                    }
                    if (!part.renameTo(destination)) {
                        if (destination.exists() && destination.delete()) {
                            check(part.renameTo(destination)) { "Could not install the downloaded file" }
                        } else {
                            throw IOException("Could not install the downloaded file")
                        }
                    }
                    _state.value = DownloadState.Installed
                    return@withContext DownloadResult(destination, actual, hash)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: IOException) {
                lastError = error
                attempt++
                if (attempt < 4) {
                    val backoff = 500L * (1 shl (attempt - 1)) + Random.nextLong(0, 250)
                    delay(backoff)
                }
            }
        }
        throw lastError ?: IOException("Download failed (HTTP $responseCode)")
    }
}
