package com.subnexa.app.data.media

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Basic information needed to create a project, without reading any video samples. */
data class VideoInfo(val name: String, val durationMs: Long)

/** Abstraction so project logic can be unit-tested without Android. */
interface VideoMetadataReader {
    suspend fun read(uri: String): VideoInfo
}

/** Reads duration and display name through MediaMetadataRetriever / OpenableColumns. */
class AndroidVideoMetadataReader @Inject constructor(
    @ApplicationContext private val context: Context
) : VideoMetadataReader {
    override suspend fun read(uri: String): VideoInfo = withContext(Dispatchers.IO) {
        val parsed = uri.toUri()
        val retriever = android.media.MediaMetadataRetriever()
        val duration = try {
            retriever.setDataSource(context, parsed)
            retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } finally {
            retriever.release()
        }
        VideoInfo(name = displayName(parsed), durationMs = duration)
    }

    private fun displayName(uri: Uri): String {
        val cursor = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        cursor?.use {
            if (it.moveToFirst()) {
                val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) {
                    val name = it.getString(index)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment ?: "video"
    }
}
