package io.github.stopcran.mdreader.data

import android.graphics.Bitmap
import io.github.stopcran.mdreader.core.ImagePolicy
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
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
class ImageStoreTest {
    @get:Rule val temporary = TemporaryFolder()
    private val url = "https://example.com/image.png"

    @Test
    fun `failed atomic publication retains old pointer and cleans unpublished bytes`() = runBlocking {
        val directory = temporary.newFolder()
        val store = ImageStore(directory, HttpTransport { _, _ -> HttpResult(200, png(), "image/png", null, null) })
        val old = store.load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        val meta = directory.listFiles()!!.single { it.extension == "meta" }
        val blocked = File("${meta.path}.new").apply { mkdir() }
        File(blocked, "blocker").writeText("prevent opening atomic output")
        try {
            store.load(url, true, setOf(url), ImagePolicy.DOCUMENT_BYTES)
            throw AssertionError("Publication should fail")
        } catch (_: IOException) {
            assertEquals(old, store.cached(url))
            assertEquals(listOf(old.file), directory.listFiles()!!.filter { it.extension == "image" })
        }
    }

    @Test
    fun `successful refresh replaces the pointer and removes the predecessor bytes`() = runBlocking {
        val directory = temporary.newFolder()
        val store = ImageStore(directory, HttpTransport { _, _ -> HttpResult(200, png(), "image/png", null, null) })
        val old = store.load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        val fresh = store.load(url, true, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        assertEquals(fresh, store.cached(url))
        assertEquals(listOf(fresh.file), directory.listFiles()!!.filter { it.extension == "image" })
        assertTrue(!old.file.exists() && directory.listFiles()!!.none { it.extension == "new" })
    }

    @Test
    fun `cancelled download does not publish late bytes`() = runBlocking {
        lateinit var job: Job
        val store = ImageStore(temporary.newFolder(), HttpTransport { _, _ ->
            job.cancel()
            HttpResult(200, png(), "image/png", null, null)
        })
        job = launch(start = CoroutineStart.LAZY) { store.load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES) }
        job.start()
        job.join()
        assertNull(store.cached(url))
    }

    @Test
    fun `startup recovers atomic backup before cleaning orphan files`() = runBlocking {
        val directory = temporary.newFolder()
        val store = ImageStore(directory, HttpTransport { _, _ -> HttpResult(200, png(), "image/png", null, null) })
        val saved = store.load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        val meta = directory.listFiles()!!.single { it.extension == "meta" }
        assertTrue(meta.renameTo(File("${meta.path}.bak")))
        assertEquals(saved, ImageStore(directory).cached(url))
    }

    @Test
    fun `failed refresh keeps saved bytes and restart reads offline without network`() = runBlocking {
        val directory = temporary.newFolder()
        val bytes = png()
        var fail = false
        val http = HttpTransport { _, _ ->
            if (fail) throw IOException("offline")
            HttpResult(200, bytes, "image/png", null, null)
        }
        val store = ImageStore(directory, http)
        val saved = store.load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        fail = true
        try {
            store.load(url, true, setOf(url), ImagePolicy.DOCUMENT_BYTES)
            throw AssertionError("Refresh should fail")
        } catch (_: IOException) {
            assertArrayEquals(bytes, saved.file.readBytes())
        }
        val reopened = ImageStore(directory, http).load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        assertEquals(saved, reopened)
    }

    @Test
    fun `rejects invalid raster MIME spoofing SVG oversize and document budget without replacing copy`() = runBlocking {
        val bytes = png()
        var response = HttpResult(200, bytes, "image/png", null, null)
        val store = ImageStore(temporary.newFolder(), HttpTransport { _, _ -> response })
        val saved = store.load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        listOf(
            HttpResult(200, "<svg/>".toByteArray(), "image/svg+xml", null, null),
            HttpResult(200, bytes, "image/jpeg", null, null),
            HttpResult(200, "not an image".toByteArray(), "image/png", null, null),
            HttpResult(200, ByteArray(ImagePolicy.MAX_BYTES + 1), "image/png", null, null),
            HttpResult(404, bytes, "image/png", null, null),
        ).forEach {
            response = it
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { store.load(url, true, setOf(url), ImagePolicy.DOCUMENT_BYTES) }
            }
            assertEquals(saved, store.cached(url))
        }
        response = HttpResult(200, bytes, "image/png", null, null)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { store.load(url, true, setOf(url), bytes.size.toLong() - 1) }
        }
        Unit
    }

    @Test
    fun `store evicts oldest unpinned copies and never exceeds total byte budget`() = runBlocking {
        val directory = temporary.newFolder()
        val bytes = png().copyOf(ImagePolicy.MAX_BYTES)
        val store = ImageStore(directory, HttpTransport { _, _ -> HttpResult(200, bytes, "image/png", null, null) })
        store.load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        repeat(33) { index ->
            store.load("$url?$index", false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
            assertTrue(directory.listFiles()!!.sumOf { it.length() } <= ImagePolicy.STORE_BYTES)
        }
        assertNotNull(store.cached(url))
        assertNull(store.cached("$url?0"))
        assertNotNull(store.cached("$url?32"))
    }

    @Test
    fun `initialization removes interrupted bytes but preserves manifest referenced images`() = runBlocking {
        val directory = temporary.newFolder()
        val store = ImageStore(directory, HttpTransport { _, _ -> HttpResult(200, png(), "image/png", null, null) })
        val saved = store.load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        val orphan = File(directory, "orphan.image").apply { writeText("partial") }
        val partial = File(directory, "partial.tmp").apply { writeText("partial") }
        ImageStore(directory)
        assertTrue(saved.file.exists())
        assertFalse(orphan.exists())
        assertFalse(partial.exists())
    }

    @Test
    fun `decoder samples oversized raster to bounded bitmap`() {
        val bitmap = decodeImage(png(2048, 1024))
        assertEquals(512, bitmap.width)
        assertEquals(256, bitmap.height)
        bitmap.recycle()
    }

    private fun png(width: Int = 2, height: Int = 2): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            bitmap.recycle()
            it.toByteArray()
        }
    }
}
