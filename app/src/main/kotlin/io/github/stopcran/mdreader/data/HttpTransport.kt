package io.github.stopcran.mdreader.data

import io.github.stopcran.mdreader.core.DocumentPolicy
import java.net.HttpURLConnection
import java.net.URI
import java.io.IOException

data class HttpResult(
    val status: Int,
    val bytes: ByteArray,
    val contentType: String?,
    val etag: String?,
    val lastModified: String?,
)

fun interface HttpTransport {
    fun get(url: String, headers: Map<String, String>): HttpResult
}

class UrlConnectionTransport(
    private val maximumBytes: Int = DocumentPolicy.MAX_BYTES,
    private val accept: String = "text/markdown, text/plain, application/json",
) : HttpTransport {
    override fun get(url: String, headers: Map<String, String>): HttpResult {
        var current = URI(url)
        repeat(MAX_REDIRECTS + 1) { attempt ->
            require(current.scheme in listOf("http", "https") && current.host != null && current.userInfo == null) {
                "Unsupported redirect URL"
            }
            val connection = current.toURL().openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept", accept)
                connection.setRequestProperty("User-Agent", "MD-Reader")
                connection.setRequestProperty("Accept-Encoding", "identity")
                headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
                val status = connection.responseCode
                if (status in REDIRECTS) {
                    require(attempt < MAX_REDIRECTS) { "Too many redirects" }
                    val next = current.resolve(requireNotNull(connection.getHeaderField("Location")) {
                        "Redirect location is missing"
                    })
                    require(current.scheme != "https" || next.scheme == "https") { "Insecure redirect" }
                    current = next
                } else {
                    require(connection.contentLengthLong <= maximumBytes) {
                        "Document exceeds the size limit"
                    }
                    val bytes = if (status == HttpURLConnection.HTTP_OK) {
                        connection.inputStream.use { DocumentPolicy.readBounded(it, maximumBytes) }
                    } else {
                        byteArrayOf()
                    }
                    val expected = connection.contentLengthLong
                    if (status == HttpURLConnection.HTTP_OK && expected >= 0 && bytes.size.toLong() != expected) {
                        throw IOException("Truncated response: expected $expected bytes, received ${bytes.size}")
                    }
                    return HttpResult(status, bytes, connection.contentType,
                        connection.getHeaderField("ETag"), connection.getHeaderField("Last-Modified"))
                }
            } finally {
                connection.disconnect()
            }
        }
        error("Redirect limit exceeded")
    }

    private companion object {
        const val TIMEOUT_MS = 15_000
        const val MAX_REDIRECTS = 5
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}
