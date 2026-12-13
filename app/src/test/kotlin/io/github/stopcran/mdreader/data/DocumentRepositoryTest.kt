package io.github.stopcran.mdreader.data

import androidx.room.Room
import androidx.room.RoomDatabase
import io.github.stopcran.mdreader.core.GitHubLocation
import io.github.stopcran.mdreader.core.GitHubRefResolver
import io.github.stopcran.mdreader.core.github.LinkResolver
import io.github.stopcran.mdreader.core.github.LinkTarget
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
class DocumentRepositoryTest {
    private lateinit var database: DocumentDatabase
    private lateinit var directory: File
    private var now = 10L
    private var response = HttpResult(200, "# Saved".toByteArray(), "text/plain", "tag", "yesterday")
    private var networkFailure = false
    private var calls = 0
    private var headers: Map<String, String> = emptyMap()
    private val transport = HttpTransport { _, requestHeaders ->
        calls++
        headers = requestHeaders
        if (networkFailure) throw IOException("Offline")
        response
    }
    private val resolver = GitHubRefResolver { owner, repo, tail ->
        GitHubLocation(owner, repo, tail.first(), tail.drop(1).joinToString("/"))
    }
    private lateinit var repository: DocumentRepository

    @Before
    fun prepare() {
        val context = RuntimeEnvironment.getApplication()
        database = Room.inMemoryDatabaseBuilder(context, DocumentDatabase::class.java).allowMainThreadQueries().build()
        directory = File(context.filesDir, "test-documents").apply { mkdirs() }
        repository = DocumentRepository(database, directory, transport, resolver) { now }
    }

    @After
    fun finish() {
        database.close()
        directory.listFiles()?.forEach { it.delete() }
        directory.delete()
    }

    @Test
    fun `recreated repository opens GitHub alias offline and preserves failed refresh bytes`() = runBlocking<Unit> {
        val url = "https://github.com/o/r/blob/main/readme.md#section"
        val opened = repository.open(url)
        networkFailure = true
        val recreated = DocumentRepository(database, directory, transport, GitHubRefResolver { _, _, _ ->
            throw IOException("Resolver must not run offline")
        }) { now }
        val saved = recreated.open(url)
        assertEquals(opened.text, saved.text)
        assertEquals("section", saved.source.fragment)
        assertTrue(saved.stored)
        assertEquals(1, calls)
        assertEquals("# Saved", recreated.open("https://raw.githubusercontent.com/O/R/main/readme.md").text)
        assertThrows(IOException::class.java) { runBlocking { recreated.refresh(saved) } }
        assertEquals("# Saved", recreated.open(url).text)
    }

    @Test
    fun `following a relative link on a slash ref uses one API request`() = runBlocking<Unit> {
        val api = "https://api.github.com/repos/o/r"
        val raw = "https://raw.githubusercontent.com/o/r"
        val ref = "feature%2Freader"
        val contents = "$api/contents/next.md?ref=$ref"
        val download = "$raw/$ref/next.md"
        val requested = mutableListOf<String>()
        val githubTransport = HttpTransport { url, _ ->
            requested += url
            when (url) {
                "$api/commits/$ref" -> HttpResult(200, "{}".toByteArray(), "application/json", null, null)
                "$api/contents/guide.md?ref=$ref", contents ->
                    HttpResult(200, """{"type":"file"}""".toByteArray(), "application/json", null, null)
                "$raw/$ref/guide.md", download -> response
                else -> error("Unexpected request: $url")
            }
        }
        val githubRepository = DocumentRepository(database, directory, githubTransport,
            PublicGitHubResolver(githubTransport)) { now }
        val base = githubRepository.open("https://github.com/o/r/blob/$ref/guide.md")
        requested.clear()

        val link = LinkResolver.resolve(base.source.identity, "next.md#section") as LinkTarget.Internal
        val opened = githubRepository.open(link.url)

        assertEquals("github:o/r/$ref/next.md", opened.source.identity)
        assertEquals("section", opened.source.fragment)
        assertEquals("# Saved", opened.text)
        assertNull(githubRepository.cached("https://github.com/o/r/blob/feature/reader/next.md"))
        assertEquals(listOf(contents, download), requested)
    }

    @Test
    fun `HTML refresh retains file and validators while 304 updates freshness`() = runBlocking<Unit> {
        val opened = repository.open("https://example.com/a.md")
        val original = database.documents().document(opened.source.identity)!!
        response = HttpResult(200, "<html>error</html>".toByteArray(), "text/html", "bad", null)
        assertThrows(IllegalArgumentException::class.java) { runBlocking { repository.refresh(opened) } }
        assertEquals(original.fileName, database.documents().document(opened.source.identity)!!.fileName)
        assertEquals("tag", headers["If-None-Match"])
        now = 20L
        response = HttpResult(304, byteArrayOf(), null, null, null)
        assertEquals(20L, repository.refresh(opened).fetchedAt)
        assertEquals(original.fileName, database.documents().document(opened.source.identity)!!.fileName)
    }

    @Test
    fun `valid refresh publishes new bytes and recents removal retains offline content`() = runBlocking<Unit> {
        val url = "https://example.com/a.md"
        val opened = repository.open(url)
        val old = database.documents().document(opened.source.identity)!!.fileName
        repository.clearRecents()
        response = HttpResult(200, "# New".toByteArray(), "text/markdown", "new", null)
        repository.refresh(opened)
        assertTrue(repository.recents().isEmpty())
        assertNotEquals(old, database.documents().document(opened.source.identity)!!.fileName)
        assertEquals("# New", repository.open(url).text)
        repository.removeRecent(opened.source.identity)
        assertTrue(repository.recents().isEmpty())
        networkFailure = true
        assertEquals("# New", repository.open(url).text)
    }

    @Test
    fun `failed byte publication leaves previous metadata and bytes intact`() = runBlocking<Unit> {
        val url = "https://example.com/a.md"
        val opened = repository.open(url)
        val old = database.documents().document(opened.source.identity)!!
        val blocked = File(directory, "blocked").apply { writeText("not a directory") }
        assertThrows(IllegalStateException::class.java) {
            DocumentRepository(database, blocked, transport, resolver)
        }
        assertEquals(old, database.documents().document(opened.source.identity))
        assertEquals("# Saved", File(directory, old.fileName).readText())
    }

    @Test
    fun `failed Room publication keeps previous file and cleans unpublished bytes`() = runBlocking<Unit> {
        val url = "https://example.com/a.md"
        val opened = repository.open(url)
        val old = database.documents().document(opened.source.identity)!!
        database.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_update BEFORE UPDATE ON documents BEGIN SELECT RAISE(ABORT, 'test failure'); END",
        )
        response = HttpResult(200, "# New".toByteArray(), "text/plain", null, null)
        assertThrows(android.database.sqlite.SQLiteException::class.java) {
            runBlocking { repository.refresh(opened) }
        }
        assertEquals(old, database.documents().document(opened.source.identity))
        assertEquals("# Saved", File(directory, old.fileName).readText())
        assertEquals(listOf(old.fileName), directory.listFiles()!!.map { it.name })
    }

    @Test
    fun `bytes and metadata survive closing and reopening the on disk database`() = runBlocking<Unit> {
        val context = RuntimeEnvironment.getApplication()
        val name = "restart.db"
        database.close()
        database = Room.databaseBuilder(context, DocumentDatabase::class.java, name)
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE).allowMainThreadQueries().build()
        repository = DocumentRepository(database, directory, transport, resolver) { now }
        val url = "https://example.com/persisted.md"
        repository.open(url)
        database.close()
        database = Room.databaseBuilder(context, DocumentDatabase::class.java, name)
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE).allowMainThreadQueries().build()
        networkFailure = true
        repository = DocumentRepository(database, directory, transport, resolver) { now }
        assertEquals("# Saved", repository.open(url).text)
        assertEquals("persisted.md", repository.recents().single().title)
        database.close()
        assertTrue(context.deleteDatabase(name))
    }

    @Test
    fun `empty refresh and HTTP failures leave the saved document readable`() = runBlocking<Unit> {
        val opened = repository.open("https://example.com/a.md")
        val original = database.documents().document(opened.source.identity)!!
        listOf(byteArrayOf(), byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())).forEach { bytes ->
            response = HttpResult(200, bytes, "text/plain", "bad-tag", null)
            assertThrows(IllegalArgumentException::class.java) { runBlocking { repository.refresh(opened) } }
            assertEquals(original, database.documents().document(opened.source.identity))
            assertEquals("# Saved", File(directory, original.fileName).readText())
            assertEquals(listOf(original.fileName), directory.listFiles()!!.map { it.name })
        }
        response = HttpResult(503, byteArrayOf(), null, null, null)
        assertThrows(IllegalArgumentException::class.java) { runBlocking { repository.refresh(opened) } }
        assertEquals("# Saved", repository.open(opened.source.sourceUrl).text)
    }

    @Test
    fun `background network refresh does not block saved opens or revive cleared recents`() = runBlocking<Unit> {
        val url = "https://example.com/a.md"
        val opened = repository.open(url)
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val background = DocumentRepository(database, directory, HttpTransport { _, _ ->
            started.countDown()
            check(release.await(10, TimeUnit.SECONDS)) { "Test refresh timed out" }
            HttpResult(200, "# Refreshed".toByteArray(), "text/plain", null, null)
        }, resolver) { now }
        val executor = Executors.newSingleThreadExecutor()
        try {
            val refresh = executor.submit<OpenDocument> { runBlocking { background.refresh(opened) } }
            assertTrue(started.await(10, TimeUnit.SECONDS))
            assertEquals("# Saved", background.open(url).text)
            background.clearRecents()
            release.countDown()
            assertEquals("# Refreshed", refresh.get(10, TimeUnit.SECONDS).text)
            assertTrue(background.recents().isEmpty())
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun `late refresh cannot overwrite a newer published version`() {
        assertLateRefresh("# Older".toByteArray())
    }

    @Test
    fun `invalid obsolete refresh cannot fail a newer saved version`() {
        listOf(byteArrayOf(0xFF.toByte()), byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())).forEach {
            assertLateRefresh(it)
        }
    }

    private fun assertLateRefresh(olderBytes: ByteArray) = runBlocking<Unit> {
        val url = "https://example.com/a.md"
        val opened = repository.open(url)
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val sequence = AtomicInteger()
        val background = DocumentRepository(database, directory, HttpTransport { _, _ ->
            val number = sequence.incrementAndGet()
            if (number == 1) {
                started.countDown()
                check(release.await(10, TimeUnit.SECONDS)) { "Test refresh timed out" }
            }
            val bytes = if (number == 1) olderBytes else "# Newest".toByteArray()
            HttpResult(200, bytes, "text/plain", null, null)
        }, resolver) { now }
        val executor = Executors.newSingleThreadExecutor()
        try {
            val late = executor.submit<OpenDocument> { runBlocking { background.refresh(opened) } }
            assertTrue(started.await(10, TimeUnit.SECONDS))
            assertEquals("# Newest", background.refresh(opened).text)
            release.countDown()
            assertEquals("# Newest", late.get(10, TimeUnit.SECONDS).text)
            assertEquals("# Newest", background.open(url).text)
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }
}
