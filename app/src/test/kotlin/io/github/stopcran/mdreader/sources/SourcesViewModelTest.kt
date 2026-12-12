package io.github.stopcran.mdreader.sources

import android.os.Looper
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import io.github.stopcran.mdreader.core.GitHubRefResolver
import io.github.stopcran.mdreader.data.DocumentDatabase
import io.github.stopcran.mdreader.data.DocumentRepository
import io.github.stopcran.mdreader.data.HttpResult
import io.github.stopcran.mdreader.data.HttpTransport
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Job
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
            repository.open("https://example.com/a.md")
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

    private fun repository(http: HttpTransport) = DocumentRepository(database, directory, http,
        GitHubRefResolver { _, _, _ -> error("Not a GitHub source") })

    private fun model(repository: DocumentRepository): SourcesViewModel {
        val model = SourcesViewModel(RuntimeEnvironment.getApplication()) { repository }
        store.put("sources", model)
        scope = model.viewModelScope.coroutineContext[Job]
        pumpUntil { scope!!.children.none { !it.isCompleted } }
        return model
    }

    private fun result(text: String) = HttpResult(200, text.toByteArray(), "text/plain", null, null)

    private fun pumpUntil(predicate: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!predicate() && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        assertTrue("Asynchronous operation did not reach the expected state", predicate())
    }
}
