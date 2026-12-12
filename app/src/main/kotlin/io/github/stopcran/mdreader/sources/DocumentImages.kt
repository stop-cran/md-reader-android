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
        val urls = targets.take(ImagePolicy.MAX_IMAGES).associateWith { target ->
            attempt { ImagePolicy.resolve(value.source.downloadUrl, target) }
        }
        val pinned = urls.values.mapNotNull { it.getOrNull() }.toSet()
        val repository = withContext(Dispatchers.IO) { store() }
        // Publish all saved copies before any slow network request, including when retrying failed refreshes.
        for ((target, resolved) in urls) {
            val saved = withContext(Dispatchers.IO) { attempt { resolved.getOrThrow().let(repository::cached) } }
            val file = saved.getOrNull()
            if (file != null && state.files.values.sumOf { it.size } + file.size <= ImagePolicy.DOCUMENT_BYTES) {
                state = state.copy(files = state.files + (target to file))
                update(state)
            }
        }
        for ((target, resolved) in urls) {
            if (!refresh && target in state.files) continue
            val used = state.files.filterKeys { it != target }.values.sumOf { it.size }
            val remaining = ImagePolicy.DOCUMENT_BYTES - used
            val result = withContext(Dispatchers.IO) {
                attempt { repository.load(resolved.getOrThrow(), refresh, pinned, remaining) }
            }
            result.fold(
                onSuccess = { state = state.copy(files = state.files + (target to it)) },
                onFailure = {
                    Log.w("MDReader", "Image unavailable: $target", it)
                    val message = it.message ?: it.javaClass.simpleName
                    state = state.copy(failures = state.failures + (target to message))
                },
            )
            update(state)
        }
        update(state.copy(loading = false))
    }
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
