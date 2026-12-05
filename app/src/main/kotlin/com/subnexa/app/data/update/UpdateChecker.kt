package com.subnexa.app.data.update

import com.subnexa.app.BuildConfig
import com.subnexa.app.data.prefs.SettingsDataStore
import com.subnexa.app.di.DownloadClient
import com.subnexa.app.di.IoDispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/** Pure version logic, unit-testable without Android. */
object UpdateLogic {
    /** True when [remote] is newer than [installed] and not skipped. */
    fun isNewer(remote: Int, installed: Int, skipped: Int?): Boolean =
        remote > installed && remote != skipped

    /** True when the installed version is below the minimum supported code. */
    fun isBelowMinimum(installed: Int, minimum: Int): Boolean = installed < minimum

    /** Parses `1.2.0-beta.3` into its numeric components. */
    fun parseVersionName(name: String): VersionParts? {
        val regex = Regex("""(\d+)\.(\d+)\.(\d+)(?:-beta\.(\d+))?""")
        val match = regex.matchEntire(name.removePrefix("v")) ?: return null
        return VersionParts(
            major = match.groupValues[1].toInt(),
            minor = match.groupValues[2].toInt(),
            patch = match.groupValues[3].toInt(),
            beta = match.groupValues[4].toIntOrNull()
        )
    }

    /** Stable version code from the documented formula. */
    fun versionCode(parts: VersionParts): Int {
        val base = parts.major * 10_000 + parts.minor * 100 + parts.patch
        return if (parts.beta != null) base * 100 + parts.beta else base
    }

    /** The APK for the installed flavor; never silently install a different variant. */
    fun assetFor(variant: String, info: UpdateInfo): VariantAsset? = info.variants[variant]

    /** Direct download URL for one release asset. */
    fun downloadUrl(repo: String, info: UpdateInfo, asset: VariantAsset): String =
        "https://github.com/$repo/releases/download/v${info.versionName}/${asset.file}"
}

/** Parsed version name components. */
data class VersionParts(val major: Int, val minor: Int, val patch: Int, val beta: Int?)

@Serializable
private data class GithubRelease(val tag_name: String, val assets: List<GithubAsset> = emptyList())

@Serializable
private data class GithubAsset(val name: String, val browser_download_url: String)

/** Fetches, parses, caches and compares release metadata. */
@Singleton
class UpdateChecker @Inject constructor(
    @DownloadClient private val client: OkHttpClient,
    private val settings: SettingsDataStore,
    @IoDispatcher private val dispatcher: CoroutineDispatcher
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Stable check URL; no API token and no API rate limit. */
    val stableUrl: String =
        "https://github.com/${BuildConfig.GITHUB_REPO}/releases/latest/download/update.json"

    /** Beta channel reads the public releases API without a token embedded in the app. */
    val betaUrl: String =
        "https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases?per_page=5"

    /**
     * Returns an update when one is newer than [installedCode] and not skipped.
     * Checks are throttled to once per 12 hours unless [force] is true; the last
     * successful payload is reused during the throttle window.
     */
    suspend fun check(installedCode: Int, channel: String, force: Boolean): UpdateCheckResult =
        withContext(dispatcher) {
            val prefs = settings.settings.first()
            val now = System.currentTimeMillis()
            if (!force && now - prefs.lastUpdateCheckMs < TWELVE_HOURS) {
                return@withContext fromJson(prefs.cachedUpdateJson, installedCode, prefs.skippedVersionCode)
            }
            settings.setLastUpdateCheck(now)

            val raw = when (channel) {
                "beta" -> fetchBetaJson()
                else -> getJson(stableUrl)
            } ?: return@withContext UpdateCheckResult.Failed(
                "Could not reach GitHub. Check your connection and try again."
            )

            val info = runCatching { json.decodeFromString<UpdateInfo>(raw) }.getOrNull()
                ?: return@withContext UpdateCheckResult.Failed(
                    "The update manifest could not be read."
                )

            settings.setCachedUpdate(json.encodeToString(info))
            val skipped = settings.skippedVersionCode()
            if (UpdateLogic.isNewer(info.versionCode, installedCode, skipped)) {
                UpdateCheckResult.Available(info)
            } else {
                UpdateCheckResult.UpToDate
            }
        }

    private fun fromJson(raw: String, installed: Int, skipped: Int): UpdateCheckResult {
        if (raw.isBlank()) return UpdateCheckResult.UpToDate
        val info = runCatching { json.decodeFromString<UpdateInfo>(raw) }.getOrNull()
            ?: return UpdateCheckResult.UpToDate
        return if (UpdateLogic.isNewer(info.versionCode, installed, skipped)) {
            UpdateCheckResult.Available(info)
        } else {
            UpdateCheckResult.UpToDate
        }
    }

    private fun fetchBetaJson(): String? {
        val body = getJson(betaUrl) ?: return null
        val releases = runCatching {
            json.decodeFromString<List<GithubRelease>>(body)
        }.getOrNull() ?: return null
        val newest = releases.firstOrNull { release ->
            UpdateLogic.parseVersionName(release.tag_name)?.beta != null
        } ?: releases.firstOrNull() ?: return null
        val asset = newest.assets.firstOrNull { it.name == "update.json" } ?: return null
        return getJson(asset.browser_download_url)
    }

    private fun getJson(url: String): String? = runCatching {
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        client.newCall(request).execute().use { response ->
            if (response.isSuccessful) response.body?.string() else null
        }
    }.getOrNull()

    companion object {
        private const val TWELVE_HOURS = 12 * 60 * 60 * 1000L
    }
}
