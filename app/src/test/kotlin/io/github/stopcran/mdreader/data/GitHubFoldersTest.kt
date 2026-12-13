package io.github.stopcran.mdreader.data

import io.github.stopcran.mdreader.core.DocumentPolicy
import io.github.stopcran.mdreader.core.github.FolderRequest
import io.github.stopcran.mdreader.core.github.GitHubApi
import java.io.InterruptedIOException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubFoldersTest {
    private val requested = mutableListOf<String>()
    private var routes: Map<String, HttpResult> = emptyMap()
    private val folders = GitHubFolders(HttpTransport { url, _ ->
        requested += url
        routes[url] ?: result(404, "")
    })

    private val api = "https://api.github.com/repos/o/r"
    private val docs = """[{"name":"a.md","path":"docs/a.md","type":"file"},""" +
        """{"name":"sub","path":"docs/sub","type":"dir"}]"""

    @Test
    fun `slash ref folder is accepted only for its single verified split`() = runBlocking<Unit> {
        routes = mapOf("$api/contents/docs?ref=feature%2Freader" to result(200, docs, etag = "\"e\""))
        val contents = folders.load(FolderRequest("o", "r", listOf("feature", "reader", "docs")))
        assertEquals("feature/reader", contents.location.ref)
        assertEquals("docs", contents.location.path)
        assertEquals(listOf("sub", "a.md"), contents.listing.entries.map { it.name })
        assertEquals("\"e\"", contents.etag)
        assertEquals(listOf("$api/contents/reader/docs?ref=feature", "$api/contents/docs?ref=feature%2Freader",
            "$api/contents?ref=feature%2Freader%2Fdocs"), requested)
    }

    @Test
    fun `repository root uses the default branch and encoded names stay one segment`() = runBlocking<Unit> {
        routes = mapOf(
            api to result(200, """{"default_branch":"dev/1"}"""),
            "$api/contents?ref=dev%2F1" to result(200, "[]"),
        )
        assertEquals("dev/1", folders.load(FolderRequest("o", "r", null)).location.ref)
        routes = mapOf("$api/contents/a%20b/%E6%96%87?ref=main" to result(200, "[]"))
        assertEquals("a b/文", folders.load(FolderRequest("o", "r", listOf("main", "a b", "文"))).location.path)
        val sent = mutableListOf<String>()
        val strict = GitHubFolders(HttpTransport { url, _ -> sent += url; result(404, "") })
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { strict.load(FolderRequest("o", "r", listOf("main", "a/b"))) }
        }
        assertEquals(listOf("$api/contents?ref=main%2Fa%2Fb"), sent)
    }

    @Test
    fun `files open externally while ambiguous or missing paths are errors`() = runBlocking<Unit> {
        routes = mapOf("$api/contents/LICENSE?ref=main" to result(200, """{"type":"file","name":"LICENSE"}"""))
        val file = assertThrows(OpenExternally::class.java) {
            runBlocking { folders.load(FolderRequest("o", "r", listOf("main", "LICENSE"))) }
        }
        assertEquals("https://github.com/o/r/blob/main/LICENSE", file.url)
        routes = mapOf(
            "$api/contents/b/c?ref=a" to result(200, "[]"),
            "$api/contents/c?ref=a%2Fb" to result(200, "[]"),
        )
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { folders.load(FolderRequest("o", "r", listOf("a", "b", "c"))) }
        }
        routes = emptyMap()
        val missing = assertThrows(IllegalArgumentException::class.java) {
            runBlocking { folders.load(FolderRequest("o", "r", listOf("main", "x"))) }
        }
        assertEquals("GitHub folder or ref not found", missing.message)
    }

    @Test
    fun `rate limits and malformed responses fail clearly`() {
        mapOf(GitHubApi.FORBIDDEN to GitHubApi.FORBIDDEN_MESSAGE,
            GitHubApi.TOO_MANY_REQUESTS to GitHubApi.RATE_LIMIT_MESSAGE).forEach { (status, message) ->
            routes = mapOf("$api/contents?ref=main" to result(status, ""))
            val failure = assertThrows(IllegalArgumentException::class.java) {
                runBlocking { folders.load(FolderRequest("o", "r", listOf("main"))) }
            }
            assertEquals(message, failure.message)
        }
        routes = mapOf("$api/contents?ref=main" to result(200, "[{\"name\":"))
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { folders.load(FolderRequest("o", "r", listOf("main"))) }
        }
        routes = mapOf(api to result(200, "{\"default_branch\":7}"))
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { folders.load(FolderRequest("o", "r", null)) }
        }
    }

    @Test
    fun `README is embedded from raw GitHub or replaced by a notice`() = runBlocking<Unit> {
        routes = mapOf("$api/contents/docs?ref=main" to result(200,
            """[{"name":"README.md","path":"docs/README.md","type":"file"}]"""),
            "https://raw.githubusercontent.com/o/r/main/docs/README.md" to
                result(200, "# Guide\n\n[x](x.md)\n", type = "text/plain"))
        val contents = folders.load(FolderRequest("o", "r", listOf("main", "docs")))
        val shown = folders.markdown(contents.location, contents.listing)
        assertTrue(shown.complete)
        assertTrue(shown.text.endsWith("---\n\n# Guide\n\n[x](x.md)\n"))
        routes = routes + ("https://raw.githubusercontent.com/o/r/main/docs/README.md" to
            result(200, "<!doctype html><html></html>", type = "text/html"))
        val html = folders.markdown(contents.location, contents.listing)
        assertTrue(html.text.contains("README\\.md is not shown"))
        assertTrue(html.complete)
        routes = routes + ("https://raw.githubusercontent.com/o/r/main/docs/README.md" to
            result(200, "x".repeat(DocumentPolicy.MAX_BYTES - 10), type = "text/plain"))
        val fitted = folders.markdown(contents.location, contents.listing)
        assertTrue(fitted.text.contains("exceeds the size limit"))
        assertTrue(fitted.text.length < 2000)
        assertTrue(fitted.complete)
        routes = routes + ("https://raw.githubusercontent.com/o/r/main/docs/README.md" to result(503, ""))
        val failed = folders.markdown(contents.location, contents.listing)
        assertTrue(failed.text.contains("HTTP 503"))
        assertFalse(failed.complete)
    }

    @Test
    fun `a README transfer interrupted by cancellation is not reported as unavailable`() = runBlocking<Unit> {
        val readme = "https://raw.githubusercontent.com/o/r/main/docs/README.md"
        routes = mapOf("$api/contents/docs?ref=main" to result(200,
            """[{"name":"README.md","path":"docs/README.md","type":"file"}]"""))
        val interrupting = GitHubFolders(object : HttpTransport {
            override fun get(url: String, headers: Map<String, String>) = routes[url] ?: result(404, "")

            override suspend fun getCancellable(url: String, headers: Map<String, String>): HttpResult {
                if (url != readme) return get(url, headers)
                // As the real transport does when cancellation closes the socket mid-read.
                currentCoroutineContext().cancel()
                throw InterruptedIOException("Download cancelled")
            }
        })
        val contents = interrupting.load(FolderRequest("o", "r", listOf("main", "docs")))
        var generated: GeneratedListing? = null
        val call = async { generated = interrupting.markdown(contents.location, contents.listing) }
        call.join()
        assertTrue(call.isCancelled)
        assertNull("Cancellation became an unavailable README notice", generated)
    }

    @Test
    fun `a root URL that is not a repository opens externally`() {
        val page = assertThrows(OpenExternally::class.java) {
            runBlocking { folders.load(FolderRequest("solutions", "ci-cd", null)) }
        }
        assertEquals("https://github.com/solutions/ci-cd", page.url)
    }

    private fun result(status: Int, text: String, etag: String? = null, type: String = "application/json") =
        HttpResult(status, text.toByteArray(), type, etag, null)
}
