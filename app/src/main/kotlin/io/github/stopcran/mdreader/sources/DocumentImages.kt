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
import kotlinx.coroutines.currentCoroutineContext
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
    private var published = ImagesState()

    fun open(value: OpenDocument?, refresh: Boolean = false) {
        val unchanged = document?.source?.identity == value?.source?.identity &&
            document?.source?.downloadUrl == value?.source?.downloadUrl && document?.text == value?.text
        if (!refresh && unchanged) return
        document = value
        job?.cancel()
        if (value == null || "![" !in value.text) {
            publish(ImagesState())
            return
        }
        val initial = if (unchanged) published.copy(loading = true) else ImagesState()
        publish(initial)
        job = scope.launch {
            try {
                load(value, refresh, initial)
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

    private fun publish(state: ImagesState) {
        published = state
        update(state)
    }

    private suspend fun failed(failure: Exception) {
        currentCoroutineContext().ensureActive()
        Log.w("MDReader", "Image preparation failed", failure)
        val message = failure.message ?: failure.javaClass.simpleName
        publish(published.copy(failures = published.failures + ("" to message), loading = false))
    }

    private suspend fun load(value: OpenDocument, refresh: Boolean, initial: ImagesState) {
        val targets = withContext(Dispatchers.Default) { ImagePolicy.targets(MarkdownParser().parse(value.text)) }
        var state = initial.copy(total = targets.size, loading = true)
        publish(state)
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
        state = state.copy(files = savedCopies(repository, urls, sizes), failures = state.failures - "")
        publish(state)
        for ((url, aliases) in urls) {
            if (!refresh && url in sizes) continue
            val remaining = ImagePolicy.DOCUMENT_BYTES - sizes.filterKeys { it != url }.values.sum()
            val result = withContext(Dispatchers.IO) { attempt { repository.load(url, refresh, pinned, remaining) } }
            result.fold(
                onSuccess = { file ->
                    sizes[url] = file.size
                    state = state.copy(
                        files = state.files + aliases.associateWith { file },
                        failures = state.failures - aliases,
                    )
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
            publish(state)
        }
        publish(state.copy(loading = false))
    }

    /** Saved copies within the document budget, by target; records each counted copy's size in [sizes]. */
    private suspend fun savedCopies(
        repository: ImageStore,
        urls: Map<String, List<String>>,
        sizes: MutableMap<String, Long>,
    ): Map<String, StoredImage> {
        val files = mutableMapOf<String, StoredImage>()
        for ((url, aliases) in urls) {
            val file = withContext(Dispatchers.IO) { attempt { repository.cached(url) } }.getOrNull()
            if (file != null && sizes.values.sum() + file.size <= ImagePolicy.DOCUMENT_BYTES) {
                sizes[url] = file.size
                aliases.forEach { files[it] = file }
            }
        }
        return files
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
