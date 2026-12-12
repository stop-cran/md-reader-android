package io.github.stopcran.mdreader.reader

import android.util.Log
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import io.github.stopcran.mdreader.R
import io.github.stopcran.mdreader.core.DocumentPolicy
import io.github.stopcran.mdreader.core.ImagePolicy
import io.github.stopcran.mdreader.core.markdown.MarkdownImage
import io.github.stopcran.mdreader.data.StoredImage
import io.github.stopcran.mdreader.data.decodeImage
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal val LocalReaderImage = staticCompositionLocalOf<@Composable (MarkdownImage) -> Unit> {
    { ImageFallback(it) }
}

@Composable
internal fun ImageFallback(image: MarkdownImage) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
        Text(stringResource(R.string.image_placeholder, image.alt.ifEmpty { image.target }),
            style = MaterialTheme.typography.labelSmall, maxLines = 4)
    }
}

/**
 * Stored image files are immutable (a refresh publishes a new file name), so the path identifies the pixels.
 * Repeated occurrences share one bitmap, and decoding is serialized and bounded in retained bytes.
 */
internal object DecodedImages {
    private const val CACHE_BYTES = 48 * 1024 * 1024
    private const val BYTES_PER_PIXEL = 4
    private val cache = object : LruCache<String, ImageBitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * BYTES_PER_PIXEL
    }
    private val decoding = Mutex()

    suspend fun load(saved: StoredImage): ImageBitmap? {
        val key = saved.file.path
        cache.get(key)?.let { return it }
        return decoding.withLock {
            cache.get(key) ?: withContext(Dispatchers.IO) { decode(saved) }?.also { cache.put(key, it) }
        }
    }

    private fun decode(saved: StoredImage): ImageBitmap? = try {
        saved.file.inputStream().use {
            decodeImage(DocumentPolicy.readBounded(it, ImagePolicy.MAX_BYTES)).asImageBitmap()
        }
    } catch (failure: IOException) {
        Log.w("MDReader", "Stored image could not be read", failure)
        null
    } catch (failure: IllegalArgumentException) {
        Log.w("MDReader", "Stored image could not be decoded", failure)
        null
    }
}

@Composable
internal fun StoredReaderImage(image: MarkdownImage, saved: StoredImage?) {
    val bitmap by produceState<ImageBitmap?>(null, saved) {
        value = saved?.let { DecodedImages.load(it) }
    }
    val ready = bitmap
    if (ready == null) ImageFallback(image) else {
        Image(ready, image.alt.ifEmpty { image.target }, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    }
}
