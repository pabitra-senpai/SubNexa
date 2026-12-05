package com.subnexa.app.feature.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.subnexa.app.BuildConfig
import com.subnexa.core.format.SubtitleFormat
import com.subnexa.core.format.SubtitleWriter
import com.subnexa.core.format.WriteOptions
import com.subnexa.core.model.SubtitleDocument
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** Writes exports through SAF and prepares sharing intents through a FileProvider. */
class ExportService @Inject constructor(@ApplicationContext private val context: Context) {
    private val authority: String = "${BuildConfig.APPLICATION_ID}.fileprovider"

    /** Writes the serialized document to a URI obtained from ACTION_CREATE_DOCUMENT. */
    suspend fun saveTo(uri: Uri, document: SubtitleDocument, format: SubtitleFormat, options: WriteOptions) =
        withContext(Dispatchers.IO) {
            val bytes = SubtitleWriter.write(document, format, options).toByteArray(Charsets.UTF_8)
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: throw IllegalStateException("Cannot write to the selected location")
        }

    /** Writes a cache file and returns an ACTION_SEND intent with a temporary read grant. */
    suspend fun share(document: SubtitleDocument, format: SubtitleFormat): Intent = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "exports").apply { mkdirs() }
        val extension = format.name.lowercase()
        val file = File(directory, "subnexa-export.$extension")
        val bytes = SubtitleWriter.write(document, format, WriteOptions()).toByteArray(Charsets.UTF_8)
        file.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(context, authority, file)
        Intent(Intent.ACTION_SEND).apply {
            type = when (format) {
                SubtitleFormat.JSON -> "application/json"
                else -> "text/plain"
            }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
