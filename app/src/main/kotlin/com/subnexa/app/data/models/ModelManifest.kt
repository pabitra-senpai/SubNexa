package com.subnexa.app.data.models

import android.content.Context
import com.subnexa.app.BuildConfig
import com.subnexa.app.di.DownloadClient
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/** One downloadable Whisper model entry (F5). */
@Serializable
data class ModelEntry(
    val id: String,
    val name: String,
    val fileName: String,
    val url: String,
    val sizeBytes: Long,
    val sha256: String? = null,
    val minRamMb: Int,
    val quality: String,
    val speed: String,
    val tier: String,
    val notes: String
)

/** Manifest wrapper; a higher version replaces the bundled copy. */
@Serializable
data class ModelManifestData(
    val version: Int = 1,
    val updatedAt: String = "",
    val models: List<ModelEntry> = emptyList()
)

/** Loads the bundled manifest and an optional newer remote copy. */
interface ModelManifestSource {
    suspend fun load(): ModelManifestData
    val remoteUrl: String
}

/** Bundled assets plus `raw.githubusercontent.com/<subnexa.githubRepo>/main/models.json`. */
@Singleton
class AssetModelManifestSource @Inject constructor(
    @ApplicationContext private val context: Context,
    @DownloadClient private val client: OkHttpClient
) : ModelManifestSource {
    private val json = Json { ignoreUnknownKeys = true }
    override val remoteUrl: String =
        "https://raw.githubusercontent.com/${BuildConfig.GITHUB_REPO}/main/models.json"

    override suspend fun load(): ModelManifestData = withContext(Dispatchers.IO) {
        val bundled = bundled()
        val remote = try {
            val request = Request.Builder().url(remoteUrl).build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
        } catch (_: Exception) {
            null
        }
        if (remote != null) mergeRemote(bundled, remote) else bundled
    }

    /** Reads the offline copy shipped in assets. */
    fun bundled(): ModelManifestData = runCatching {
        context.assets.open("models.json").bufferedReader().use { it.readText() }
            .let { json.decodeFromString<ModelManifestData>(it) }
    }.getOrDefault(ModelManifestData())

    /** Parses a remote manifest; rejects invalid or older copies. */
    fun mergeRemote(local: ModelManifestData, remoteText: String): ModelManifestData {
        val remote = runCatching { json.decodeFromString<ModelManifestData>(remoteText) }.getOrNull()
            ?: return local
        if (remote.version <= local.version || remote.models.isEmpty()) return local
        return remote
    }
}
