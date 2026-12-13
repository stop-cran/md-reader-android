package io.github.stopcran.mdreader.sources

import android.os.Looper
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import io.github.stopcran.mdreader.core.GitHubRefResolver
import io.github.stopcran.mdreader.core.github.LinkTarget
import io.github.stopcran.mdreader.core.reading.InitialTargetOutcome
import io.github.stopcran.mdreader.core.reading.ReadingPosition
import io.github.stopcran.mdreader.data.DocumentDatabase
import io.github.stopcran.mdreader.data.DocumentRepository
import io.github.stopcran.mdreader.data.HttpResult
import io.github.stopcran.mdreader.data.HttpTransport
import io.github.stopcran.mdreader.data.ReadingStateStore
import java.io.File
import java.io.IOException
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SourcesViewModelTest {
    private lateinit var database: DocumentDatabase
    private lateinit var directory: File
    private val store = ViewModelStore()
    private var scope: Job? = null
    private var models = 0

    @Before
    fun prepare() {
        val context = RuntimeEnvironment.getApplication()
        database = Room.inMemoryDatabaseBuilder(context, DocumentDatabase::class.java).allowMainThreadQueries().build()
        directory = File(context.filesDir, "state-test-documents").apply { mkdirs() }
    }

    @After
    fun finish() {
        store.clear()
        pumpUntil { scope?.isCompleted != false }
        database.close()
        directory.listFiles()?.forEach { it.delete() }
        directory.delete()
    }

    @Test
    fun `cancelled A refresh failure cannot finish B or attach an error to its success`() {
        val aStarted = CountDownLatch(1)
        val bStarted = CountDownLatch(1)
        val aRelease = CountDownLatch(1)
        val bRelease = CountDownLatch(1)
        val aCalls = AtomicInteger()
        val repository = repository(HttpTransport { url, _ ->
            if (url.endsWith("a.md")) {
                if (aCalls.incrementAndGet() == 1) result("# A") else {
                    aStarted.countDown()
                    check(aRelease.await(10, TimeUnit.SECONDS))
                    throw IOException("A failed late")
                }
            } else {
                bStarted.countDown()
                check(bRelease.await(10, TimeUnit.SECONDS))
                result("# B")
            }
        })
        try {
            runBlocking { repository.open("https://example.com/a.md") }
            val model = model(repository)
            model.open("https://example.com/a.md")
            pumpUntil { aStarted.count == 0L }
            val aJob = scope!!.children.single { !it.isCompleted }
            model.open("https://example.com/b.md")
            pumpUntil { bStarted.count == 0L }
            aRelease.countDown()
            pumpUntil { aJob.isCompleted }
            assertTrue(model.state.value.loading)
            assertNull(model.state.value.error)
            bRelease.countDown()
            pumpUntil { model.state.value.document?.text == "# B" }
            assertFalse(model.state.value.loading)
            assertNull(model.state.value.error)
        } finally {
            aRelease.countDown()
            bRelease.countDown()
        }
    }

    @Test
    fun `failed B navigation keeps displayed A while pending and after failure`() {
        val bStarted = CountDownLatch(1)
        val bRelease = CountDownLatch(1)
        val repository = repository(HttpTransport { url, _ ->
            if (url.endsWith("a.md")) result("# A") else {
                bStarted.countDown()
                check(bRelease.await(10, TimeUnit.SECONDS))
                throw IOException("B unavailable")
            }
        })
        try {
            val model = model(repository)
            model.open("https://example.com/a.md")
            pumpUntil { model.state.value.document?.text == "# A" && scope!!.children.none { !it.isCompleted } }
            val original = model.state.value.document
            val token = model.state.value.openingToken
            model.open("https://example.com/b.md")
            pumpUntil { bStarted.count == 0L }
            assertSame(original, model.state.value.document)
            assertEquals(token, model.state.value.openingToken)
            assertTrue(model.state.value.loading)
            bRelease.countDown()
            pumpUntil { model.state.value.error != null }
            assertSame(original, model.state.value.document)
            assertEquals(token, model.state.value.openingToken)
            assertFalse(model.state.value.loading)
            assertEquals("B unavailable", model.state.value.error)
        } finally {
            bRelease.countDown()
        }
    }

    @Test
    fun `each successful explicit opening gets a new token even for the same fragment`() {
        val model = model(repository(HttpTransport { _, _ -> result("# A") }))
        val url = "https://example.com/a.md#a"
        model.open(url)
        pumpUntil { model.state.value.document != null && scope!!.children.none { !it.isCompleted } }
        val first = requireNotNull(model.state.value.openingToken)
        model.open(url)
        pumpUntil { model.state.value.openingToken != first && scope!!.children.none { !it.isCompleted } }
        assertNotEquals(first, model.state.value.openingToken)
        assertEquals("a", model.state.value.document?.source?.fragment)
    }

    @Test
    fun `links push, Back restores the previous visit and its position, Back at root closes durably`() {
        val repository = repository(HttpTransport { url, _ -> result("# ${url.substringAfterLast('/')}") })
        val model = model(repository)
        model.open("https://example.com/a.md")
        idle(model)
        val visitA = model.state.value.session.current!!
        model.onPosition(visitA.id, position(5), settled = true)
        model.follow("https://example.com/b.md")
        idle(model)
        assertEquals("# b.md", model.state.value.document?.text)
        assertEquals(2, model.state.value.session.visits.size)

        model.back()
        idle(model)
        assertEquals("# a.md", model.state.value.document?.text)
        assertEquals(visitA.id, model.state.value.session.current?.id)
        assertEquals(position(5), model.state.value.initialPosition)
        assertNull(model.state.value.initialFragment)

        model.back()
        idle(model)
        assertNull(model.state.value.document)
        assertTrue(model.state.value.session.isClosed)
        val restarted = model(repository)
        assertNull(restarted.state.value.document)
        assertTrue(restarted.state.value.session.isClosed)
        assertEquals(position(5), ReadingStateStore(database).position(visitA.identity))
    }

    @Test
    fun `loads replacing each other over a start-up restore keep the persisted stack`() {
        val repository = repository(HttpTransport { url, _ ->
            if (url.endsWith("y.md")) throw IOException("Y unavailable") else result("# ${url.substringAfterLast('/')}")
        })
        val model = model(repository)
        model.open("https://example.com/a.md")
        idle(model)
        model.follow("https://example.com/b.md")
        idle(model)
        val kept = ReadingStateStore(database).session().visits.map { it.id }
        assertEquals(2, kept.size)

        // Restart: the restore is replaced by a load, which is replaced by a failing one, all before any is shown.
        val restarted = model(repository, settle = false)
        assertTrue("restore still pending", restarted.state.value.loading)
        restarted.open("https://example.com/x.md")
        restarted.open("https://example.com/y.md")
        idle(restarted)
        assertNull(restarted.state.value.document)
        assertEquals(kept, ReadingStateStore(database).session().visits.map { it.id })
    }

    @Test
    fun `restart rebuilds the whole stack with each visit's own position`() {
        val repository = repository(HttpTransport { url, _ -> result("# ${url.substringAfterLast('/')}") })
        val model = model(repository)
        model.open("https://example.com/a.md")
        idle(model)
        model.onPosition(model.state.value.session.current!!.id, position(1), settled = true)
        model.follow("https://example.com/b.md")
        idle(model)
        model.onPosition(model.state.value.session.current!!.id, position(2), settled = false)
        idle(model)
        model.followAnchor("part")
        idle(model)
        model.onPosition(model.state.value.session.current!!.id, position(3), settled = false)
        model.flushPosition()
        idle(model)

        val restarted = model(repository)
        val state = restarted.state.value
        assertEquals("# b.md", state.document?.text)
        assertEquals(listOf(position(1), position(2), position(3)), state.session.visits.map { it.position })
        assertEquals("part", state.initialFragment)
        assertEquals(position(3), state.initialPosition)
        restarted.onInitialTarget(state.session.current!!.id, InitialTargetOutcome.FRAGMENT)
        restarted.back()
        idle(restarted)
        assertEquals(position(2), restarted.state.value.initialPosition)
        assertNull(restarted.state.value.initialFragment)
        restarted.back()
        idle(restarted)
        assertEquals("# a.md", restarted.state.value.document?.text)
        assertEquals(position(1), restarted.state.value.initialPosition)
        assertFalse(restarted.state.value.session.canGoBack)
    }

    @Test
    fun `explicit fragment overrides the saved position once and a missing one gives a notice`() {
        val model = model(repository(HttpTransport { _, _ -> result("# A") }))
        model.open("https://example.com/a.md")
        idle(model)
        model.onPosition(model.state.value.session.current!!.id, position(4), settled = true)
        model.open("https://example.com/a.md#gone")
        idle(model)
        val visit = model.state.value.session.current!!
        assertEquals(1, model.state.value.session.visits.size)
        assertEquals("gone", model.state.value.initialFragment)
        assertEquals(position(4), model.state.value.initialPosition)
        model.onInitialTarget(visit.id, InitialTargetOutcome.FRAGMENT_MISSING)
        assertEquals("gone", model.state.value.missingSection)
        assertFalse(model.state.value.session.current!!.fragmentPending)
        model.noticeShown()
        assertNull(model.state.value.missingSection)

        model.open("https://example.com/a.md")
        idle(model)
        assertNull(model.state.value.initialFragment)
        assertEquals(position(4), model.state.value.initialPosition)
    }

    @Test
    fun `Back cancels a pending fragment push, and root close is persisted before home is shown`() {
        val writer = HeldWriter()
        try {
            val model = model(repository(HttpTransport { _, _ -> result("# A\n\n## Part") }), writer.dispatcher)
            model.open("https://example.com/a.md")
            idle(model)
            val root = model.state.value.session
            writer.hold()
            model.followAnchor("part")
            writer.awaitQueued(1)
            model.back()
            assertEquals("# A\n\n## Part", model.state.value.document?.text)
            assertEquals(root, model.state.value.session)
            assertFalse(model.state.value.loading)

            model.back()
            writer.awaitQueued(3)
            assertEquals("# A\n\n## Part", model.state.value.document?.text)
            writer.release()
            pumpUntil { model.state.value.document == null }
            assertTrue(ReadingStateStore(database).session().isClosed)
            idle(model)
            assertNull(model.state.value.document)
            assertTrue(model.state.value.session.isClosed)
            assertTrue(ReadingStateStore(database).session().isClosed)
        } finally {
            writer.shutdown()
        }
    }

    @Test
    fun `root close keeps the document until the closed session is durable`() {
        val writer = HeldWriter()
        try {
            val model = model(repository(HttpTransport { _, _ -> result("# A") }), writer.dispatcher)
            model.open("https://example.com/a.md")
            idle(model)
            writer.hold()
            model.back()
            writer.awaitQueued(1)
            assertEquals("# A", model.state.value.document?.text)
            assertFalse(ReadingStateStore(database).session().isClosed)
            writer.release()
            pumpUntil { model.state.value.document == null }
            assertTrue(ReadingStateStore(database).session().isClosed)
        } finally {
            writer.shutdown()
        }
    }

    @Test
    fun `reopening reads the per-document position after a queued checkpoint`() {
        val writer = HeldWriter()
        try {
            val model = model(repository(HttpTransport { _, _ -> result("# A") }), writer.dispatcher)
            model.open("https://example.com/a.md")
            idle(model)
            val visit = model.state.value.session.current!!
            model.onPosition(visit.id, position(1), settled = true)
            idle(model)
            writer.hold()
            model.onPosition(visit.id, position(2), settled = true)
            model.open("https://example.com/a.md")
            writer.awaitQueued(2)
            writer.release()
            idle(model)
            assertEquals(position(2), model.state.value.initialPosition)
            assertEquals(position(2), ReadingStateStore(database).position(visit.identity))
        } finally {
            writer.shutdown()
        }
    }

    @Test
    fun `a second Back during a pending root close keeps it closing`() {
        val writer = HeldWriter()
        try {
            val model = model(repository(HttpTransport { _, _ -> result("# A") }), writer.dispatcher)
            model.open("https://example.com/a.md")
            idle(model)
            writer.hold()
            model.back()
            writer.awaitQueued(1)
            model.back()
            writer.release()
            idle(model)
            assertNull(model.state.value.document)
            assertTrue(ReadingStateStore(database).session().isClosed)
        } finally {
            writer.shutdown()
        }
    }

    @Test
    fun `anchor push neither shows progress nor clears the displayed document's attention`() {
        val writer = HeldWriter()
        try {
            val model = model(repository(HttpTransport { _, _ -> result("# A\n\n## Part") }), writer.dispatcher)
            model.open("https://example.com/a.md")
            idle(model)
            model.report(IOException("Refresh failed"))
            writer.hold()
            model.followAnchor("part")
            writer.awaitQueued(1)
            assertFalse(model.state.value.loading)
            assertEquals("Refresh failed", model.state.value.error)
            writer.release()
            idle(model)
            assertEquals("part", model.state.value.initialFragment)
            assertEquals("Refresh failed", model.state.value.error)
            assertFalse(model.state.value.loading)
        } finally {
            writer.shutdown()
        }
    }

    @Test
    fun `a failed opening that replaces an anchor push after its write keeps the displayed stack durable`() {
        val writer = HeldWriter()
        try {
            val model = model(repository(HttpTransport { url, _ ->
                if (url.endsWith("b.md")) throw IOException("B unavailable") else result("# A\n\n## Part")
            }), writer.dispatcher)
            model.open("https://example.com/a.md")
            idle(model)
            val root = model.state.value.session.visits.map { it.id }
            writer.hold()
            model.followAnchor("part")
            writer.awaitQueued(1)
            writer.release()
            // The push's stack write lands; its display step is still queued on the paused main looper.
            writer.awaitDrained()
            assertEquals(2, ReadingStateStore(database).session().visits.size)
            model.open("https://example.com/b.md")
            idle(model)
            assertEquals(root, model.state.value.session.visits.map { it.id })
            assertEquals(root, ReadingStateStore(database).session().visits.map { it.id })
        } finally {
            writer.shutdown()
        }
    }

    @Test
    fun `Back to an earlier visit of the same document is quiet and a second Back does not cancel it`() {
        val writer = HeldWriter()
        try {
            val model = model(repository(HttpTransport { _, _ -> result("# A\n\n## Part") }), writer.dispatcher)
            model.open("https://example.com/a.md")
            idle(model)
            val root = model.state.value.session.current!!
            model.followAnchor("part")
            idle(model)
            model.report(IOException("Refresh failed"))
            writer.hold()
            model.back()
            writer.awaitQueued(1)
            assertFalse(model.state.value.loading)
            assertEquals("Refresh failed", model.state.value.error)
            val queued = writer.queued()
            val displayed = model.state.value
            assertTrue(model.back())
            // The second Back neither cancels, re-saves nor pops further.
            assertSame(displayed, model.state.value)
            assertEquals(queued, writer.queued())
            writer.release()
            idle(model)
            assertEquals(listOf(root.id), model.state.value.session.visits.map { it.id })
            assertEquals(listOf(root.id), ReadingStateStore(database).session().visits.map { it.id })
            assertEquals("# A\n\n## Part", model.state.value.document?.text)
            assertEquals("Refresh failed", model.state.value.error)
            assertFalse(model.state.value.loading)
        } finally {
            writer.shutdown()
        }
    }

    @Test
    fun `Back on the home screen changes nothing`() {
        val model = model(repository(HttpTransport { _, _ -> result("# A") }))
        model.report(IOException("Earlier failure"))
        assertFalse("Back on the home screen is left to the system", model.back())
        assertFalse(model.state.value.loading)
        assertEquals("Earlier failure", model.state.value.error)
        idle(model)
        assertNull(model.state.value.document)
        assertEquals("Earlier failure", model.state.value.error)
    }

    private fun position(offset: Int) = ReadingPosition(offset, 1, 0.5f, 0.1f, offset, 0)

    /** A serial writer that can be held, so tests control when queued reading-state writes run. */
    private inner class HeldWriter {
        val executor = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, LinkedBlockingQueue())
        val dispatcher = executor.asCoroutineDispatcher()
        private val release = CountDownLatch(1)

        fun hold() {
            val held = CountDownLatch(1)
            executor.execute {
                held.countDown()
                release.await(10, TimeUnit.SECONDS)
            }
            check(held.await(10, TimeUnit.SECONDS))
        }

        fun awaitQueued(count: Int) = pumpUntil { executor.queue.size >= count }

        fun queued() = executor.queue.size

        /** Waits, without running main-looper work, until every write queued so far has finished. */
        fun awaitDrained() {
            // The writer is single-threaded and FIFO, so a sentinel completing means all earlier writes did.
            executor.submit {}.get(10, TimeUnit.SECONDS)
        }

        fun release() = release.countDown()

        fun shutdown() {
            release()
            executor.shutdown()
        }
    }

    private fun idle(model: SourcesViewModel) {
        pumpUntil { model.viewModelScope.coroutineContext[Job]!!.children.none { !it.isCompleted } }
    }

    @Test
    fun `links resolve against the displayed document and GitHub files fall back to an external handler`() {
        val repository = repository(HttpTransport { url, _ ->
            when {
                url.endsWith("/a.md") -> result("# A")
                url == "https://api.github.com/repos/o/r/contents/LICENSE?ref=main" ->
                    HttpResult(200, """{"type":"file"}""".toByteArray(), "application/json", null, null)
                else -> HttpResult(404, byteArrayOf(), null, null, null)
            }
        })
        val model = model(repository)
        assertTrue(model.resolveLink("b.md") is LinkTarget.Unresolvable)
        model.open("https://example.com/docs/a.md")
        pumpUntil { model.state.value.document != null && !model.state.value.loading }
        assertEquals(LinkTarget.Internal("https://example.com/docs/b.md"), model.resolveLink("b.md"))
        val session = model.state.value.session
        val link = model.resolveLink("https://github.com/o/r/tree/main/LICENSE") as LinkTarget.Internal
        model.follow(link.url)
        pumpUntil { model.state.value.externalLink != null }
        assertEquals("https://github.com/o/r/blob/main/LICENSE", model.state.value.externalLink)
        assertFalse(model.state.value.loading)
        assertNull(model.state.value.error)
        assertEquals(session, model.state.value.session)
        model.externalLinkShown()
        assertNull(model.state.value.externalLink)
    }

    @Test
    fun `a cancelled GitHub file fallback opens nothing and keeps the newer opening loading`() {
        val fileStarted = CountDownLatch(1)
        val fileRelease = CountDownLatch(1)
        val bStarted = CountDownLatch(1)
        val bRelease = CountDownLatch(1)
        val repository = repository(HttpTransport { url, _ ->
            when {
                url == "https://api.github.com/repos/o/r/contents/LICENSE?ref=main" -> {
                    fileStarted.countDown()
                    check(fileRelease.await(10, TimeUnit.SECONDS))
                    HttpResult(200, """{"type":"file"}""".toByteArray(), "application/json", null, null)
                }
                url.startsWith("https://example.com/") -> {
                    bStarted.countDown()
                    check(bRelease.await(10, TimeUnit.SECONDS))
                    result("# B")
                }
                else -> HttpResult(404, byteArrayOf(), null, null, null)
            }
        })
        try {
            val model = model(repository)
            model.open("https://github.com/o/r/tree/main/LICENSE")
            pumpUntil { fileStarted.count == 0L }
            val fileJob = scope!!.children.single { !it.isCompleted }
            model.open("https://example.com/b.md")
            pumpUntil { bStarted.count == 0L }
            fileRelease.countDown()
            pumpUntil { fileJob.isCompleted }
            assertNull(model.state.value.externalLink)
            assertTrue(model.state.value.loading)
            bRelease.countDown()
            pumpUntil { model.state.value.document?.text == "# B" }
            assertNull(model.state.value.externalLink)
            assertFalse(model.state.value.loading)
        } finally {
            fileRelease.countDown()
            bRelease.countDown()
        }
    }

    private fun repository(http: HttpTransport) = DocumentRepository(database, directory, http,
        GitHubRefResolver { _, _, _ -> error("Not a GitHub source") })

    private fun model(
        repository: DocumentRepository,
        writer: CoroutineDispatcher? = null,
        settle: Boolean = true,
    ): SourcesViewModel {
        val model = if (writer == null) {
            SourcesViewModel(RuntimeEnvironment.getApplication(), { repository }, { ReadingStateStore(database) })
        } else {
            SourcesViewModel(RuntimeEnvironment.getApplication(), { repository }, { ReadingStateStore(database) },
                writer)
        }
        store.put("sources-${++models}", model)
        scope = model.viewModelScope.coroutineContext[Job]
        if (settle) pumpUntil { scope!!.children.none { !it.isCompleted } }
        return model
    }

    private fun result(text: String) = HttpResult(200, text.toByteArray(), "text/plain", null, null)

    private fun pumpUntil(predicate: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!predicate() && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            Thread.sleep(5)
        }
        assertTrue("Asynchronous operation did not reach the expected state", predicate())
    }
}
