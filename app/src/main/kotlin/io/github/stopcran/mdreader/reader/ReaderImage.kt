package io.github.stopcran.mdreader.reader

import android.util.Log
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

@Composable
internal fun StoredReaderImage(image: MarkdownImage, saved: StoredImage?) {
    val bitmap by produceState<ImageBitmap?>(null, saved) {
        value = withContext(Dispatchers.IO) {
            try {
                saved?.file?.inputStream()?.use {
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
    }
    val ready = bitmap
    if (ready == null) ImageFallback(image) else {
        Image(ready, image.alt.ifEmpty { image.target }, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    }
}
