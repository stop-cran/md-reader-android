package io.github.stopcran.mdreader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PublicGitHubResolverTest {
    @Test
    fun `checks each legal split once and resolves the only file`() {
        val api = "https://api.github.com/repos/o/r"
        val file = "$api/contents/readme.md?ref=feature%2Freader"
        val requested = mutableListOf<String>()
        val resolver = PublicGitHubResolver(HttpTransport { url, _ ->
            requested += url
            when (url) {
                "$api/commits/feature%2Freader" -> result(200, "{}")
                file -> result(200, """{"type":"file"}""")
                else -> result(404, "")
            }
        })
        val location = resolver.resolve("o", "r", listOf("feature", "reader", "readme.md"))
        assertEquals("feature/reader", location.ref)
        assertEquals("readme.md", location.path)
        assertEquals(listOf("$api/contents/reader/readme.md?ref=feature", file), requested)
    }

    @Test
    fun `two valid splits and rate limits fail instead of guessing`() {
        val ambiguous = PublicGitHubResolver(HttpTransport { url, _ ->
            result(200, if (url.contains("/contents/")) """{"type":"file"}""" else "{}")
        })
        assertThrows(IllegalArgumentException::class.java) {
            ambiguous.resolve("o", "r", listOf("a", "b", "readme.md"))
        }
        val rateLimited = PublicGitHubResolver(HttpTransport { _, _ -> result(403, "") })
        assertThrows(IllegalArgumentException::class.java) {
            rateLimited.resolve("o", "r", listOf("main", "readme.md"))
        }
    }

    @Test
    fun `missing refs and paths and non-file contents are not matches`() {
        listOf(result(404, ""), result(422, ""), result(200, "[]"),
            result(200, """{"type":"symlink"}""")).forEach { response ->
            val resolver = PublicGitHubResolver(HttpTransport { _, _ -> response })
            val failure = assertThrows(IllegalArgumentException::class.java) {
                resolver.resolve("o", "r", listOf("main", "readme.md"))
            }
            assertEquals("GitHub document or ref not found", failure.message)
        }
    }

    @Test
    fun `a later split failure cannot make the first match appear unique`() {
        listOf(403, 429, 500).forEach { status ->
            val resolver = PublicGitHubResolver(HttpTransport { url, _ ->
                if (url.endsWith("?ref=a")) result(200, """{"type":"file"}""") else result(status, "")
            })
            assertThrows(IllegalArgumentException::class.java) {
                resolver.resolve("o", "r", listOf("a", "b", "readme.md"))
            }
        }
    }

    @Test
    fun `encoded separator in a document segment is not sent to the API as a directory`() {
        var calls = 0
        val resolver = PublicGitHubResolver(HttpTransport { _, _ -> calls++; result(200, """{"type":"file"}""") })
        assertThrows(IllegalArgumentException::class.java) {
            resolver.resolve("o", "r", listOf("main", "a/b.md"))
        }
        assertEquals(0, calls)
    }

    private fun result(status: Int, text: String) =
        HttpResult(status, text.toByteArray(), "application/json", null, null)
}
