package io.github.stopcran.mdreader.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.AtomicFile
import android.util.Log
import io.github.stopcran.mdreader.core.ImagePolicy
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class StoredImage(val file: File, val size: Long)

/** All disk work is serialized, but network waits are not. Metadata is the atomic publication pointer. */
class ImageStore(
    private val directory: File,
    private val http: HttpTransport = UrlConnectionTransport(
        ImagePolicy.MAX_BYTES, ImagePolicy.contentTypes.joinToString(), TRANSFER_TIMEOUT_MS,
    ),
    private val syncDirectory: (File) -> Unit = ::syncImageDirectory,
    private val moveManifest: (File, File) -> Unit = { source, target ->
        Files.move(source.toPath(), target.toPath(),
            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    },
) {
    init {
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create image store" }
        synchronized(this) {
            removeOrphans()
            files().filter { it.extension in listOf("tmp", "new") }.forEach { delete(it) }
        }
    }

    /**
     * A publication whose directory sync failed leaves its predecessor unreferenced. Delete such bytes only
     * after a successful sync; otherwise keep them and retry at the next startup or publication.
     */
    private fun removeOrphans() {
        val retained = metadata().mapNotNull { readPointer(it) }.toSet()
        val obsolete = files().filter { it.extension == "image" && it.name !in retained }
        if (obsolete.isEmpty()) return
        try {
            syncDirectory(directory)
        } catch (failure: IOException) {
            Log.w("MDReader", "Keeping unreferenced images: directory sync failed", failure)
            return
        }
        obsolete.forEach { delete(it) }
    }

    @Synchronized
    fun cached(url: String): StoredImage? {
        val meta = File(directory, "${key(url)}.meta")
        val name = readPointer(meta) ?: return null
        val file = File(directory, name)
        return if (!file.isFile || file.length() !in 1..ImagePolicy.MAX_BYTES.toLong()) {
            Log.w("MDReader", "Stored image is missing or oversized: ${meta.name}")
            null
        } else {
            StoredImage(file, file.length())
        }
    }

    suspend fun load(url: String, refresh: Boolean, pinned: Set<String>, remainingBytes: Long): StoredImage {
        if (!refresh) cached(url)?.let {
            require(it.size <= remainingBytes) { "Document image budget exceeded" }
            return it
        }
        val response = http.getCancellable(url, emptyMap())
        require(response.status == HttpURLConnection.HTTP_OK) { "Image download failed (HTTP ${response.status})" }
        require(response.bytes.size in 1..ImagePolicy.MAX_BYTES && response.bytes.size <= remainingBytes) {
            "Document image budget exceeded"
        }
        val mime = response.contentType?.substringBefore(';')?.trim()?.lowercase()
        require(mime in ImagePolicy.contentTypes) { "Unsupported image content type" }
        decodeImage(response.bytes, mime).recycle()
        currentCoroutineContext().ensureActive()
        return publish(url, response.bytes, pinned)
    }

    @Synchronized
    private fun publish(url: String, bytes: ByteArray, pinned: Set<String>): StoredImage {
        removeOrphans()
        val old = cached(url)
        val protected = pinned.map(::key).toSet() + key(url)
        val candidates = metadata().sortedBy { it.lastModified() }
        for (meta in candidates) {
            if (diskBytes() + bytes.size + POINTER_BYTES <= ImagePolicy.STORE_BYTES &&
                metadata().size < MAX_STORED_IMAGES) break
            if (meta.nameWithoutExtension !in protected) {
                readPointer(meta)?.let { delete(File(directory, it)) }
                AtomicFile(meta).delete()
                check(!meta.exists()) { "Cannot evict image metadata" }
            }
        }
        require(diskBytes() + bytes.size + POINTER_BYTES <= ImagePolicy.STORE_BYTES &&
            metadata().size < MAX_STORED_IMAGES) { "Image store is full" }
        val file = File(directory, "${UUID.randomUUID()}.image")
        val temporary = File(directory, "${file.name}.tmp")
        var published = false
        try {
            FileOutputStream(temporary).use { it.write(bytes); it.fd.sync() }
            check(temporary.renameTo(file)) { "Cannot publish image bytes" }
            // Persist the bytes' name before any pointer can refer to it.
            syncDirectory(directory)
            val meta = File(directory, "${key(url)}.meta")
            writeManifest(meta, file.name)
            // Once the pointer moved, the new bytes are live: a failed readback must not delete them.
            published = true
            // A failed sync leaves the pointer live but its durability unknown. Keep both generations.
            syncDirectory(directory)
            check(readPointer(meta) == file.name) { "Cannot publish image metadata" }
        } finally {
            if (temporary.exists()) delete(temporary)
            if (!published && file.exists()) delete(file)
        }
        old?.file?.takeIf { it != file }?.let(::delete)
        return StoredImage(file, bytes.size.toLong())
    }

    private fun writeManifest(meta: File, name: String) {
        val pending = File("${meta.path}.new")
        try {
            FileOutputStream(pending).use { it.write(name.toByteArray(Charsets.UTF_8)); it.fd.sync() }
            // An explicit atomic replace: AtomicFile only logs a failed rename over an existing pointer.
            try {
                moveManifest(pending, meta)
            } catch (unsupported: AtomicMoveNotSupportedException) {
                // Never fall back to a non-atomic replace: fail and keep the previous copy.
                throw IOException("Atomic image manifest replace is not supported", unsupported)
            }
        } finally {
            if (pending.isFile) delete(pending)
        }
    }

    private fun readPointer(meta: File): String? {
        val atomic = AtomicFile(meta)
        if (!meta.exists() && !File("${meta.path}.bak").exists()) return null
        val name = atomic.openRead().use {
            String(io.github.stopcran.mdreader.core.DocumentPolicy.readBounded(it, POINTER_BYTES), Charsets.UTF_8)
        }
        require(Regex("[0-9a-f-]{36}\\.image").matches(name)) { "Invalid image metadata" }
        return name
    }

    private fun metadata() = files().mapNotNull {
        when {
            it.extension == "meta" -> it
            it.name.endsWith(".meta.bak") -> File(directory, it.name.removeSuffix(".bak"))
            else -> null
        }
    }.distinct()
    private fun files() = requireNotNull(directory.listFiles()) { "Cannot list image store" }.toList()
    private fun diskBytes() = files().sumOf { it.length() }
    private fun delete(file: File) {
        if (file.exists() && !file.delete()) throw IOException("Cannot remove image store file")
    }
    private fun key(url: String) = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    private companion object {
        const val POINTER_BYTES = 128
        const val MAX_STORED_IMAGES = 512
        const val TRANSFER_TIMEOUT_MS = 60_000L
    }
}

internal fun syncImageDirectory(directory: File) {
    val descriptor = try {
        Os.open(directory.path, OsConstants.O_RDONLY, 0)
    } catch (failure: ErrnoException) {
        throw IOException("Cannot sync image directory", failure)
    }
    var failure: IOException? = null
    try {
        Os.fsync(descriptor)
    } catch (error: ErrnoException) {
        failure = IOException("Cannot sync image directory", error)
    } finally {
        try {
            Os.close(descriptor)
        } catch (error: ErrnoException) {
            failure?.addSuppressed(error) ?: run { failure = IOException("Cannot sync image directory", error) }
        }
    }
    failure?.let { throw it }
}

internal fun decodeImage(bytes: ByteArray, expectedMime: String? = null): Bitmap {
    require(bytes.size in 1..ImagePolicy.MAX_BYTES) { "Image exceeds the size limit" }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    require(bounds.outMimeType in ImagePolicy.contentTypes &&
        (expectedMime == null || bounds.outMimeType == expectedMime)) { "Invalid raster image" }
    val options = BitmapFactory.Options().apply {
        inSampleSize = ImagePolicy.sampleSize(bounds.outWidth, bounds.outHeight)
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)) { "Image cannot be decoded" }
}
