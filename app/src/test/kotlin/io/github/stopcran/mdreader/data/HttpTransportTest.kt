package io.github.stopcran.mdreader.data

import com.sun.net.httpserver.HttpServer
import io.github.stopcran.mdreader.core.DocumentPolicy
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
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
