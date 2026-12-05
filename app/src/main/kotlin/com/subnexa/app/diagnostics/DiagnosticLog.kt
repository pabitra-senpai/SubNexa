package com.subnexa.app.diagnostics

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Small rolling local log: at most two files of about 512 KB. Messages must not
 * contain video names, URIs or file paths.
 */
object DiagnosticLog {
    private const val MAX_BYTES = 512L * 1024L
    private const val FILE_NAME = "subnexa.log"
    private val executor = Executors.newSingleThreadExecutor()

    /** Appends one line off the main thread. */
    fun append(context: Context, tag: String, message: String) {
        val line = "${timestamp()} $tag: $message\n"
        executor.execute {
            runCatching {
                val file = logFile(context)
                file.parentFile?.mkdirs()
                if (file.length() > MAX_BYTES) rotate(file)
                file.appendText(line)
            }
        }
    }

    /** Reads the current log (used only by a user-initiated share). */
    fun read(context: Context): String = runCatching {
        val current = logFile(context)
        val previous = File(current.parentFile, "$FILE_NAME.1")
        buildString {
            if (previous.isFile) append(previous.readText())
            if (current.isFile) append(current.readText())
        }
    }.getOrDefault("")

    private fun logFile(context: Context): File = File(File(context.filesDir, "logs"), FILE_NAME)

    private fun rotate(file: File) {
        val previous = File(file.parentFile, "$FILE_NAME.1")
        previous.delete()
        file.renameTo(previous)
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
}
