package io.github.stopcran.mdreader.data

import com.sun.net.httpserver.HttpServer
import io.github.stopcran.mdreader.core.DocumentPolicy
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpTransportTest {
    @Test
    fun `transport follows redirects and carries conditional validators`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/redirect") { exchange ->
            exchange.responseHeaders.add("Location", "/document")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/document") { exchange ->
            assertEquals("saved", exchange.requestHeaders.getFirst("If-None-Match"))
            assertEquals("text/markdown, text/plain, application/json", exchange.requestHeaders.getFirst("Accept"))
            exchange.responseHeaders.add("ETag", "saved")
            exchange.sendResponseHeaders(304, -1)
            exchange.close()
        }
        server.start()
        try {
            val response = UrlConnectionTransport().get(
                "http://127.0.0.1:${server.address.port}/redirect", mapOf("If-None-Match" to "saved"),
            )
            assertEquals(304, response.status)
            assertEquals("saved", response.etag)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `image parameters preserve redirects and enforce declared and streamed byte limits`() {
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/redirect") { exchange ->
                exchange.responseHeaders.add("Location", "/image")
                exchange.sendResponseHeaders(302, -1)
                exchange.close()
            }
            server.createContext("/image") { exchange ->
                assertEquals("image/png", exchange.requestHeaders.getFirst("Accept"))
                exchange.sendResponseHeaders(200, 3)
                exchange.responseBody.use { it.write(byteArrayOf(1, 2, 3)) }
            }
            server.createContext("/stream") { exchange ->
                exchange.sendResponseHeaders(200, 0)
                exchange.responseBody.use { it.write(byteArrayOf(1, 2, 3, 4)) }
            }
            server.start()
            try {
                val base = "http://127.0.0.1:${server.address.port}"
                assertEquals(3, UrlConnectionTransport(3, "image/png").get("$base/redirect", emptyMap()).bytes.size)
                assertThrows(IllegalArgumentException::class.java) {
                    UrlConnectionTransport(2, "image/png").get("$base/redirect", emptyMap())
                }
                assertThrows(IllegalArgumentException::class.java) {
                    UrlConnectionTransport(3, "image/png").get("$base/stream", emptyMap())
                }
            } finally {
                server.stop(0)
            }
        }
    @Test
    fun `oversized content length fails before document bytes are accepted`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/large") { exchange ->
            exchange.sendResponseHeaders(200, DocumentPolicy.MAX_BYTES.toLong() + 1)
            exchange.close()
        }
        server.start()
        try {
            assertThrows(IllegalArgumentException::class.java) {
                UrlConnectionTransport().get("http://127.0.0.1:${server.address.port}/large", emptyMap())
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `trickling image body is bounded by total transfer time`() {
        trickle { port, _, _ ->
            val started = System.nanoTime()
            assertThrows(SocketTimeoutException::class.java) {
                UrlConnectionTransport(1_000_000, "image/png", 500).get("http://127.0.0.1:$port/i.png", emptyMap())
            }
            assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) < 5_000)
        }
    }

    @Test
    fun `cancelling a trickling image download closes the connection promptly`() {
        // Early cancellation races the connect; the mid-body case waits until the body is actually streaming.
        trickle { port, _, _ ->
            runBlocking {
                val call = launch(Dispatchers.IO) { download(port) }
                delay(1)
                call.cancel()
                withTimeout(3_000) { call.join() }
            }
        }
        trickle { port, streaming, closed ->
            runBlocking {
                val call = launch(Dispatchers.IO) { download(port) }
                streaming.get(5, TimeUnit.SECONDS)
                delay(200)
                call.cancel()
                withTimeout(3_000) { call.join() }
            }
            assertTrue("Server write did not fail after cancellation", closed.get(3, TimeUnit.SECONDS))
        }
    }

    @Test
    fun `cancelling during connect skips the response header read`() = runBlocking {
        val connection = ConnectingConnection()
        val transport = UrlConnectionTransport(1_000_000, "image/png", null) { connection }
        val call = launch { transport.getCancellable(connection.url.toString(), emptyMap()) }
        try {
            withTimeout(5_000) { connection.connecting.await() }
            call.cancel()
            withTimeout(5_000) { connection.disconnected.await() }
        } finally {
            connection.releaseConnect.countDown()
        }
        withTimeout(5_000) { call.join() }
        assertFalse("Cancellation during connect must skip reading response headers", connection.readHeaders.get())
    }

    @Test
    fun `a disconnect racing the header read reports cancellation`() = runBlocking {
        val connection = RacingConnection()
        val transport = UrlConnectionTransport(1_000_000, "image/png", null) { connection }
        // A detached scope surfaces the call's own outcome instead of failing the test's scope.
        val call = CoroutineScope(Dispatchers.IO).async {
            transport.getCancellable(connection.url.toString(), emptyMap())
        }
        withTimeout(5_000) { connection.readingHeaders.await() }
        call.cancel()
        val failure = withTimeout(5_000) { runCatching { call.await() }.exceptionOrNull() }
        // Without conversion, the RuntimeException becomes the cancelled call's failure.
        assertTrue("Expected cancellation, not $failure", failure is CancellationException)
    }

    @Test
    fun `cancelling a stalled image body unblocks the read and closes the peer connection`() = runBlocking {
        StalledResponse().use { server ->
            val worker = CompletableDeferred<Thread>()
            val transport = UrlConnectionTransport(1_000_000, "image/png", null) {
                worker.complete(Thread.currentThread())
                it.toURL().openConnection(Proxy.NO_PROXY) as HttpURLConnection
            }
            val call = launch { transport.getCancellable(server.url, emptyMap()) }
            val blocked = withTimeoutOrNull(5_000) {
                val thread = worker.await()
                while (!thread.isInSocketBodyRead()) delay(10)
                true
            }
            assertTrue("Worker never blocked in GuardedInputStream.read over Socket\$SocketInputStream.read; " +
                "the JDK socket implementation may have changed", blocked == true)

            val started = System.nanoTime()
            call.cancel()
            val joined = withTimeoutOrNull(3_000) {
                call.join()
                true
            }
            assertTrue(
                "Disconnect did not unblock the body read in under 3 seconds",
                joined == true && System.nanoTime() - started < TimeUnit.SECONDS.toNanos(3),
            )
            assertTrue("Stalled server did not observe a peer close",
                withTimeoutOrNull(3_000) { server.peerClosed.await() } == true)
        }
    }

    private suspend fun download(port: Int) =
        UrlConnectionTransport(1_000_000, "image/png").getCancellable("http://127.0.0.1:$port/i.png", emptyMap())

    /** Sends one byte every 50 ms of a declared 1 MB body: never idle long enough for the read timeout. */
    private fun trickle(block: (Int, CompletableFuture<Unit>, CompletableFuture<Boolean>) -> Unit) {
        ServerSocket(0).use { server ->
            val streaming = CompletableFuture<Unit>()
            val closed = CompletableFuture<Boolean>()
            val thread = Thread {
                try {
                    server.accept().use { socket ->
                        socket.getInputStream().bufferedReader().lineSequence().first { it.isEmpty() }
                        val output = socket.getOutputStream()
                        output.write(("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: 1000000\r\n" +
                            "Connection: close\r\n\r\n").toByteArray())
                        streaming.complete(Unit)
                        repeat(1_000_000) { output.write(0); output.flush(); Thread.sleep(50) }
                    }
                } catch (_: IOException) {
                    closed.complete(true)
                } catch (_: InterruptedException) {
                    closed.complete(false)
                } catch (_: NoSuchElementException) {
                    closed.complete(true)
                }
            }.apply { isDaemon = true; start() }
            try {
                block(server.localPort, streaming, closed)
            } finally {
                thread.interrupt()
            }
        }
    }

    @Test
    fun `premature EOF with a declared length is rejected before returning a document`() {
        ServerSocket(0).use { server ->
            val response = CompletableFuture.runAsync {
                server.accept().use { socket ->
                    val input = socket.getInputStream().bufferedReader()
                    input.lineSequence().first { it.isEmpty() }
                    socket.getOutputStream().write(
                        "HTTP/1.1 200 OK\r\nContent-Length: 100\r\nConnection: close\r\n\r\n# short".toByteArray(),
                    )
                }
            }
            assertThrows(IOException::class.java) {
                UrlConnectionTransport(1024, "image/png")
                    .get("http://127.0.0.1:${server.localPort}/doc.md", emptyMap())
            }
            response.get(10, TimeUnit.SECONDS)
        }
    }
}

private class ConnectingConnection : HttpURLConnection(URI("http://127.0.0.1/image.png").toURL()) {
    val connecting = CompletableDeferred<Unit>()
    val disconnected = CompletableDeferred<Unit>()
    val releaseConnect = CountDownLatch(1)
    val readHeaders = AtomicBoolean()

    override fun connect() {
        connecting.complete(Unit)
        check(releaseConnect.await(10, TimeUnit.SECONDS)) { "Test did not release connect" }
        connected = true
    }

    override fun getResponseCode(): Int {
        if (!connected) connect()
        readHeaders.set(true)
        return HTTP_NOT_MODIFIED
    }

    override fun disconnect() {
        disconnected.complete(Unit)
    }

    override fun usingProxy(): Boolean = false
}

/** Like the JDK, a disconnect while headers are being read fails the read with a RuntimeException. */
private class RacingConnection : HttpURLConnection(URI("http://127.0.0.1/image.png").toURL()) {
    val readingHeaders = CompletableDeferred<Unit>()
    private val disconnected = CountDownLatch(1)

    override fun connect() {
        connected = true
    }

    @Suppress("TooGenericExceptionThrown") // The JDK's own failure type for this race.
    override fun getResponseCode(): Int {
        readingHeaders.complete(Unit)
        check(disconnected.await(10, TimeUnit.SECONDS)) { "Test did not disconnect" }
        throw RuntimeException(NullPointerException("this.http is null"))
    }

    override fun disconnect() {
        disconnected.countDown()
    }

    override fun usingProxy(): Boolean = false
}

private class StalledResponse : AutoCloseable {
    private val listener = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
    private val peer = AtomicReference<Socket?>()
    val url = "http://127.0.0.1:${listener.localPort}/i.png"
    val peerClosed = CompletableDeferred<Boolean>()

    init {
        Thread {
            try {
                listener.accept().use { socket ->
                    peer.set(socket)
                    socket.soTimeout = 10_000
                    val input = socket.getInputStream().bufferedReader()
                    input.lineSequence().first { it.isEmpty() }
                    // This close-delimited body lets the host JDK disconnect during a blocked read.
                    val headers = "HTTP/1.1 200 OK\r\nContent-Type: image/png\r\n" + "Connection: close\r\n\r\n"
                    socket.getOutputStream().apply { write(headers.toByteArray()); flush() }
                    val closed = try {
                        input.read() == -1
                    } catch (failure: SocketException) {
                        // The server keeps its end open until the assertion or teardown.
                        failure.message?.contains("reset", ignoreCase = true) == true
                    }
                    peerClosed.complete(closed)
                }
            } catch (failure: IOException) {
                peerClosed.completeExceptionally(failure)
            } catch (failure: NoSuchElementException) {
                peerClosed.completeExceptionally(failure)
            }
        }.apply { isDaemon = true; start() }
    }

    override fun close() {
        listener.close()
        peer.get()?.close()
    }
}

private fun Thread.isInSocketBodyRead(): Boolean {
    val reads = stackTrace.filter { it.methodName == "read" }
    return reads.any { it.className.endsWith(".GuardedInputStream") } &&
        reads.any { it.className == "java.net.Socket\$SocketInputStream" }
}
