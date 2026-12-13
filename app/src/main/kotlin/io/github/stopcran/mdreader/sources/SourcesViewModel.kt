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
import io.github.stopcran.mdreader.data.OpenExternally
import io.github.stopcran.mdreader.data.ReadingStateStore
import io.github.stopcran.mdreader.MdReaderApplication
import io.github.stopcran.mdreader.core.github.LinkResolver
import io.github.stopcran.mdreader.core.github.LinkTarget
import io.github.stopcran.mdreader.core.reading.InitialTargetOutcome
import io.github.stopcran.mdreader.core.reading.NavigationSession
import io.github.stopcran.mdreader.core.reading.ReadingPosition
import io.github.stopcran.mdreader.core.reading.Visit
import java.io.IOException
import java.net.URISyntaxException
import java.util.UUID
import android.database.sqlite.SQLiteException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * [session] is the navigation history (#6); its current visit is the displayed [document]. [openingToken],
 * [initialFragment] and [initialPosition] are fixed when a visit is displayed (open, link, Back, restore) and do not
 * change on refresh or scrolling. [missingSection] is a one-shot notice for an explicit fragment that matched nothing.
 */
data class SourcesState(
    val document: OpenDocument? = null,
    val recents: List<DocumentRecord> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val permissionWarning: Boolean = false,
    val folderGranted: Boolean = false,
    val openingToken: String? = null,
    val session: NavigationSession = NavigationSession(),
    val initialFragment: String? = null,
    val initialPosition: ReadingPosition? = null,
    val missingSection: String? = null,
    // #8: a GitHub path that turned out to be a file, to be opened by an external handler once.
    val externalLink: String? = null,
    val images: ImagesState = ImagesState(),
)

@Suppress("TooManyFunctions")
class SourcesViewModel internal constructor(
    application: Application,
    private val repositoryProvider: () -> DocumentRepository,
    private val readingStateProvider: () -> ReadingStateStore,
    // Durable reading-state work runs in submission order, so a later navigation can never be overwritten by an
    // earlier one and a read never overtakes a queued write. Injectable so tests can hold queued writes.
    private val writer: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1),
) : AndroidViewModel(application) {
    constructor(application: Application) : this(application, {
        require(application is MdReaderApplication) { "MD Reader application is required" }
        application.documents
    }, {
        require(application is MdReaderApplication) { "MD Reader application is required" }
        application.readingState
    })

    private val repository get() = repositoryProvider()
    private val readingState get() = readingStateProvider()
    private val local = LocalDocuments(application.contentResolver)
    private val mutableState = MutableStateFlow(SourcesState())
    val state = mutableState.asStateFlow()
    private var opening: Job? = null
    private val images = DocumentImages(viewModelScope, {
        require(application is MdReaderApplication) { "MD Reader application is required" }
        application.images
    }) { mutableState.value = mutableState.value.copy(images = it) }
    private var pending = Pending.LOAD

    /**
     * False from start-up until a stack is first shown or the restore finds none: until then the persisted stack
     * is the one to keep, and the empty displayed one must not overwrite it.
     */
    private var displayedAuthoritative = false
    private var pendingPosition: Pair<String, ReadingPosition>? = null
    private var checkpoint: Job? = null

    init {
        operate { updateRecents() }
        restore()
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

    /** Explicit opening (URL entry, recents, intent): starts a new navigation root. */
    fun open(url: String) = load(url, push = false)

    fun retryImages() {
        images.open(mutableState.value.document, refresh = true)
    }

    /** In-app Markdown link: pushes a visit so Back returns to the current one. */
    fun follow(url: String) = load(url, push = true)

    /** In-document `#fragment` link: pushes a visit of the displayed document, cancellable like any navigation. */
    fun followAnchor(fragment: String) {
        val document = mutableState.value.document ?: return
        val current = mutableState.value.session.current ?: return
        flushPosition()
        val displayed = mutableState.value.session.current?.position
        val visit = Visit.opened(UUID.randomUUID().toString(), current.url, current.identity, fragment, displayed)
        startOpening(Pending.ANCHOR) { token -> show(mutableState.value.session.push(visit), document, token) }
    }

    /**
     * Back: cancels a pending load or anchor push, else restores the previous visit, else closes the document.
     * A pending close or same-document return is not cancelled by a repeated Back. Returns false on the home
     * screen, where Back is left to the system (a predictive gesture that started while a start-up restore was
     * loading can still deliver it).
     */
    fun back(): Boolean {
        val active = opening?.isActive == true
        when {
            active && (pending == Pending.CLOSE || pending == Pending.RETURN) -> Unit
            mutableState.value.loading || (active && pending == Pending.ANCHOR) -> cancelPending()
            mutableState.value.document != null -> popVisit()
            // Home: not handled, so the caller lets the system handle Back (#6).
            else -> return false
        }
        return true
    }

    private fun cancelPending() {
        opening?.cancel()
        mutableState.value = mutableState.value.copy(loading = false)
        // The cancelled navigation may already have written its stack; the displayed one is authoritative once a
        // stack was shown. Before that (a restore, or loads replacing it), the persisted stack is kept.
        if (displayedAuthoritative) {
            val displayed = mutableState.value.session
            persist { readingState.saveSession(displayed) }
        }
    }

    private fun popVisit() {
        flushPosition()
        val session = mutableState.value.session.back()
        val target = session.current ?: return close()
        val displayed = mutableState.value.document
        if (displayed?.source?.identity == target.identity) {
            // Same document: nothing to load, so no progress indicator and a repeated Back keeps the pop.
            startOpening(Pending.RETURN) { token -> show(session, displayed, token) }
            return
        }
        startOpening { token ->
            show(session, withContext(Dispatchers.IO) { reopen(target.url) }, token)
            updateRecents()
        }
    }

    /** Closes the document once the closed state is durable, so a restart shows the home screen. */
    fun close() {
        flushPosition()
        val closed = mutableState.value.session.close()
        startOpening(Pending.CLOSE) {
            withContext(writer) { readingState.saveSession(closed) }
            mutableState.value = mutableState.value.copy(document = null, session = closed, loading = false,
                openingToken = null, initialFragment = null, initialPosition = null, missingSection = null)
            images.open(null)
        }
    }

    /** Scroll checkpoint from the reader; written at most every [CHECKPOINT_MS] and immediately when [settled]. */
    fun onPosition(visitId: String, position: ReadingPosition, settled: Boolean) {
        if (mutableState.value.session.visits.none { it.id == visitId }) return
        pendingPosition = visitId to position
        if (settled) {
            flushPosition()
        } else if (checkpoint?.isActive != true) {
            checkpoint = viewModelScope.launch {
                delay(CHECKPOINT_MS)
                flushPosition()
            }
        }
    }

    /** Writes the latest scroll position now; also called on lifecycle stop. */
    fun flushPosition() {
        val (visitId, position) = pendingPosition ?: return
        pendingPosition = null
        checkpoint?.cancel()
        val session = mutableState.value.session
        val visit = session.visits.firstOrNull { it.id == visitId } ?: return
        mutableState.value = mutableState.value.copy(session = session.withPosition(visitId, position))
        persist { readingState.checkpoint(visitId, visit.identity, position) }
    }

    fun onInitialTarget(visitId: String, outcome: InitialTargetOutcome) {
        val session = mutableState.value.session
        val visit = session.visits.firstOrNull { it.id == visitId } ?: return
        if (outcome != InitialTargetOutcome.FRAGMENT && outcome != InitialTargetOutcome.FRAGMENT_MISSING) return
        mutableState.value = mutableState.value.copy(session = session.fragmentApplied(visitId),
            missingSection = visit.fragment.takeIf { outcome == InitialTargetOutcome.FRAGMENT_MISSING })
        persist { readingState.fragmentApplied(visitId) }
    }

    /** Resolves a link of the displayed document (D-010); routing it is the caller's job. */
    fun resolveLink(target: String): LinkTarget =
        LinkResolver.resolve(mutableState.value.document?.source?.identity, target)

    /** What long-press copies for a link of the displayed document: the URL a tap would open (D-010). */
    fun linkText(target: String): String = mutableState.value.document?.source.let { source ->
        LinkResolver.copyText(source?.identity, source?.sourceUrl, target)
    }

    fun externalLinkShown() {
        mutableState.value = mutableState.value.copy(externalLink = null)
    }

    fun noticeShown() {
        mutableState.value = mutableState.value.copy(missingSection = null)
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

    /** Restart rebuilds the persisted stack (not a new root); a closed session stays on the home screen. */
    private fun restore() {
        startOpening(Pending.RESTORE) { token ->
            val session = withContext(Dispatchers.IO) { readingState.session() }
            val visit = session.current
            if (visit == null) {
                displayedAuthoritative = true
                mutableState.value = mutableState.value.copy(loading = false)
                return@startOpening
            }
            val document = withContext(Dispatchers.IO) { reopen(visit.url) }
            show(session, document, token, persistSession = false)
            updateRecents()
            refresh(document)
        }
    }

    private fun load(url: String, push: Boolean) {
        startOpening { token ->
            val document = try {
                withContext(Dispatchers.IO) { repository.open(url) }
            } catch (file: OpenExternally) {
                // A cancelled load must not open an app or clear a newer opening's progress.
                currentCoroutineContext().ensureActive()
                mutableState.value = mutableState.value.copy(loading = false, externalLink = file.url)
                return@startOpening
            }
            commitVisit(url, document, push, token)
            updateRecents()
            refresh(document)
        }
    }

    private suspend fun refresh(document: OpenDocument) {
        if (document.stored) {
            val refreshed = withContext(Dispatchers.IO) { repository.refresh(document) }
            if (mutableState.value.document?.source?.identity == refreshed.source.identity) {
                mutableState.value = mutableState.value.copy(document = refreshed)
                images.open(refreshed)
            }
        }
    }

    private fun openLocal(request: SourceRequest.Local) {
        startOpening { token ->
            val url = request.uri.toString()
            val saved = withContext(Dispatchers.IO) { repository.cached(url) }
            if (saved != null) {
                commitVisit(url, saved, push = false, token = token)
                updateRecents()
            }
            val copy = withContext(Dispatchers.IO) { local.read(request.uri, request.flags) }
            val document = withContext(Dispatchers.IO) {
                repository.importLocal(url, copy.title, copy.bytes, copy.mime)
            }
            if (saved == null) commitVisit(url, document, push = false, token = token)
            mutableState.value = mutableState.value.copy(document = document, loading = false,
                permissionWarning = copy.permissionWarning)
            images.open(document)
            updateRecents()
        }
    }

    private suspend fun commitVisit(url: String, document: OpenDocument, push: Boolean, token: String) {
        flushPosition()
        val identity = document.source.identity
        val saved = withContext(writer) { readingState.position(identity) }
        val visit = Visit.opened(UUID.randomUUID().toString(), url, identity, document.source.fragment, saved)
        val current = mutableState.value.session
        show(if (push) current.push(visit) else current.open(visit), document, token)
    }

    /** Persists [session] (on every navigation) before displaying its current visit with a fresh token. */
    private suspend fun show(
        session: NavigationSession,
        document: OpenDocument,
        token: String,
        persistSession: Boolean = true,
    ) {
        if (persistSession) withContext(writer) { readingState.saveSession(session) }
        val visit = requireNotNull(session.current)
        displayedAuthoritative = true
        mutableState.value = mutableState.value.copy(
            document = document, session = session, loading = false, openingToken = token,
            initialFragment = visit.fragment.takeIf { visit.fragmentPending },
            initialPosition = visit.position, missingSection = null,
        )
        images.open(document)
    }

    private suspend fun reopen(url: String): OpenDocument = repository.cached(url) ?: repository.open(url)

    private fun persist(block: () -> Unit) {
        viewModelScope.launch(writer) {
            try {
                block()
            } catch (failure: SQLiteException) {
                Log.w("MDReader", "Reading state was not saved", failure)
            } catch (failure: IllegalStateException) {
                Log.w("MDReader", "Reading state was not saved", failure)
            }
        }
    }

    /**
     * Starts the single cancellable navigation. Loads show progress and reset the previous operation's warnings;
     * in-place navigations ([Pending.ANCHOR], [Pending.CLOSE]) keep the displayed document's state untouched.
     */
    private fun startOpening(kind: Pending = Pending.LOAD, block: suspend (String) -> Unit) {
        // A replaced navigation may already have written its stack; the displayed one stays authoritative until
        // this one commits its own (ordered after it on the writer).
        if (opening?.isActive == true) cancelPending()
        pending = kind
        val token = UUID.randomUUID().toString()
        if (kind == Pending.LOAD || kind == Pending.RESTORE) {
            mutableState.value = mutableState.value.copy(loading = true, error = null, permissionWarning = false)
        } else {
            // A load this replaces was cancelled above; its progress indicator must not stay on.
            mutableState.value = mutableState.value.copy(loading = false)
        }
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

    private enum class Pending { LOAD, RESTORE, ANCHOR, RETURN, CLOSE }

    private companion object {
        const val CHECKPOINT_MS = 400L
    }
}
