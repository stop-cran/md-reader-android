package io.github.stopcran.mdreader.data

import androidx.room.Room
import io.github.stopcran.mdreader.core.GitHubRefResolver
import io.github.stopcran.mdreader.core.github.GitHubApi
import io.github.stopcran.mdreader.core.github.LinkResolver
import io.github.stopcran.mdreader.core.github.LinkTarget
import java.io.File
import java.io.IOException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    private val requests = mutableListOf<Pair<String, Map<String, String>>>()
    private val transport = HttpTransport { url, headers ->
        requests += url to headers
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
    fun `folder listing is stored and reopens offline through every alias`() {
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
        assertThrows(IOException::class.java) { recreated.open(back.url) }
        val saved = recreated.open("https://github.com/o/r/tree/main/docs")
        assertThrows(IOException::class.java) { recreated.refresh(saved) }
        assertEquals(opened.text, recreated.open("https://github.com/o/r/tree/main/docs").text)
    }

    @Test
    fun `refresh revalidates with the listing ETag and keeps the copy on rate limits`() {
        repository.open("https://github.com/o/r/tree/main/docs")
        val saved = repository.open("https://github.com/o/r/tree/main/docs")
        listingStatus = 304
        requests.clear()
        val revalidated = repository.refresh(saved)
        assertEquals("\"v1\"", requests.single().second["If-None-Match"])
        assertEquals(saved.text, revalidated.text)
        listingStatus = GitHubApi.FORBIDDEN
        val limited = assertThrows(IllegalArgumentException::class.java) { repository.refresh(saved) }
        assertEquals(GitHubApi.FORBIDDEN_MESSAGE, limited.message)
        listingStatus = 200
        listing = "{\"broken\""
        assertThrows(IllegalArgumentException::class.java) { repository.refresh(saved) }
        assertEquals(saved.text, repository.open("https://github.com/o/r/tree/main/docs").text)
        listing = """[{"name":"next.md","path":"docs/next.md","type":"file"}]"""
        val replaced = repository.refresh(saved)
        assertTrue(replaced.text.contains("next\\.md"))
        assertFalse(replaced.text.contains("guide"))
        assertEquals(replaced.text, repository.open("https://github.com/o/r/tree/main/docs").text)
    }

    @Test
    fun `a temporary README failure never replaces a complete listing`() {
        listing = """[{"name":"README.md","path":"docs/README.md","type":"file"}]"""
        repository.open("https://github.com/o/r/tree/main/docs")
        val saved = repository.open("https://github.com/o/r/tree/main/docs")
        assertTrue(saved.text.contains("# Guide"))
        readmeStatus = 503
        val failure = assertThrows(IllegalArgumentException::class.java) { repository.refresh(saved) }
        assertEquals("README could not be downloaded; the saved copy is kept", failure.message)
        assertEquals(saved.text, repository.open("https://github.com/o/r/tree/main/docs").text)
    }

    @Test
    fun `a listing saved without its README is fetched in full until the README arrives`() {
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
    fun `a new alias of a saved folder publishes its single listing request and slash forms reopen offline`() {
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
    fun `a new alias publishes an incomplete listing over an incomplete saved one without a second request`() {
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
