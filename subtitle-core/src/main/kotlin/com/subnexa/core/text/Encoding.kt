package com.subnexa.core.text

/** Encoding detected from a byte-order mark or content. */
enum class TextEncoding { UTF_8, UTF_8_BOM, UTF_16LE, UTF_16BE, WINDOWS_1252 }

/** Decoded text plus the encoding chosen, so the UI can offer an override. */
data class DecodedText(val text: String, val encoding: TextEncoding, val confidence: String)

private fun startsWith(bytes: ByteArray, signature: ByteArray): Boolean =
    bytes.size >= signature.size && signature.indices.all { bytes[it] == signature[it] }

/**
 * Detects UTF-8, UTF-8 BOM and UTF-16 BOMs; otherwise falls back to Windows-1252.
 * A fallback is always reported as low confidence so the person can pick another.
 */
fun decodeSubtitleBytes(bytes: ByteArray): DecodedText = when {
    startsWith(bytes, byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())) ->
        DecodedText(String(bytes, 3, bytes.size - 3, Charsets.UTF_8), TextEncoding.UTF_8_BOM, "high")

    startsWith(bytes, byteArrayOf(0xFF.toByte(), 0xFE.toByte())) ->
        DecodedText(String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE), TextEncoding.UTF_16LE, "high")

    startsWith(bytes, byteArrayOf(0xFE.toByte(), 0xFF.toByte())) ->
        DecodedText(String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE), TextEncoding.UTF_16BE, "high")

    else -> if (isValidUtf8(bytes)) {
        DecodedText(String(bytes, Charsets.UTF_8), TextEncoding.UTF_8, "medium")
    } else {
        DecodedText(String(bytes, charsetsFor1252()), TextEncoding.WINDOWS_1252, "low")
    }
}

/** Strict UTF-8 validation; the default decoder silently replaces malformed bytes. */
private fun isValidUtf8(bytes: ByteArray): Boolean {
    val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
        .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
    return runCatching { decoder.decode(java.nio.ByteBuffer.wrap(bytes)).toString() }.isSuccess
}

/** Windows-1252 is available on the JVM; isolated for testability. */
internal fun charsetsFor1252(): java.nio.charset.Charset =
    java.nio.charset.Charset.forName("windows-1252")

/** Adds a UTF-8 BOM to text when requested by export settings. */
fun withBom(text: String, enabled: Boolean): String =
    if (enabled) "\uFEFF$text" else text
