package com.subnexa.app.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Outcome reported by the PackageInstaller session receiver. */
sealed interface InstallOutcome {
    data object Idle : InstallOutcome
    data object PendingUserAction : InstallOutcome
    data object Success : InstallOutcome
    data class Failure(val reason: String) : InstallOutcome
}

/**
 * Installs a verified APK through a PackageInstaller session. The system always
 * asks for confirmation; SubNexa never installs silently.
 */
@Singleton
class ApkInstaller @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val _outcome = MutableStateFlow<InstallOutcome>(InstallOutcome.Idle)
    val outcome: StateFlow<InstallOutcome> = _outcome.asStateFlow()

    /** True when Android allows this app to request package installs. */
    fun canRequestPackageInstalls(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    /** Writes [apk] into a full-install session and commits it. */
    fun install(apk: File) {
        if (!apk.isFile || apk.length() == 0L) {
            _outcome.value = InstallOutcome.Failure("The downloaded APK is missing. Download it again.")
            return
        }
        if (!canRequestPackageInstalls()) {
            _outcome.value = InstallOutcome.Failure("Allow installs from SubNexa, then try again.")
            return
        }
        runCatching {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL
            ).apply {
                setAppPackageName(context.packageName)
            }
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { output ->
                    apk.inputStream().use { input -> input.copyTo(output) }
                    session.fsync(output)
                }
                val callback = Intent(context, InstallResultReceiver::class.java)
                    .setAction(ACTION_INSTALL_RESULT)
                val flags = PendingIntentFlags.mutableUpdateCurrent()
                val pending = android.app.PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callback,
                    flags
                )
                session.commit(pending.intentSender)
            }
            _outcome.value = InstallOutcome.Idle
        }.onFailure { error ->
            _outcome.value = InstallOutcome.Failure(
                error.message ?: "The installer could not start. Try again."
            )
        }
    }

    /** Called by [InstallResultReceiver] with a PackageInstaller status code. */
    fun onStatus(status: Int, message: String?) {
        _outcome.value = when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> InstallOutcome.PendingUserAction
            PackageInstaller.STATUS_SUCCESS -> InstallOutcome.Success
            PackageInstaller.STATUS_FAILURE_ABORTED ->
                InstallOutcome.Failure("Installation was cancelled.")
            PackageInstaller.STATUS_FAILURE_BLOCKED ->
                InstallOutcome.Failure("Installation was blocked by the system.")
            PackageInstaller.STATUS_FAILURE_CONFLICT ->
                InstallOutcome.Failure(
                    "This APK was signed with a different key than the installed app. " +
                        "Install the release build from GitHub once, then in-app updates will work."
                )
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                InstallOutcome.Failure("This APK is not compatible with this device.")
            PackageInstaller.STATUS_FAILURE_INVALID ->
                InstallOutcome.Failure("The downloaded APK is invalid. Download it again.")
            PackageInstaller.STATUS_FAILURE_STORAGE ->
                InstallOutcome.Failure("Not enough free storage to install the update.")
            else -> InstallOutcome.Failure(
                message?.takeIf { it.isNotBlank() } ?: "Installation failed. Try again."
            )
        }
    }

    /** Clears a previous result before a new install attempt. */
    fun reset() {
        _outcome.value = InstallOutcome.Idle
    }

    companion object {
        const val ACTION_INSTALL_RESULT = "com.subnexa.app.action.INSTALL_RESULT"
    }
}

/** PendingIntent flags kept in one place for API differences. */
internal object PendingIntentFlags {
    fun mutableUpdateCurrent(): Int {
        val base = android.app.PendingIntent.FLAG_UPDATE_CURRENT
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            base or android.app.PendingIntent.FLAG_MUTABLE
        } else {
            base
        }
    }
}
