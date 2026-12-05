package com.subnexa.app.data.update

import kotlinx.serialization.Serializable

/** One variant APK listed in update.json. */
@Serializable
data class VariantAsset(val file: String, val sha256: String, val size: Long)

/** Payload of `update.json` published with every GitHub Release. */
@Serializable
data class UpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val minVersionCode: Int = 0,
    val notes: String = "",
    val variants: Map<String, VariantAsset> = emptyMap()
)

/** Result of one update check, keeping "no update" distinct from "network failed". */
sealed interface UpdateCheckResult {
    data object UpToDate : UpdateCheckResult
    data class Available(val info: UpdateInfo) : UpdateCheckResult
    data class Failed(val reason: String) : UpdateCheckResult
}

/** States of the updater state machine (B6). */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val percent: Int) : UpdateState
    data object Verifying : UpdateState
    data object ReadyToInstall : UpdateState
    data object NeedsInstallPermission : UpdateState
    data object Installing : UpdateState
    data class Failed(val reason: String) : UpdateState
}

/** Release notes shown once after the app has been updated. */
data class WhatsNew(val versionCode: Int, val notes: String)
