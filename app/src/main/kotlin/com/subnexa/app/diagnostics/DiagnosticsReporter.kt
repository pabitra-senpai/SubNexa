package com.subnexa.app.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.StatFs
import com.subnexa.app.BuildConfig
import com.subnexa.app.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Builds the user-initiated diagnostic report; never includes video names or paths. */
@Singleton
class DiagnosticsReporter @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /** Plain-text report with version, device, memory, storage and the log tail. */
    fun buildReport(): String {
        val memory = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
            ?.getMemoryInfo(memory)
        val stat = StatFs(context.filesDir.path)
        val freeMb = stat.availableBytes / (1024 * 1024)
        val totalMb = stat.totalBytes / (1024 * 1024)
        val versionName = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "unknown"

        val header = buildString {
            appendLine("SubNexa diagnostic report")
            appendLine("App version: $versionName (${BuildConfig.VERSION_CODE})")
            appendLine("Variant: ${BuildConfig.VARIANT} (${BuildConfig.BUILD_TYPE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
            appendLine("RAM: ${memory.totalMem / (1024 * 1024)} MB (available ${memory.availMem / (1024 * 1024)} MB)")
            appendLine("Storage: ${freeMb} MB free of ${totalMb} MB")
            appendLine("No video names, URIs or file paths are included.")
            appendLine()
            appendLine("--- log ---")
        }
        return header + DiagnosticLog.read(context)
    }

    /** Opens the Android share sheet with the report as text. */
    fun share(report: String = buildReport()) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.diagnostics_subject))
            putExtra(Intent.EXTRA_TEXT, report)
        }
        val chooser = Intent.createChooser(send, context.getString(R.string.diagnostics_share))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(chooser) }
    }
}
