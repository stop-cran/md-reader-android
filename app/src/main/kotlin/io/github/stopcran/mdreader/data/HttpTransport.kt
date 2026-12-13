package io.github.stopcran.mdreader.data

import io.github.stopcran.mdreader.core.DocumentPolicy
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible

data class HttpResult(
    val status: Int,
    val bytes: ByteArray,
    val contentType: String?,
    val etag: String?,
    val lastModified: String?,
)

fun interface HttpTransport {
    fun get(url: String, headers: Map<String, String>): HttpResult

    /** Cancelling the caller must release the network call, not only abandon its result. */
    suspend fun getCancellable(url: String, headers: Map<String, String>): HttpResult =
        runInterruptible(Dispatchers.IO) { get(url, headers) }
}

class UrlConnectionTransport internal constructor(
    private val maximumBytes: Int,
    private val accept: String,
    private val totalTimeoutMs: Long?,
    private val openConnection: (URI) -> HttpURLConnection,
) : HttpTransport {
    constructor(
        maximumBytes: Int = DocumentPolicy.MAX_BYTES,
        accept: String = "text/markdown, text/plain, application/json",
        totalTimeoutMs: Long? = null,
    ) : this(maximumBytes, accept, totalTimeoutMs, { it.toURL().openConnection() as HttpURLConnection })

    override fun get(url: String, headers: Map<String, String>): HttpResult = fetch(url, headers, { false }) {}

    override suspend fun getCancellable(url: String, headers: Map<String, String>): HttpResult {
        val active = AtomicReference<HttpURLConnection?>()
        val cancelled = AtomicBoolean()
        return coroutineScope {
            val call = async(Dispatchers.IO) {
                val result = runCatching { fetch(url, headers, cancelled::get, active::set) }
                // Closing the connection mid-request fails the call, with an IOException or, when it races the JDK's
                // header read, a RuntimeException; report the cancellation instead of either (#60).
                result.exceptionOrNull()?.takeIf { cancelled.get() }?.let {
                    throw CancellationException("Request cancelled", it)
                }
                result.getOrThrow()
            }
            try {
                call.await()
            } catch (cancellation: CancellationException) {
                // Closing the socket unblocks a read that a stalled or trickling server would otherwise hold.
                cancelled.set(true)
                active.get()?.disconnect()
                throw cancellation
            }
        }
    }

    private fun fetch(
        url: String,
        headers: Map<String, String>,
        cancelled: () -> Boolean,
        onConnection: (HttpURLConnection) -> Unit,
    ): HttpResult {
        val deadline = totalTimeoutMs?.let { System.nanoTime() + it * NANOS_PER_MS }
        var current = URI(url)
        repeat(MAX_REDIRECTS + 1) { attempt ->
            require(current.scheme in listOf("http", "https") && current.host != null && current.userInfo == null) {
                "Unsupported redirect URL"
            }
            val connection = openConnection(current)
            onConnection(connection)
            try {
                // A disconnect before connecting does not stop a later connect, so the flag is checked as well.
                ensureActive(cancelled)
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept", accept)
                connection.setRequestProperty("User-Agent", "MD-Reader")
                connection.setRequestProperty("Accept-Encoding", "identity")
                headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
                connection.connect()
                // A disconnect that raced connect may have done nothing. Do not wait for headers in that case.
                ensureActive(cancelled)
                val status = connection.responseCode
                ensureActive(cancelled)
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
                        connection.inputStream.use {
                            DocumentPolicy.readBounded(GuardedInputStream(it, deadline, cancelled), maximumBytes)
                        }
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
        const val NANOS_PER_MS = 1_000_000L
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}

/** The read timeout only measures inactivity; this bounds the whole body transfer and observes cancellation. */
private class GuardedInputStream(
    input: InputStream,
    private val deadline: Long?,
    private val cancelled: () -> Boolean,
) : FilterInputStream(input) {
    override fun read(): Int = bounded { super.read() }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = bounded { super.read(buffer, offset, length) }

    private inline fun bounded(read: () -> Int): Int {
        ensureActive(cancelled)
        if (deadline != null && System.nanoTime() - deadline > 0) {
            throw SocketTimeoutException("Transfer exceeded the time limit")
        }
        return read()
    }
}

private fun ensureActive(cancelled: () -> Boolean) {
    if (cancelled()) throw InterruptedIOException("Download cancelled")
}
