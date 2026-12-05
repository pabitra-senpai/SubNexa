package com.subnexa.app.data.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** Captures and caches one thumbnail per project; path is stored in the database. */
interface ThumbnailSource {
    suspend fun capture(projectId: Long, videoUri: String): String?
}

/** MediaMetadataRetriever thumbnail, written as JPEG into app storage. */
class MediaThumbnailer @Inject constructor(
    @ApplicationContext private val context: Context
) : ThumbnailSource {
    override suspend fun capture(projectId: Long, videoUri: String): String? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, videoUri.toUri())
            val frame: Bitmap? = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            if (frame == null) return@withContext null
            val directory = File(context.filesDir, "thumbnails").apply { mkdirs() }
            val file = File(directory, "$projectId.jpg")
            file.outputStream().use { out -> frame.compress(Bitmap.CompressFormat.JPEG, 85, out) }
            frame.recycle()
            file.absolutePath
        } catch (_: Exception) {
            null
        } finally {
            retriever.release()
        }
    }

    /** Deletes cached files for projects that no longer exist. */
    suspend fun clean(validPaths: Set<String>) = withContext(Dispatchers.IO) {
        val directory = File(context.filesDir, "thumbnails")
        directory.listFiles()?.forEach { file ->
            if (file.absolutePath !in validPaths) file.delete()
        }
    }
}
