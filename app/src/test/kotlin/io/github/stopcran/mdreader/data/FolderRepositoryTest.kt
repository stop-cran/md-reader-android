package io.github.stopcran.mdreader.data

import androidx.room.Room
import io.github.stopcran.mdreader.core.GitHubRefResolver
import io.github.stopcran.mdreader.core.github.GitHubApi
import io.github.stopcran.mdreader.core.github.LinkResolver
import io.github.stopcran.mdreader.core.github.LinkTarget
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FolderRepositoryTest {
    private lateinit var database: DocumentDatabase
    private lateinit var directory: File
    private val api = "https://api.github.com/repos/o/r"
    private var listing = """[{"name":"guide.md","path":"docs/guide.md","type":"file"}]"""
    private var listingStatus = 200
    private var rootListing = """[{"name":"a.md","path":"a.md","type":"file"}]"""
    private var readmeStatus = 200
    private var offline = false
    private var cancelRequest: ((String) -> Unit)? = null
    private val requests = mutableListOf<Pair<String, Map<String, String>>>()
    private val transport = HttpTransport { url, headers ->
        requests += url to headers
        cancelRequest?.invoke(url)
        if (offline) throw IOException("Offline")
        when (url) {
            "$api/contents/docs?ref=main" ->
                HttpResult(listingStatus, listing.toByteArray(), "application/json", "\"v1\"", null)
            api -> HttpResult(200, """{"default_branch":"main"}""".toByteArray(), "application/json", null, null)
            "$api/contents?ref=main" ->
                HttpResult(200, rootListing.toByteArray(), "application/json", "\"r1\"", null)
            "https://raw.githubusercontent.com/o/r/main/docs/README.md" ->
                HttpResult(readmeStatus, "# Guide\n".toByteArray(), "text/plain", null, null)
            "https://raw.githubusercontent.com/o/r/main/README.md" ->
                HttpResult(readmeStatus, "# Root\n".toByteArray(), "text/plain", null, null)
            else -> HttpResult(404, byteArrayOf(), null, null, null)
        }
    }
    private val noResolver = GitHubRefResolver { _, _, _ -> throw IOException("Document resolver must not run") }
    private lateinit var repository: DocumentRepository

    @Before
    fun prepare() {
        val context = RuntimeEnvironment.getApplication()
        database = Room.inMemoryDatabaseBuilder(context, DocumentDatabase::class.java).allowMainThreadQueries().build()
        directory = File(context.filesDir, "test-folders").apply { mkdirs() }
        repository = DocumentRepository(database, directory, transport, noResolver) { 1L }
    }

    @After
    fun finish() {
        database.close()
        directory.listFiles()?.forEach { it.delete() }
        directory.delete()
    }

    @Test
    fun `cancelling an in flight opening contents request terminates promptly`() = runBlocking {
        cancelledTransfer(refresh = false)
    }

    @Test
    fun `cancelling an in flight refresh README terminates without replacing the copy`() = runBlocking {
        cancelledTransfer(refresh = true)
    }

    private suspend fun cancelledTransfer(refresh: Boolean) = coroutineScope {
        val url = "https://github.com/o/r/tree/main/docs"
        val saved = if (refresh) repository.open(url) else null
        val record = saved?.let { database.documents().document(it.source.identity) }
        listing = """[{"name":"README.md","path":"docs/README.md","type":"file"}]"""
        requests.clear()
        val stalledUrl = if (refresh) "https://raw.githubusercontent.com/o/r/main/docs/README.md"
            else "$api/contents/docs?ref=main"
        val started = CompletableDeferred<Unit>()
        val closed = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val stalled = object : HttpTransport {
            override fun get(url: String, headers: Map<String, String>): HttpResult {
                if (url == stalledUrl) {
                    started.complete(Unit)
                    check(release.await(10, TimeUnit.SECONDS))
                }
                return transport.get(url, headers)
            }

            override suspend fun getCancellable(url: String, headers: Map<String, String>): HttpResult {
                if (url != stalledUrl) return transport.getCancellable(url, headers)
                requests += url to headers
                started.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    closed.complete(Unit)
                }
            }
        }
        val cancellable = DocumentRepository(database, directory, stalled, noResolver) { 2L }
        val call = launch(Dispatchers.IO) {
            if (saved == null) cancellable.open(url) else cancellable.refresh(saved)
        }
        try {
            withTimeout(5_000) { started.await() }
            call.cancel()
            assertTrue("In-flight folder request did not terminate within 3 seconds",
                withTimeoutOrNull(3_000) { call.join(); true } == true)
            assertTrue("Cancelled transfer did not release its resource", closed.isCompleted)
            assertEquals(if (refresh) listOf("$api/contents/docs?ref=main", stalledUrl) else listOf(stalledUrl),
                requests.map { it.first })
            if (saved == null) {
                assertNull(cancellable.cached(url))
            } else {
                assertEquals(record, database.documents().document(saved.source.identity))
                assertEquals(saved.text, requireNotNull(cancellable.cached(url)).text)
            }
        } finally {
            release.countDown()
            call.cancel()
            withTimeout(5_000) { call.join() }
        }
    }

    @Test
    fun `cancelling root discovery issues no contents request or saved listing`() = runBlocking {
        cancelledOpen("https://github.com/o/r", api, listOf(api))
    }

    @Test
    fun `cancelling contents scanning issues no later candidate or README request`() = runBlocking {
        listing = """[{"name":"README.md","path":"docs/README.md","type":"file"}]"""
        val first = "$api/contents/docs?ref=main"
        cancelledOpen("https://github.com/o/r/tree/main/docs", first, listOf(first))
    }

    @Test
    fun `cancelling the opening README never publishes an incomplete listing`() = runBlocking {
        listing = """[{"name":"README.md","path":"docs/README.md","type":"file"}]"""
        val readme = "https://raw.githubusercontent.com/o/r/main/docs/README.md"
        cancelledOpen("https://github.com/o/r/tree/main/docs", readme,
            listOf("$api/contents/docs?ref=main", "$api/contents?ref=main%2Fdocs", readme))
    }

    @Test
    fun `cancelling refresh contents skips README and retains saved bytes`() = runBlocking {
        cancelledRefresh("$api/contents/docs?ref=main", listOf("$api/contents/docs?ref=main"))
    }

    @Test
    fun `cancelling refresh README retains saved bytes and validators`() = runBlocking {
        val readme = "https://raw.githubusercontent.com/o/r/main/docs/README.md"
        cancelledRefresh(readme, listOf("$api/contents/docs?ref=main", readme))
    }

    private suspend fun cancelledOpen(url: String, cancelledUrl: String, expected: List<String>) {
        coroutineScope {
            val call = launch(Dispatchers.IO) {
                cancelRequest = { if (it == cancelledUrl) coroutineContext.cancel() }
                repository.open(url)
            }
            withTimeout(3_000) { call.join() }
            assertTrue(call.isCancelled)
        }
        cancelRequest = null
        assertEquals(expected, requests.map { it.first })
        assertNull(repository.cached(url))
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    private suspend fun cancelledRefresh(cancelledUrl: String, expected: List<String>) {
        val url = "https://github.com/o/r/tree/main/docs"
        val saved = repository.open(url)
        val record = requireNotNull(database.documents().document(saved.source.identity))
        listing = """[{"name":"README.md","path":"docs/README.md","type":"file"}]"""
        requests.clear()
        coroutineScope {
            val call = launch(Dispatchers.IO) {
                cancelRequest = { if (it == cancelledUrl) coroutineContext.cancel() }
                repository.refresh(saved)
            }
            withTimeout(3_000) { call.join() }
            assertTrue(call.isCancelled)
        }
        cancelRequest = null
        assertEquals(expected, requests.map { it.first })
        assertEquals(record, database.documents().document(saved.source.identity))
        assertEquals(saved.text, requireNotNull(repository.cached(url)).text)
    }

    @Test
    fun `folder listing is stored and reopens offline through every alias`() = runBlocking<Unit> {
        val opened = repository.open("https://github.com/O/R/tree/main/docs/#top")
        assertEquals("github-tree:o/r/main/docs", opened.source.identity)
        assertEquals("https://raw.githubusercontent.com/o/r/main/docs/", opened.source.downloadUrl)
        assertEquals("top", opened.source.fragment)
        assertTrue(opened.text.contains("[guide\\.md](<https://github.com/o/r/blob/main/docs/guide.md>)"))
        offline = true
        val recreated = DocumentRepository(database, directory, transport, noResolver) { 2L }
        listOf("https://github.com/o/r/tree/main/docs", "https://github.com/O/R/tree/main/docs/").forEach { url ->
            val saved = recreated.open(url)
            assertTrue(saved.stored)
            assertEquals(opened.text, saved.text)
        }
        val back = LinkResolver.resolve(opened.source.identity, "../") as LinkTarget.Internal
        assertThrows(IOException::class.java) { runBlocking { recreated.open(back.url) } }
        val saved = recreated.open("https://github.com/o/r/tree/main/docs")
        assertThrows(IOException::class.java) { runBlocking { recreated.refresh(saved) } }
        assertEquals(opened.text, recreated.open("https://github.com/o/r/tree/main/docs").text)
    }

    @Test
    fun `refresh revalidates with the listing ETag and keeps the copy on rate limits`() = runBlocking<Unit> {
        repository.open("https://github.com/o/r/tree/main/docs")
        val saved = repository.open("https://github.com/o/r/tree/main/docs")
        listingStatus = 304
        requests.clear()
        val revalidated = repository.refresh(saved)
        assertEquals("\"v1\"", requests.single().second["If-None-Match"])
        assertEquals(saved.text, revalidated.text)
        listingStatus = GitHubApi.FORBIDDEN
        val limited = assertThrows(IllegalArgumentException::class.java) { runBlocking { repository.refresh(saved) } }
        assertEquals(GitHubApi.FORBIDDEN_MESSAGE, limited.message)
        listingStatus = 200
        listing = "{\"broken\""
        assertThrows(IllegalArgumentException::class.java) { runBlocking { repository.refresh(saved) } }
        assertEquals(saved.text, repository.open("https://github.com/o/r/tree/main/docs").text)
        listing = """[{"name":"next.md","path":"docs/next.md","type":"file"}]"""
        val replaced = repository.refresh(saved)
        assertTrue(replaced.text.contains("next\\.md"))
        assertFalse(replaced.text.contains("guide"))
        assertEquals(replaced.text, repository.open("https://github.com/o/r/tree/main/docs").text)
    }

    @Test
    fun `a temporary README failure never replaces a complete listing`() = runBlocking<Unit> {
        listing = """[{"name":"README.md","path":"docs/README.md","type":"file"}]"""
        repository.open("https://github.com/o/r/tree/main/docs")
        val saved = repository.open("https://github.com/o/r/tree/main/docs")
        assertTrue(saved.text.contains("# Guide"))
        readmeStatus = 503
        val failure = assertThrows(IllegalArgumentException::class.java) { runBlocking { repository.refresh(saved) } }
        assertEquals("README could not be downloaded; the saved copy is kept", failure.message)
        assertEquals(saved.text, repository.open("https://github.com/o/r/tree/main/docs").text)
    }

    @Test
    fun `a listing saved without its README is fetched in full until the README arrives`() = runBlocking<Unit> {
        listing = """[{"name":"README.md","path":"docs/README.md","type":"file"}]"""
        readmeStatus = 503
        val degraded = repository.open("https://github.com/o/r/tree/main/docs")
        assertTrue(degraded.text.contains("HTTP 503"))
        val saved = repository.open("https://github.com/o/r/tree/main/docs")
        requests.clear()
        assertTrue(repository.refresh(saved).text.contains("HTTP 503"))
        assertEquals(null, requests.first().second["If-None-Match"])
        readmeStatus = 200
        val healed = repository.refresh(repository.open("https://github.com/o/r/tree/main/docs"))
        assertTrue(healed.text.contains("# Guide"))
        requests.clear()
        repository.refresh(repository.open("https://github.com/o/r/tree/main/docs"))
        assertEquals("\"v1\"", requests.first().second["If-None-Match"])
    }

    @Test
    fun `a new alias of a saved folder publishes its single listing request and slash forms reopen offline`() =
        runBlocking<Unit> {
        repository.open("https://github.com/o/r/tree/main")
        rootListing = """[{"name":"next.md","path":"next.md","type":"file"}]"""
        requests.clear()
        val alias = repository.open("https://github.com/o/r")
        assertEquals(listOf(api, "$api/contents?ref=main"), requests.map { it.first })
        assertFalse(alias.stored)
        assertTrue(alias.text.contains("next\\.md"))
        repository.open("https://github.com/o/r/tree/main/docs")
        offline = true
        assertEquals(alias.text, repository.open("https://github.com/o/r/tree/main/").text)
        val slash = repository.open("https://github.com/o/r/tree/main/docs/#x")
        assertTrue(slash.stored)
        assertEquals("x", slash.source.fragment)
        assertTrue(slash.text.contains("guide\\.md"))
    }

    @Test
    fun `a new alias publishes an incomplete listing over an incomplete saved one without a second request`() =
        runBlocking<Unit> {
        rootListing = """[{"name":"README.md","path":"README.md","type":"file"}]"""
        readmeStatus = 503
        assertTrue(repository.open("https://github.com/o/r/tree/main").text.contains("HTTP 503"))
        rootListing = """[{"name":"README.md","path":"README.md","type":"file"},
            {"name":"next.md","path":"next.md","type":"file"}]"""
        requests.clear()
        val alias = repository.open("https://github.com/o/r")
        assertEquals(listOf(api, "$api/contents?ref=main", "https://raw.githubusercontent.com/o/r/main/README.md"),
            requests.map { it.first })
        // A stored result would make the caller refresh, a second listing request (#48).
        assertFalse(alias.stored)
        assertTrue(alias.text.contains("next\\.md") && alias.text.contains("HTTP 503"))
        offline = true
        assertEquals(alias.text, repository.open("https://github.com/o/r/tree/main").text)
    }
}
