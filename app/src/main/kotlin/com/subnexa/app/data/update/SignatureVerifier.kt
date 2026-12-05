package com.subnexa.app.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Refuses to hand an APK to the installer when its signing certificate differs
 * from the installed app. A debug build and a release build cannot update each
 * other; that case is surfaced as a signature conflict by [ApkInstaller].
 */
@Singleton
class SignatureVerifier @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /** True when [apk] is signed with the same certificate as the installed app. */
    fun matches(apk: File): Boolean {
        val installed = installedSignerSha256() ?: return false
        val archive = archiveSignerSha256(apk) ?: return false
        return installed.equals(archive, ignoreCase = true)
    }

    /** SHA-256 of the installed app's signer certificate, or null when unavailable. */
    fun installedSignerSha256(): String? = runCatching {
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            signingFlags()
        )
        signers(info).firstOrNull()?.let(::sha256)
    }.getOrNull()

    /** SHA-256 of the first signer certificate inside [apk], or null when unavailable. */
    fun archiveSignerSha256(apk: File): String? = runCatching {
        if (!apk.isFile || apk.length() == 0L) return@runCatching null
        val info = context.packageManager.getPackageArchiveInfo(apk.absolutePath, signingFlags())
            ?: return@runCatching null
        signers(info).firstOrNull()?.let(::sha256)
    }.getOrNull()

    private fun signingFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Array<Signature> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signing = info.signingInfo ?: return emptyArray()
            return signing.apkContentsSigners
        }
        return info.signatures ?: emptyArray()
    }

    private fun sha256(signature: Signature): String =
        MessageDigest.getInstance("SHA-256")
            .digest(signature.toByteArray())
            .joinToString("") { "%02x".format(it) }
}
