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
    private var offline = false
    private val requests = mutableListOf<Pair<String, Map<String, String>>>()
    private val transport = HttpTransport { url, headers ->
        requests += url to headers
        if (offline) throw IOException("Offline")
        when (url) {
            "$api/contents/docs?ref=main" ->
                HttpResult(listingStatus, listing.toByteArray(), "application/json", "\"v1\"", null)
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
        assertEquals(GitHubApi.RATE_LIMIT_MESSAGE, limited.message)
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
}
