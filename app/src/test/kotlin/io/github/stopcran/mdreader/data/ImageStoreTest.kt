package io.github.stopcran.mdreader.data

import android.graphics.Bitmap
import io.github.stopcran.mdreader.core.ImagePolicy
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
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
        val store = ImageStore(directory, HttpTransport { _, _ -> HttpResult(200, png(), "image/png", null, null) }, {})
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
    fun `cancelling a trickling download disconnects and leaves no partial files`() = runBlocking {
        val directory = temporary.newFolder()
        val kept = ImageStore(directory, HttpTransport { _, _ -> HttpResult(200, png(), "image/png", null, null) }, {})
            .load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        val before = directory.listFiles()!!.map { it.name }.toSet()
        ServerSocket(0).use { server ->
            val streaming = CompletableFuture<Unit>()
            val closed = CompletableFuture<Boolean>()
            Thread {
                try {
                    server.accept().use { socket ->
                        socket.getInputStream().bufferedReader().lineSequence().first { it.isEmpty() }
                        val output = socket.getOutputStream()
                        output.write(("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: 1000000\r\n" +
                            "Connection: close\r\n\r\n").toByteArray())
                        streaming.complete(Unit)
                        while (true) { output.write(0); output.flush(); Thread.sleep(50) }
                    }
                } catch (_: IOException) {
                    closed.complete(true)
                } catch (_: NoSuchElementException) {
                    closed.complete(true)
                } catch (_: InterruptedException) {
                    closed.complete(false)
                }
            }.apply { isDaemon = true; start() }
            val remote = "http://127.0.0.1:${server.localPort}/slow.png"
            val store = ImageStore(directory, syncDirectory = {})
            val job = launch(Dispatchers.IO) { store.load(remote, false, setOf(remote), ImagePolicy.DOCUMENT_BYTES) }
            streaming.get(5, TimeUnit.SECONDS)
            delay(200)
            job.cancel()
            withTimeout(3_000) { job.join() }
            assertTrue(closed.get(3, TimeUnit.SECONDS))
            assertNull(store.cached(remote))
            assertEquals(kept, store.cached(url))
        }
        assertEquals(before, directory.listFiles()!!.map { it.name }.toSet())
    }

    @Test
    fun `unsupported atomic manifest replace fails publication and keeps the old copy`() = runBlocking {
        val directory = temporary.newFolder()
        val http = HttpTransport { _, _ -> HttpResult(200, png(), "image/png", null, null) }
        val old = ImageStore(directory, http, {}).load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        var syncs = 0
        val failing = ImageStore(directory, http, { syncs++ }) { source, _ ->
            throw java.nio.file.AtomicMoveNotSupportedException(source.path, null, "no atomic move")
        }
        val failure = runCatching { failing.load(url, true, setOf(url), ImagePolicy.DOCUMENT_BYTES) }.exceptionOrNull()
        assertTrue(failure.toString(), failure is IOException && failure.message!!.contains("Atomic"))
        assertEquals("only the bytes rename is synced", 1, syncs)
        assertEquals(old, failing.cached(url))
        assertEquals(listOf(old.file), directory.listFiles()!!.filter { it.extension == "image" })
        assertTrue(directory.listFiles()!!.none { it.extension in listOf("new", "tmp") })
    }

    @Test
    fun `refresh syncs bytes rename and manifest move before deleting predecessor bytes`() = runBlocking {
        val directory = temporary.newFolder()
        val bytes = png()
        val http = HttpTransport { _, _ -> HttpResult(200, bytes, "image/png", null, null) }
        val old = ImageStore(directory, http, {}).load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        val events = mutableListOf<String>()
        val store = ImageStore(directory, http, { synced ->
            assertEquals(directory, synced)
            assertTrue(old.file.exists())
            val meta = directory.listFiles()!!.single { it.extension == "meta" }
            val fresh = directory.listFiles()!!.single { it.extension == "image" && it != old.file }
            assertArrayEquals(bytes, fresh.readBytes())
            assertEquals(if ("move" in events) fresh.name else old.file.name, meta.readText())
            events += "sync"
        }) { source, target ->
            events += "move"
            assertTrue(old.file.exists())
            assertEquals(old.file.name, target.readText())
            assertArrayEquals(bytes, File(directory, source.readText()).readBytes())
            Files.move(source.toPath(), target.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }
        val fresh = store.load(url, true, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        assertEquals(listOf("sync", "move", "sync"), events)
        assertEquals(fresh, store.cached(url))
        assertEquals(listOf(fresh.file), directory.listFiles()!!.filter { it.extension == "image" })
        assertTrue(!old.file.exists() && directory.listFiles()!!.none { it.extension == "new" })
    }

    @Test
    fun `bytes rename sync failure deletes unpublished bytes and keeps the old pointer`() = runBlocking {
        val directory = temporary.newFolder()
        val http = HttpTransport { _, _ -> HttpResult(200, png(), "image/png", null, null) }
        val old = ImageStore(directory, http, {}).load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        val store = ImageStore(directory, http, { throw IOException("directory fsync failed") })
        assertThrows(IOException::class.java) {
            runBlocking { store.load(url, true, setOf(url), ImagePolicy.DOCUMENT_BYTES) }
        }
        assertEquals(old, store.cached(url))
        assertEquals(listOf(old.file), directory.listFiles()!!.filter { it.extension == "image" })
        assertTrue(directory.listFiles()!!.none { it.extension in listOf("new", "tmp") })
    }

    @Test
    fun `post-move sync failure keeps both generations and later cleanup retries`() = runBlocking {
        val directory = temporary.newFolder()
        val bytes = png()
        val http = HttpTransport { _, _ -> HttpResult(200, bytes, "image/png", null, null) }
        val old = ImageStore(directory, http, {}).load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        val failure = IOException("directory fsync failed")
        var syncs = 0
        // Sync 1 follows the bytes rename; sync 2 follows the manifest move.
        val store = ImageStore(directory, http, { if (++syncs == 2) throw failure })
        val actual = runCatching { store.load(url, true, setOf(url), ImagePolicy.DOCUMENT_BYTES) }.exceptionOrNull()
        assertEquals(failure, actual)
        val fresh = requireNotNull(store.cached(url))
        assertTrue(fresh.file != old.file)
        assertArrayEquals(bytes, fresh.file.readBytes())
        assertArrayEquals(bytes, old.file.readBytes())
        assertEquals(setOf(old.file, fresh.file), directory.listFiles()!!.filter { it.extension == "image" }.toSet())
        assertTrue(directory.listFiles()!!.none { it.extension in listOf("new", "tmp") })
        // A persistently failing startup sync still opens the store and serves the live copy.
        assertEquals(fresh, ImageStore(directory, syncDirectory = { throw failure }).cached(url))
        assertTrue(old.file.exists() && fresh.file.exists())
        // The next publication retries the sync and removes the orphan first.
        val latest = store.load(url, true, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        assertEquals(listOf(latest.file), directory.listFiles()!!.filter { it.extension == "image" })
        assertEquals(latest, ImageStore(directory, syncDirectory = {}).cached(url))
    }

    @Test
    fun `first publication post-move sync failure retains bytes referenced by live manifest`() = runBlocking {
        val directory = temporary.newFolder()
        val bytes = png()
        var syncs = 0
        val store = ImageStore(directory, HttpTransport { _, _ -> HttpResult(200, bytes, "image/png", null, null) },
            { if (++syncs == 2) throw IOException("directory fsync failed") })
        assertThrows(IOException::class.java) {
            runBlocking { store.load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES) }
        }
        val fresh = requireNotNull(store.cached(url))
        assertArrayEquals(bytes, fresh.file.readBytes())
        assertEquals(listOf(fresh.file), directory.listFiles()!!.filter { it.extension == "image" })
    }

    @Test
    fun `cancelled download does not publish late bytes`() = runBlocking {
        lateinit var job: Job
        // Returns normally after cancellation, so only the check before publication can stop the late bytes.
        val store = ImageStore(temporary.newFolder(), object : HttpTransport {
            override fun get(url: String, headers: Map<String, String>) = error("Unused")
            override suspend fun getCancellable(url: String, headers: Map<String, String>): HttpResult {
                job.cancel()
                return HttpResult(200, png(), "image/png", null, null)
            }
        }, syncDirectory = {})
        job = launch(start = CoroutineStart.LAZY) { store.load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES) }
        job.start()
        job.join()
        assertNull(store.cached(url))
    }

    @Test
    fun `startup recovers atomic backup before cleaning orphan files`() = runBlocking {
        val directory = temporary.newFolder()
        val store = ImageStore(directory, HttpTransport { _, _ -> HttpResult(200, png(), "image/png", null, null) }, {})
        val saved = store.load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        val meta = directory.listFiles()!!.single { it.extension == "meta" }
        assertTrue(meta.renameTo(File("${meta.path}.bak")))
        assertEquals(saved, ImageStore(directory, syncDirectory = {}).cached(url))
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
        val store = ImageStore(directory, http, {})
        val saved = store.load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        fail = true
        try {
            store.load(url, true, setOf(url), ImagePolicy.DOCUMENT_BYTES)
            throw AssertionError("Refresh should fail")
        } catch (_: IOException) {
            assertArrayEquals(bytes, saved.file.readBytes())
        }
        val reopened = ImageStore(directory, http, {}).load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        assertEquals(saved, reopened)
    }

    @Test
    fun `rejects invalid raster MIME spoofing SVG oversize and document budget without replacing copy`() = runBlocking {
        val bytes = png()
        var response = HttpResult(200, bytes, "image/png", null, null)
        val store = ImageStore(temporary.newFolder(), HttpTransport { _, _ -> response }, {})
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
        val store = ImageStore(directory, HttpTransport { _, _ -> HttpResult(200, bytes, "image/png", null, null) }, {})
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
        val store = ImageStore(directory, HttpTransport { _, _ -> HttpResult(200, png(), "image/png", null, null) }, {})
        val saved = store.load(url, false, setOf(url), ImagePolicy.DOCUMENT_BYTES)
        val orphan = File(directory, "orphan.image").apply { writeText("partial") }
        val partial = File(directory, "partial.tmp").apply { writeText("partial") }
        ImageStore(directory, syncDirectory = {})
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
