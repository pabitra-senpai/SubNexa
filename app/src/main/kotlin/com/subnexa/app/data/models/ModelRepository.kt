package com.subnexa.app.data.models

import android.app.ActivityManager
import android.content.Context
import androidx.core.net.toUri
import com.subnexa.app.BuildConfig
import com.subnexa.app.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import javax.inject.Inject
import javax.inject.Singleton

/** One model's state in the UI. */
data class ModelAvailability(
    val entry: ModelEntry,
    val installed: Boolean,
    val sizeOnDisk: Long,
    val recommended: Boolean,
    val allowedByTier: Boolean
)

/** Verifies a model file before it can be loaded (header + exact size). */
object ModelVerifier {
    /** GGML model files start with a magic value; reject anything else. */
    fun hasGgmlHeader(file: File): Boolean = runCatching {
        if (file.length() < 16) return false
        RandomAccessFile(file, "r").use { input ->
            val bytes = ByteArray(4)
            input.readFully(bytes)
            val magic = String(bytes, Charsets.US_ASCII)
            magic == "ggml" || magic == "GGMF" || magic == "GGJT" || magic == "GGUF"
        }
    }.getOrDefault(false)

    /** Full verification: header, size and optional SHA-256. */
    fun verify(file: File, entry: ModelEntry): Boolean {
        if (!hasGgmlHeader(file) || file.length() != entry.sizeBytes) return false
        val expected = entry.sha256 ?: return true
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }.equals(expected, true)
    }
}

/** Manages the model directory, manifest, RAM recommendation and tier limits. */
@Singleton
class ModelRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val manifestSource: AssetModelManifestSource,
    @IoDispatcher private val dispatcher: CoroutineDispatcher
) {
    private val _models = MutableStateFlow<List<ModelAvailability>>(emptyList())
    val models: StateFlow<List<ModelAvailability>> = _models.asStateFlow()

    /** Directory used for models, with an internal fallback when external is unavailable. */
    fun modelDirectory(): File =
        context.getExternalFilesDir("models")?.takeIf { it.canWrite() }
            ?: File(context.filesDir, "models").apply { mkdirs() }

    /** Reloads the manifest and computes installed/recommended flags. */
    suspend fun refresh() = withContext(dispatcher) {
        val manifest = manifestSource.load()
        val ramMb = totalRamMb()
        val freeMb = modelDirectory().freeSpace / (1024 * 1024)
        val recommendedId = recommend(manifest.models, ramMb, freeMb)?.id
        _models.value = manifest.models.map { entry ->
            val file = File(modelDirectory(), entry.fileName)
            ModelAvailability(
                entry = entry,
                installed = file.exists() && ModelVerifier.hasGgmlHeader(file) && file.length() == entry.sizeBytes,
                sizeOnDisk = if (file.exists()) file.length() else 0,
                recommended = entry.id == recommendedId,
                allowedByTier = tierAllows(entry)
            )
        }
    }

    /** Picks the best model that fits RAM and free storage. */
    fun recommend(entries: List<ModelEntry>, ramMb: Int, freeMb: Long): ModelEntry? {
        val tierMax = when (BuildConfig.VARIANT) {
            "lite" -> 1
            "standard" -> 2
            else -> 3
        }
        val rank = mapOf("lite" to 1, "standard" to 2, "pro" to 3)
        return entries
            .filter { (rank[it.tier] ?: 3) <= tierMax }
            .filter { it.minRamMb <= ramMb }
            .filter { it.sizeBytes <= freeMb * 1024 * 1024 / 10 * 8 } // need 1.2x free space
            .maxByOrNull { rank[it.tier] ?: 0 }
            ?: entries.filter { it.minRamMb <= ramMb }.minByOrNull { it.sizeBytes }
    }

    /** Blocking a model that exceeds RAM, with a plain explanation. */
    fun isRamSufficient(entry: ModelEntry): Boolean = entry.minRamMb <= totalRamMb()

    /** Total device RAM in megabytes. */
    fun totalRamMb(): Int {
        val info = android.app.ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.getMemoryInfo(info)
        return (info.totalMem / (1024 * 1024)).toInt()
    }

    /** Imports a local `.bin` file into the model directory after a header check. */
    suspend fun importLocal(uri: String, entry: ModelEntry): Boolean = withContext(dispatcher) {
        val target = File(modelDirectory(), entry.fileName)
        val source = context.contentResolver.openInputStream(uri.toUri()) ?: return@withContext false
        val temp = File(target.parentFile, "${target.name}.part")
        source.use { input ->
            temp.outputStream().buffered().use { output -> input.copyTo(output) }
        }
        if (!ModelVerifier.verify(temp, entry)) {
            temp.delete()
            return@withContext false
        }
        if (temp.exists() && !temp.renameTo(target)) {
            target.delete()
            temp.renameTo(target)
        }
        refresh()
        true
    }

    /** Deletes an installed model. */
    suspend fun delete(entry: ModelEntry) = withContext(dispatcher) {
        File(modelDirectory(), entry.fileName).delete()
        File(modelDirectory(), "${entry.fileName}.part").delete()
        refresh()
    }

    /** Bytes used by installed and partial models. */
    suspend fun storageUsed(): Long = withContext(dispatcher) {
        modelDirectory().listFiles()?.sumOf { it.length() } ?: 0L
    }

    /** Clears stale partial files, keeping active downloads untouched. */
    suspend fun cleanPartials(activeNames: Set<String>) = withContext(dispatcher) {
        modelDirectory().listFiles()?.filter { it.name.endsWith(".part") && it.name !in activeNames }
            ?.forEach { it.delete() }
    }

    private fun tierAllows(entry: ModelEntry): Boolean {
        val max = BuildConfig.MAX_MODEL_TIER
        val rank = mapOf("tiny" to 1, "base" to 1, "small" to 2, "medium" to 3, "large-v3-turbo" to 3)
        return (rank[entry.id.substringBefore('-')] ?: rank[entry.tier] ?: 1) <=
            (rank[max] ?: 3)
    }
}
