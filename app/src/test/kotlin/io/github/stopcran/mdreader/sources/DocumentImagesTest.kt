package io.github.stopcran.mdreader.sources

import android.graphics.Bitmap
import io.github.stopcran.mdreader.core.DocumentSource
import io.github.stopcran.mdreader.core.ImagePolicy
import io.github.stopcran.mdreader.data.HttpResult
import io.github.stopcran.mdreader.data.HttpTransport
import io.github.stopcran.mdreader.data.ImageStore
import io.github.stopcran.mdreader.data.OpenDocument
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DocumentImagesTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun `same document retry keeps offline files and errors visible until recovery`() = runBlocking {
        val bytes = png()
        var offline = true
        val store = ImageStore(temporary.newFolder(), HttpTransport { url, _ ->
            if (offline && url.endsWith("/missing.png")) throw IOException("offline")
            HttpResult(200, bytes, "image/png", null, null)
        }, syncDirectory = {})
        val updates = mutableListOf<ImagesState>()
        var done = CompletableDeferred<ImagesState>()
        val loader = DocumentImages(this, { store }) {
            updates.add(it)
            if (it.total > 0 && !it.loading) done.complete(it)
        }
        val document = document("![saved](saved.png) and ![missing](missing.png)")
        loader.open(document)
        val first = withTimeout(10_000) { done.await() }

        offline = false
        updates.clear()
        done = CompletableDeferred()
        loader.open(document, refresh = true)
        val recovered = withTimeout(10_000) { done.await() }

        assertEquals("Retry replaced the published snapshot", first.copy(loading = true), updates.first())
        assertTrue("Retry hid a saved image", updates.all { it.total == 2 && "saved.png" in it.files })
        assertTrue("Retry hid the error before recovery",
            updates.takeWhile { "missing.png" !in it.files }.all { it.failures == first.failures })
        assertEquals(setOf("saved.png", "missing.png"), recovered.files.keys)
        assertTrue(recovered.failures.isEmpty())

        updates.clear()
        loader.open(document("![other](other.png)"))
        assertEquals("Changed Markdown should start from empty image state", listOf(ImagesState()), updates)
    }

    @Test
    fun `cancelled retry cannot publish after changed content opens`() = runBlocking {
        assertCancelledRetryPublishesNothing(changedContent = true)
    }

    @Test
    fun `cancelled retry cannot publish after unchanged content retries again`() = runBlocking {
        assertCancelledRetryPublishesNothing(changedContent = false)
    }

    @Test
    fun `retry that fails before loading merges errors and keeps the published images`() = runBlocking {
        val bytes = png()
        var unavailable = false
        val store = ImageStore(temporary.newFolder(), HttpTransport { url, _ ->
            if (url.endsWith("/missing.png")) throw IOException("offline")
            HttpResult(200, bytes, "image/png", null, null)
        }, syncDirectory = {})
        var done = CompletableDeferred<ImagesState>()
        val loader = DocumentImages(this, { if (unavailable) throw IOException("store unavailable") else store }) {
            if (it.total > 0 && !it.loading) done.complete(it)
        }
        val document = document("![image](image.png) and ![missing](missing.png)")
        loader.open(document)
        val first = withTimeout(10_000) { done.await() }
        assertEquals(mapOf("missing.png" to "offline"), first.failures)
        assertEquals(setOf("image.png"), first.files.keys)

        unavailable = true
        done = CompletableDeferred()
        loader.open(document, refresh = true)
        val failed = withTimeout(10_000) { done.await() }

        assertEquals(first.total, failed.total)
        assertEquals(first.files, failed.files)
        assertEquals(mapOf("missing.png" to "offline", "" to "store unavailable"), failed.failures)
    }

    @Test
    fun `changed image base or source identity resets image state`() = runBlocking {
        val bytes = png()
        val store = ImageStore(temporary.newFolder(), HttpTransport { _, _ ->
            HttpResult(200, bytes, "image/png", null, null)
        }, syncDirectory = {})
        val updates = mutableListOf<ImagesState>()
        var done = CompletableDeferred<ImagesState>()
        val loader = DocumentImages(this, { store }) {
            updates.add(it)
            if (it.total > 0 && !it.loading) done.complete(it)
        }
        val text = "![image](image.png)"
        val base = "https://example.com/doc.md"
        val moved = "https://example.com/v2/doc.md"
        val variants = listOf(
            OpenDocument(DocumentSource(base, base, moved, null, "doc"), text, 0, true),
            OpenDocument(DocumentSource("web:other", base, moved, null, "doc"), text, 0, true),
        )
        loader.open(document(text))
        withTimeout(10_000) { done.await() }
        for (variant in variants) {
            updates.clear()
            done = CompletableDeferred()
            loader.open(variant, refresh = true)
            assertEquals("${variant.source} should start from empty image state", ImagesState(), updates.first())
            withTimeout(10_000) { done.await() }
        }
    }

    @Test
    fun `failed retry keeps offline completeness and reports image error`() = runBlocking {
        var fail = false
        val bytes = png()
        val store = ImageStore(temporary.newFolder(), HttpTransport { _, _ ->
            if (fail) throw IOException("offline")
            HttpResult(200, bytes, "image/png", null, null)
        }, syncDirectory = {})
        var done = CompletableDeferred<ImagesState>()
        val loader = DocumentImages(this, { store }) { if (it.total > 0 && !it.loading) done.complete(it) }
        val document = document("![image](image.png)")
        loader.open(document)
        val first = withTimeout(10_000) { done.await() }
        fail = true
        done = CompletableDeferred()
        loader.open(document, refresh = true)
        val second = withTimeout(10_000) { done.await() }
        assertEquals(first.files, second.files)
        assertEquals(1, second.failures.size)
        assertEquals(1, second.total)
    }

    @Test
    fun `pre-move directory sync error keeps displayed predecessor and reports refresh failure`() = runBlocking {
        var fail = false
        val bytes = png()
        val store = ImageStore(temporary.newFolder(), HttpTransport { _, _ ->
            HttpResult(200, bytes, "image/png", null, null)
        }, syncDirectory = { if (fail) throw IOException("directory fsync failed") })
        var done = CompletableDeferred<ImagesState>()
        val loader = DocumentImages(this, { store }) { if (it.total > 0 && !it.loading) done.complete(it) }
        val document = document("![image](image.png)")
        loader.open(document)
        val first = withTimeout(10_000) { done.await() }
        fail = true
        done = CompletableDeferred()
        loader.open(document, refresh = true)
        val second = withTimeout(10_000) { done.await() }
        assertEquals(first.files, second.files)
        assertTrue(second.files.values.all { it.file.isFile })
        assertEquals(mapOf("image.png" to "directory fsync failed"), second.failures)
        assertEquals(1, second.total)
    }

    @Test
    fun `post-move sync error shows live new copy and reports refresh failure`() = runBlocking {
        var failNextPostMove = false
        var syncs = 0
        val bytes = png()
        val store = ImageStore(temporary.newFolder(), HttpTransport { _, _ ->
            HttpResult(200, bytes, "image/png", null, null)
        }, syncDirectory = {
            // Each publication syncs after the bytes rename (odd call) and after the manifest move (even call).
            if (++syncs % 2 == 0 && failNextPostMove) throw IOException("directory fsync failed")
        })
        var done = CompletableDeferred<ImagesState>()
        val loader = DocumentImages(this, { store }) { if (it.total > 0 && !it.loading) done.complete(it) }
        val document = document("![image](image.png)")
        loader.open(document)
        val first = withTimeout(10_000) { done.await() }
        failNextPostMove = true
        done = CompletableDeferred()
        loader.open(document, refresh = true)
        val second = withTimeout(10_000) { done.await() }
        val shown = second.files.getValue("image.png")
        assertTrue(shown != first.files.getValue("image.png"))
        assertEquals(store.cached("https://example.com/image.png"), shown)
        assertEquals(mapOf("image.png" to "directory fsync failed"), second.failures)
    }

    @Test
    fun `distinct target count includes unsupported and over limit targets without fetching them`() = runBlocking {
        val requests = AtomicInteger()
        val bytes = png()
        val store = ImageStore(temporary.newFolder(), HttpTransport { _, _ ->
            requests.incrementAndGet()
            HttpResult(200, bytes, "image/png", null, null)
        }, syncDirectory = {})
        val done = CompletableDeferred<ImagesState>()
        val loader = DocumentImages(this, { store }) { if (it.total > 0 && !it.loading) done.complete(it) }
        val text = "![unsafe](file:///secret)\n\n" +
            (1..33).joinToString("\n\n") { "![image](image.png?$it)" } + "\n\n![again](image.png?1)"
        loader.open(document(text))
        val state = withTimeout(10_000) { done.await() }
        assertEquals(34, state.total)
        assertEquals(31, requests.get())
        assertEquals(31, state.files.size)
        assertEquals(setOf("file:///secret"), state.failures.keys)
    }

    @Test
    fun `document byte budget reports incompleteness while text is immediately independent`() = runBlocking {
        val bytes = png().copyOf(ImagePolicy.MAX_BYTES)
        val store = ImageStore(temporary.newFolder(), HttpTransport { _, _ ->
            HttpResult(200, bytes, "image/png", null, null)
        }, syncDirectory = {})
        val done = CompletableDeferred<ImagesState>()
        val loader = DocumentImages(this, { store }) { if (it.total > 0 && !it.loading) done.complete(it) }
        loader.open(document((1..10).joinToString("\n\n") { "![image](image.png?$it)" }))
        val state = withTimeout(10_000) { done.await() }
        assertEquals(8, state.files.size)
        assertEquals(2, state.failures.size)
        assertTrue(state.files.values.sumOf { it.size } <= ImagePolicy.DOCUMENT_BYTES)
    }

    @Test
    fun `alias targets are fetched once and keep one live shared copy across refreshes`() = runBlocking {
        val requests = AtomicInteger()
        val bytes = png()
        val store = ImageStore(temporary.newFolder(), HttpTransport { _, _ ->
            requests.incrementAndGet()
            HttpResult(200, bytes, "image/png", null, null)
        }, syncDirectory = {})
        var done = CompletableDeferred<ImagesState>()
        val loader = DocumentImages(this, { store }) { if (it.total > 0 && !it.loading) done.complete(it) }
        val document = document("![a](image.png) and ![b](./image.png)")
        loader.open(document)
        val first = withTimeout(10_000) { done.await() }
        done = CompletableDeferred()
        loader.open(document, refresh = true)
        val second = withTimeout(10_000) { done.await() }
        assertEquals(2, requests.get())
        for (state in listOf(first, second)) assertEquals(setOf("image.png", "./image.png"), state.files.keys)
        assertEquals(1, second.files.values.toSet().size)
        assertTrue(second.files.values.all { it.file.isFile })
        assertTrue(second.failures.toString(), second.failures.isEmpty())
    }

    private suspend fun assertCancelledRetryPublishesNothing(changedContent: Boolean) = coroutineScope {
        val bytes = png()
        val retryStarted = CompletableDeferred<Unit>()
        val releaseRetry = CompletableDeferred<Unit>()
        val retryReleased = CompletableDeferred<Unit>()
        val downloads = AtomicInteger()
        val transport = object : HttpTransport {
            override fun get(url: String, headers: Map<String, String>): HttpResult {
                if (url.endsWith("/missing.png")) throw IOException("offline")
                return HttpResult(200, bytes, "image/png", null, null)
            }

            override suspend fun getCancellable(url: String, headers: Map<String, String>): HttpResult {
                if (url.endsWith("/image.png") && downloads.incrementAndGet() == 2) {
                    retryStarted.complete(Unit)
                    // Finish the old response only after the replacement has published its own state.
                    withContext(NonCancellable) { withTimeout(10_000) { releaseRetry.await() } }
                    retryReleased.complete(Unit)
                }
                return get(url, headers)
            }
        }
        val store = ImageStore(temporary.newFolder(), transport, syncDirectory = {})
        val updates = mutableListOf<ImagesState>()
        var done = CompletableDeferred<ImagesState>()
        val loader = DocumentImages(this, { store }) {
            updates.add(it)
            if (it.total > 0 && !it.loading) done.complete(it)
        }
        val document = document("![image](image.png) and ![missing](missing.png)")
        loader.open(document)
        val first = withTimeout(10_000) { done.await() }
        assertEquals(setOf("image.png"), first.files.keys)
        assertEquals(mapOf("missing.png" to "offline"), first.failures)

        try {
            loader.open(document, refresh = true)
            withTimeout(10_000) { retryStarted.await() }
            val retry = coroutineContext.job.children.single()
            updates.clear()
            done = CompletableDeferred()
            if (changedContent) {
                loader.open(document("# Replacement"))
                assertEquals(listOf(ImagesState()), updates)
            } else {
                loader.open(document, refresh = true)
                assertEquals(listOf(first.copy(loading = true)), updates)
                withTimeout(10_000) { done.await() }
                for (state in updates) {
                    assertEquals(state.toString(), first.total, state.total)
                    assertEquals(state.toString(), setOf("image.png"), state.files.keys)
                    assertEquals(state.toString(), mapOf("missing.png" to "offline"), state.failures)
                }
                assertTrue("The replacement retry did not finish", !updates.last().loading)
            }
            assertTrue("The in-flight retry was not cancelled", retry.isCancelled)
            val replacementUpdates = updates.toList()

            releaseRetry.complete(Unit)
            withTimeout(10_000) { retryReleased.await() }
            withTimeout(10_000) { retry.join() }

            assertEquals("Cancelled retry published a late state", replacementUpdates, updates)
            assertTrue("Cancellation reported a general error", updates.none { "" in it.failures })
        } finally {
            releaseRetry.complete(Unit)
            loader.open(null)
        }
    }

    private fun document(text: String): OpenDocument {
        val base = "https://example.com/doc.md"
        return OpenDocument(DocumentSource(base, base, base, null, "doc"), text, 0, true)
    }

    private fun png(): ByteArray {
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            bitmap.recycle()
            it.toByteArray()
        }
    }
}
