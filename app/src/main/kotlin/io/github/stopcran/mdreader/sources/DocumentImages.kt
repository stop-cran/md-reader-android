package io.github.stopcran.mdreader.sources

import android.util.Log
import io.github.stopcran.mdreader.core.ImagePolicy
import io.github.stopcran.mdreader.core.markdown.MarkdownParser
import io.github.stopcran.mdreader.data.ImageStore
import io.github.stopcran.mdreader.data.OpenDocument
import io.github.stopcran.mdreader.data.StoredImage
import java.io.IOException
import java.net.URISyntaxException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ImagesState(
    val total: Int = 0,
    val files: Map<String, StoredImage> = emptyMap(),
    val failures: Map<String, String> = emptyMap(),
    val loading: Boolean = false,
)

/** Separate job: downloading images never delays showing text or applying its reading position. */
internal class DocumentImages(
    private val scope: CoroutineScope,
    private val store: () -> ImageStore,
    private val update: (ImagesState) -> Unit,
) {
    private var document: OpenDocument? = null
    private var job: Job? = null

    fun open(value: OpenDocument?, refresh: Boolean = false) {
        if (!refresh && document?.source?.identity == value?.source?.identity && document?.text == value?.text) return
        document = value
        job?.cancel()
        update(ImagesState())
        if (value == null || "![" !in value.text) return
        job = scope.launch {
            try {
                load(value, refresh)
            } catch (failure: IOException) {
                failed(failure)
            } catch (failure: IllegalArgumentException) {
                failed(failure)
            } catch (failure: IllegalStateException) {
                failed(failure)
            } catch (failure: SecurityException) {
                failed(failure)
            }
        }
    }

    private suspend fun failed(failure: Exception) {
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        Log.w("MDReader", "Image preparation failed", failure)
        update(ImagesState(failures = mapOf("" to (failure.message ?: failure.javaClass.simpleName))))
    }

    private suspend fun load(value: OpenDocument, refresh: Boolean) {
        val targets = withContext(Dispatchers.Default) { ImagePolicy.targets(MarkdownParser().parse(value.text)) }
        var state = ImagesState(total = targets.size, loading = true)
        update(state)
        val resolved = targets.take(ImagePolicy.MAX_IMAGES).associateWith { target ->
            attempt { ImagePolicy.resolve(value.source.downloadUrl, target) }
        }
        for ((target, failure) in resolved) {
            failure.exceptionOrNull()?.let { state = state.withFailure(listOf(target), it) }
        }
        // Aliases such as image.png and ./image.png share one stored copy, so they are fetched and published together.
        val urls = resolved.entries.mapNotNull { (target, url) -> url.getOrNull()?.let { it to target } }
            .groupBy({ it.first }, { it.second })
        val pinned = urls.keys
        val repository = withContext(Dispatchers.IO) { store() }
        val sizes = mutableMapOf<String, Long>()
        // Publish all saved copies before any slow network request, including when retrying failed refreshes.
        for ((url, aliases) in urls) {
            val file = withContext(Dispatchers.IO) { attempt { repository.cached(url) } }.getOrNull()
            if (file != null && sizes.values.sum() + file.size <= ImagePolicy.DOCUMENT_BYTES) {
                sizes[url] = file.size
                state = state.copy(files = state.files + aliases.associateWith { file })
                update(state)
            }
        }
        for ((url, aliases) in urls) {
            if (!refresh && url in sizes) continue
            val remaining = ImagePolicy.DOCUMENT_BYTES - sizes.filterKeys { it != url }.values.sum()
            val result = withContext(Dispatchers.IO) { attempt { repository.load(url, refresh, pinned, remaining) } }
            result.fold(
                onSuccess = {
                    sizes[url] = it.size
                    state = state.copy(files = state.files + aliases.associateWith { _ -> it })
                },
                onFailure = {
                    state = state.withFailure(aliases, it)
                    // A failure after the pointer moved leaves new live bytes; the predecessor may soon be removed.
                    val live = withContext(Dispatchers.IO) { attempt { repository.cached(url) } }.getOrNull()
                    if (live != null && live.size <= remaining && state.files[aliases.first()] != live) {
                        sizes[url] = live.size
                        state = state.copy(files = state.files + aliases.associateWith { _ -> live })
                    }
                },
            )
            update(state)
        }
        update(state.copy(loading = false))
    }
}

private fun ImagesState.withFailure(targets: List<String>, failure: Throwable): ImagesState {
    Log.w("MDReader", "Image unavailable: ${targets.joinToString()}", failure)
    val message = failure.message ?: failure.javaClass.simpleName
    return copy(failures = failures + targets.associateWith { message })
}

private inline fun <T> attempt(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (failure: IOException) {
    Result.failure(failure)
} catch (failure: IllegalArgumentException) {
    Result.failure(failure)
} catch (failure: IllegalStateException) {
    Result.failure(failure)
} catch (failure: SecurityException) {
    Result.failure(failure)
} catch (failure: URISyntaxException) {
    Result.failure(failure)
}
