package com.subnexa.app.data.update

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.subnexa.app.BuildConfig
import com.subnexa.app.data.models.DownloadEngine
import com.subnexa.app.data.prefs.SettingsDataStore
import com.subnexa.app.di.IoDispatcher
import com.subnexa.app.di.UpdateDownloader
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.qualifiers.ApplicationScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the update state machine: check, download the matching variant, verify
 * the SHA-256 and signing certificate, then hand the APK to [ApkInstaller].
 */
@Singleton
class UpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val checker: UpdateChecker,
    private val settings: SettingsDataStore,
    @UpdateDownloader private val engine: DownloadEngine,
    private val installer: ApkInstaller,
    private val signatures: SignatureVerifier,
    @IoDispatcher private val dispatcher: CoroutineDispatcher,
    @ApplicationScope private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val _sheetOpen = MutableStateFlow(false)
    val sheetOpen: StateFlow<Boolean> = _sheetOpen.asStateFlow()

    private var pendingFile: File? = null
    private var currentInfo: UpdateInfo? = null

    init {
        scope.launch {
            installer.outcome.collect { outcome ->
                when (outcome) {
                    InstallOutcome.PendingUserAction -> _state.value = UpdateState.Installing
                    InstallOutcome.Success -> {
                        _state.value = UpdateState.Idle
                        _sheetOpen.value = false
                    }
                    is InstallOutcome.Failure -> _state.value = UpdateState.Failed(outcome.reason)
                    InstallOutcome.Idle -> Unit
                }
            }
        }
    }

    /** Checks for a release; automatic checks stay silent on failure. */
    suspend fun check(force: Boolean, userInitiated: Boolean) {
        if (userInitiated) _sheetOpen.value = true
        _state.value = UpdateState.Checking
        val prefs = settings.settings.first()
        when (val result = checker.check(BuildConfig.VERSION_CODE, prefs.updateChannel, force)) {
            is UpdateCheckResult.Available -> {
                currentInfo = result.info
                _state.value = UpdateState.Available(result.info)
                _sheetOpen.value = true
            }
            UpdateCheckResult.UpToDate -> {
                currentInfo = null
                _state.value = UpdateState.UpToDate
                if (userInitiated) _sheetOpen.value = true
            }
            is UpdateCheckResult.Failed -> {
                _state.value = UpdateState.Failed(result.reason)
                if (userInitiated) _sheetOpen.value = true
            }
        }
    }

    /** Downloads the APK for the installed flavor, never another variant. */
    fun download(info: UpdateInfo) {
        currentInfo = info
        val asset = UpdateLogic.assetFor(BuildConfig.VARIANT, info)
        if (asset == null) {
            _state.value = UpdateState.Failed(
                "This release does not include the ${BuildConfig.VARIANT} APK. " +
                    "Download it from GitHub Releases."
            )
            return
        }
        val directory = updateDirectory()
        val target = File(directory, asset.file)
        scope.launch {
            val prefs = settings.settings.first()
            if (prefs.wifiOnly && !onUnmeteredNetwork()) {
                _state.value = UpdateState.Failed(
                    "Connect to Wi-Fi to download the update, or turn off Wi-Fi only in Settings."
                )
                return@launch
            }
            val reusable = withContext(dispatcher) {
                directory.mkdirs()
                directory.listFiles()
                    ?.filter { it.isFile && it.name != target.name }
                    ?.forEach { it.delete() }
                if (target.isFile && target.length() == asset.size &&
                    sha256(target).equals(asset.sha256, ignoreCase = true)
                ) {
                    true
                } else {
                    target.delete()
                    false
                }
            }
            if (reusable) verifyAndReady(target) else startDownload(info, asset, target)
        }
    }

    private fun startDownload(info: UpdateInfo, asset: VariantAsset, target: File) {
        _state.value = UpdateState.Downloading(0)
        val url = UpdateLogic.downloadUrl(BuildConfig.GITHUB_REPO, info, asset)
        engine.start(
            url = url,
            destination = target,
            expectedSize = asset.size,
            sha256 = asset.sha256,
            onComplete = { result -> verifyAndReady(result.file) },
            onError = { reason -> _state.value = UpdateState.Failed(reason) },
            onProgress = { bytes, total, _ ->
                val percent = if (total > 0) (bytes * 100 / total).toInt().coerceIn(0, 100) else 0
                _state.value = UpdateState.Downloading(percent)
            }
        )
    }

    private fun verifyAndReady(file: File) {
        scope.launch {
            _state.value = UpdateState.Verifying
            val matches = withContext(dispatcher) { signatures.matches(file) }
            if (matches) {
                pendingFile = file
                _state.value = UpdateState.ReadyToInstall
            } else {
                file.delete()
                _state.value = UpdateState.Failed(
                    "The downloaded APK is not signed with the same key as this app. " +
                        "Install the official release from GitHub once, then try again."
                )
            }
        }
    }

    /** Starts the system installer, or asks for the unknown-apps permission first. */
    fun install() {
        val file = pendingFile
        if (file == null) {
            _state.value = UpdateState.Failed("Download the update first.")
            return
        }
        if (!installer.canRequestPackageInstalls()) {
            _state.value = UpdateState.NeedsInstallPermission
            return
        }
        scope.launch {
            currentInfo?.let { settings.setPendingWhatsNew(it.versionCode, it.notes) }
            installer.reset()
            _state.value = UpdateState.Installing
            installer.install(file)
        }
    }

    /** Keeps the offer for later without skipping this version. */
    fun later() {
        _sheetOpen.value = false
    }

    /** Skips this version code until a newer one is published. */
    fun skip() {
        val info = currentInfo ?: return
        scope.launch { settings.skipVersion(info.versionCode) }
        _sheetOpen.value = false
        _state.value = UpdateState.UpToDate
    }

    /** Closes the sheet and clears transient states. */
    fun dismiss() {
        _sheetOpen.value = false
        when (_state.value) {
            is UpdateState.Failed, UpdateState.UpToDate -> _state.value = UpdateState.Idle
            else -> Unit
        }
    }

    /** Retries a failed download, or re-checks after a network failure. */
    fun retry() {
        val info = currentInfo
        if (info != null) {
            download(info)
        } else {
            scope.launch { check(force = true, userInitiated = true) }
        }
    }

    /** Release notes waiting for the first launch after an update. */
    suspend fun pendingWhatsNew(): WhatsNew? {
        val prefs = settings.settings.first()
        if (prefs.pendingWhatsNewCode != BuildConfig.VERSION_CODE) return null
        if (prefs.pendingWhatsNewNotes.isBlank()) return null
        return WhatsNew(prefs.pendingWhatsNewCode, prefs.pendingWhatsNewNotes)
    }

    /** Clears What's new after it has been shown. */
    suspend fun consumeWhatsNew() = settings.clearPendingWhatsNew()

    private fun sha256(file: File): String = runCatching {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrDefault("")

    private fun updateDirectory(): File = File(context.cacheDir, "updates")

    /** True when the active network is unmetered (Wi-Fi or Ethernet). */
    private fun onUnmeteredNetwork(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
