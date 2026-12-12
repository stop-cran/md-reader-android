package io.github.stopcran.mdreader.sources

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.stopcran.mdreader.data.DocumentRecord
import io.github.stopcran.mdreader.data.OpenDocument
import io.github.stopcran.mdreader.data.DocumentRepository
import io.github.stopcran.mdreader.MdReaderApplication
import java.io.IOException
import java.net.URISyntaxException
import java.util.UUID
import android.database.sqlite.SQLiteException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive

data class SourcesState(
    val document: OpenDocument? = null,
    val recents: List<DocumentRecord> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val permissionWarning: Boolean = false,
    val folderGranted: Boolean = false,
    val openingToken: String? = null,
)

class SourcesViewModel internal constructor(
    application: Application,
    private val repositoryProvider: () -> DocumentRepository,
) : AndroidViewModel(application) {
    constructor(application: Application) : this(application, {
        require(application is MdReaderApplication) { "MD Reader application is required" }
        application.documents
    })

    private val repository get() = repositoryProvider()
    private val local = LocalDocuments(application.contentResolver)
    private val mutableState = MutableStateFlow(SourcesState())
    val state = mutableState.asStateFlow()
    private var opening: Job? = null

    init {
        operate { updateRecents() }
    }

    fun accept(intent: Intent) {
        try {
            when (val request = SourceIntents.request(intent)) {
                is SourceRequest.Web -> open(request.url)
                is SourceRequest.Local -> openLocal(request)
                null -> Unit
            }
        } catch (failure: IllegalArgumentException) {
            report(failure)
        } catch (failure: IllegalStateException) {
            report(failure)
        } catch (failure: URISyntaxException) {
            report(failure)
        }
    }

    fun open(url: String) {
        startOpening { token ->
            val document = withContext(Dispatchers.IO) { repository.open(url) }
            mutableState.value = mutableState.value.copy(document = document, loading = false, openingToken = token)
            updateRecents()
            if (document.stored) {
                val refreshed = withContext(Dispatchers.IO) { repository.refresh(document) }
                mutableState.value = mutableState.value.copy(document = refreshed)
            }
        }
    }

    fun removeRecent(identity: String) {
        operate {
            withContext(Dispatchers.IO) { repository.removeRecent(identity) }
            updateRecents()
        }
    }

    fun clearRecents() {
        operate {
            withContext(Dispatchers.IO) { repository.clearRecents() }
            updateRecents()
        }
    }

    fun folder(uri: Uri, flags: Int) {
        operate {
            val persisted = withContext(Dispatchers.IO) { local.persist(uri, flags) }
            if (persisted) withContext(Dispatchers.IO) { repository.rememberFolder(uri.toString()) }
            mutableState.value = mutableState.value.copy(permissionWarning = !persisted, folderGranted = persisted)
        }
    }

    private fun openLocal(request: SourceRequest.Local) {
        startOpening { token ->
            val saved = withContext(Dispatchers.IO) { repository.cached(request.uri.toString()) }
            if (saved != null) {
                mutableState.value = mutableState.value.copy(document = saved, loading = false, openingToken = token)
                updateRecents()
            }
            val copy = withContext(Dispatchers.IO) { local.read(request.uri, request.flags) }
            val document = withContext(Dispatchers.IO) {
                repository.importLocal(request.uri.toString(), copy.title, copy.bytes, copy.mime)
            }
            mutableState.value = mutableState.value.copy(document = document, loading = false,
                permissionWarning = copy.permissionWarning, openingToken = token)
            updateRecents()
        }
    }

    private fun startOpening(block: suspend (String) -> Unit) {
        opening?.cancel()
        val token = UUID.randomUUID().toString()
        mutableState.value = mutableState.value.copy(loading = true, error = null,
            permissionWarning = false)
        opening = operate(openingOperation = true) { block(token) }
    }

    private fun operate(openingOperation: Boolean = false, block: suspend () -> Unit): Job = viewModelScope.launch {
        fun reportActive(failure: Exception) {
            ensureActive()
            report(failure, endOpening = openingOperation)
        }
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: IOException) {
            reportActive(failure)
        } catch (failure: IllegalArgumentException) {
            reportActive(failure)
        } catch (failure: IllegalStateException) {
            reportActive(failure)
        } catch (failure: SecurityException) {
            reportActive(failure)
        } catch (failure: SQLiteException) {
            reportActive(failure)
        } catch (failure: URISyntaxException) {
            reportActive(failure)
        }
    }

    private suspend fun updateRecents() {
        val recents = withContext(Dispatchers.IO) { repository.recents() }
        mutableState.value = mutableState.value.copy(recents = recents)
    }

    internal fun report(failure: Exception, endOpening: Boolean = false) {
        Log.w("MDReader", "Document operation failed", failure)
        val current = mutableState.value
        mutableState.value = current.copy(
            loading = if (endOpening) false else current.loading,
            error = failure.message ?: failure.javaClass.simpleName,
        )
    }
}
