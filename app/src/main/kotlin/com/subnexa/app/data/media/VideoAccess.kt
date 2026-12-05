package com.subnexa.app.data.media

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import androidx.core.net.toUri
import com.subnexa.app.data.repo.VideoAccessChecker
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject

/** True when a previously stored video URI can still be opened. */
class AndroidVideoAccessChecker @Inject constructor(
    @ApplicationContext private val context: Context
) : VideoAccessChecker {
    override fun canRead(uri: String): Boolean {
        if (uri.isBlank()) return false
        return try {
            val parsed: Uri = uri.toUri()
            when (parsed.scheme) {
                "file" -> File(parsed.path ?: return false).exists()
                else -> {
                    val persisted = context.contentResolver.persistedUriPermissions.any {
                        it.uri == parsed && it.isReadPermission
                    }
                    if (persisted) return true
                    // A Photo Picker URI may remain readable without a persisted
                    // grant. Probe it without reading media samples.
                    var descriptor: AssetFileDescriptor? = null
                    try {
                        descriptor = context.contentResolver.openAssetFileDescriptor(parsed, "r")
                        descriptor != null
                    } finally {
                        descriptor?.close()
                    }
                }
            }
        } catch (_: Exception) {
            false
        }
    }
}
