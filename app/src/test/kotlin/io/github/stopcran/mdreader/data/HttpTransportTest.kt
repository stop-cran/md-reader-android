package io.github.stopcran.mdreader.data

import com.sun.net.httpserver.HttpServer
import io.github.stopcran.mdreader.core.DocumentPolicy
import java.net.InetSocketAddress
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
}
