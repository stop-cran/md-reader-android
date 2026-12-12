package io.github.stopcran.mdreader.core

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.net.HttpURLConnection

object DocumentPolicy {
    const val MAX_BYTES = 10 * 1024 * 1024
    private const val BUFFER_BYTES = 8192
    private const val FIRST_PRINTABLE = 32
    private const val COMMENT_START_LENGTH = 4
    private const val COMMENT_END_LENGTH = 3
    private val UTF8_BOM = listOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private val HTML_ROOT = Regex("""(?is)(<!doctype\s+html|<html\b|<head\b|<body\b)""")

    fun readBounded(input: InputStream, maximum: Int = MAX_BYTES): ByteArray {
        require(maximum > 0)
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_BYTES)
        var count = input.read(buffer)
        while (count != -1) {
            require(output.size().toLong() + count <= maximum) { "Document exceeds the size limit" }
            output.write(buffer, 0, count)
            count = input.read(buffer)
        }
        return output.toByteArray()
    }

    fun decode(bytes: ByteArray, contentType: String? = null): String {
        require(bytes.size <= MAX_BYTES) { "Document exceeds the size limit" }
        val mime = contentType?.substringBefore(';')?.trim()?.lowercase()
        require(mime == null || mime in setOf(
            "text/plain", "text/markdown", "text/x-markdown", "application/octet-stream",
        )) { "Response is not Markdown text" }
        val offset = if (bytes.take(UTF8_BOM.size) == UTF8_BOM) UTF8_BOM.size else 0
        val text = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
        require(text.none { it == '\u0000' || (it.code < FIRST_PRINTABLE && it !in "\t\r\n") }) {
            "Document contains binary data"
        }
        require(!isHtmlPage(text)) {
            "Response is an HTML page, not Markdown"
        }
        return text
    }

    private fun isHtmlPage(text: String): Boolean {
        var offset = 0
        while (true) {
            while (offset < text.length && text[offset].isWhitespace()) offset++
            if (!text.startsWith("<!--", offset)) break
            val end = text.indexOf("-->", offset + COMMENT_START_LENGTH)
            if (end == -1) return false
            offset = end + COMMENT_END_LENGTH
        }
        return HTML_ROOT.matchAt(text, offset) != null
    }
}

data class StoredMetadata(
    val identity: String,
    val fetchedAt: Long,
    val etag: String?,
    val lastModified: String?,
    val size: Long,
)

enum class RefreshDecision { REPLACE, KEEP, REVALIDATE }

object StorePolicy {
    fun refresh(status: Int, hasStoredCopy: Boolean, validDocument: Boolean): RefreshDecision = when {
        status == HttpURLConnection.HTTP_NOT_MODIFIED && hasStoredCopy -> RefreshDecision.REVALIDATE
        status == HttpURLConnection.HTTP_OK && validDocument -> RefreshDecision.REPLACE
        else -> RefreshDecision.KEEP
    }
}
