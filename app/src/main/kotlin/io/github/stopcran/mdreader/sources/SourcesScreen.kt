package io.github.stopcran.mdreader.sources

import android.os.Handler
import android.os.Looper
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.stopcran.mdreader.R
import io.github.stopcran.mdreader.ReaderOrientation
import io.github.stopcran.mdreader.ReaderSettings
import io.github.stopcran.mdreader.ReaderTheme
import io.github.stopcran.mdreader.core.reading.InitialTargetOutcome
import io.github.stopcran.mdreader.core.reading.ReadingPosition
import io.github.stopcran.mdreader.reader.MarkdownReader
import io.github.stopcran.mdreader.reader.StoredReaderImage
import java.text.DateFormat
import java.util.Date

private const val SOURCE_SHEET_HEIGHT = 0.85f
private val READER_STATUS_SCROLL_SPACE = 80.dp

/**
 * Like `BackHandler`, but Back that [onBack] does not handle is forwarded to the next handler (normally the
 * system) instead of being swallowed. A predictive gesture started while [enabled] is still delivered here after
 * it turns false, e.g. when a start-up restore ends on the home screen (#6).
 */
@Composable
private fun ForwardingBackHandler(enabled: Boolean, onBack: () -> Boolean) {
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnBack by rememberUpdatedState(onBack)
    val currentEnabled by rememberUpdatedState(enabled)
    val callback = remember(dispatcher, lifecycleOwner) {
        ForwardingCallback(enabled, { currentOnBack() }, { currentEnabled }) {
            dispatcher?.takeIf { lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        }
    }
    SideEffect { callback.isEnabled = enabled }
    DisposableEffect(dispatcher, lifecycleOwner, callback) {
        dispatcher?.addCallback(lifecycleOwner, callback)
        callback.registered = true
        onDispose {
            callback.registered = false
            callback.remove()
        }
    }
}

private class ForwardingCallback(
    enabled: Boolean,
    private val onBack: () -> Boolean,
    private val enabledNow: () -> Boolean,
    private val forwardTo: () -> OnBackPressedDispatcher?,
) : OnBackPressedCallback(enabled) {
    var registered = false

    override fun handleOnBackPressed() {
        if (onBack()) return
        isEnabled = false
        // A nested dispatch is not delivered while this one runs; forward on the next main-loop turn, only if this
        // handler is still registered, its owner is at least started and no document re-enabled it meanwhile.
        Handler(Looper.getMainLooper()).post {
            if (registered && !enabledNow()) forwardTo()?.onBackPressed()
            // Restore from the latest state rather than waiting for a recomposition.
            isEnabled = registered && enabledNow()
        }
    }
}

@Composable
private fun SourceControls(
    url: String,
    onUrlChange: (String) -> Unit,
    onOpen: (String) -> Unit,
    onPick: () -> Unit,
    onFolder: () -> Unit,
) {
    Column {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(value = url, onValueChange = onUrlChange,
            label = { Text(stringResource(R.string.document_url)) }, singleLine = true,
            modifier = Modifier.fillMaxWidth())
        Row {
            Button(onClick = { onOpen(url) }, enabled = url.isNotBlank()) {
                Text(stringResource(R.string.open_url))
            }
            TextButton(onClick = onPick) { Text(stringResource(R.string.pick_document)) }
            TextButton(onClick = onFolder) { Text(stringResource(R.string.pick_folder)) }
        }
    }
}

@Composable
internal fun SourceStatus(state: SourcesState) {
    Column(Modifier.heightIn(max = 120.dp).verticalScroll(rememberScrollState())) {
        if (state.loading) CircularProgressIndicator()
        state.error?.let {
            Text(stringResource(R.string.source_error, it), color = MaterialTheme.colorScheme.error)
        }
        if (state.permissionWarning) Text(stringResource(R.string.permission_warning))
        if (state.folderGranted) Text(stringResource(R.string.folder_saved))
    }
}

/** Back clears a visible reader selection before navigating; returns the reader's selection observer (#36). */
@Composable
private fun rememberSelectionAwareBack(state: SourcesState, onBack: () -> Boolean): ReaderSelectionToolbar {
    val focusManager = LocalFocusManager.current
    val selection = remember(state.document?.source?.identity, state.openingToken) { ReaderSelectionToolbar() }
    // The drawer remains above this callback; selection dismisses before any durable navigation.
    // A selection whose block is out of view (e.g. a scroll hid its toolbar first) never swallows Back.
    ForwardingBackHandler(enabled = state.document != null || state.loading) {
        if (selection.hasSelection()) {
            val offscreen = selection.offscreen()
            focusManager.clearFocus()
            if (offscreen) onBack() else true
        } else {
            onBack()
        }
    }
    return selection
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun SourcesScreen(
    state: SourcesState,
    onOpen: (String) -> Unit,
    onPick: () -> Unit,
    onFolder: () -> Unit,
    onLink: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Boolean = { false },
    onPosition: (visitId: String, position: ReadingPosition, settled: Boolean) -> Unit = { _, _, _ -> },
    onInitialTarget: (visitId: String, outcome: InitialTargetOutcome) -> Unit = { _, _ -> },
    onNoticeShown: () -> Unit = {},
    settings: ReaderSettings = ReaderSettings(),
    onTheme: (ReaderTheme) -> Unit = {},
    onJustify: (Boolean) -> Unit = {},
    onOrientation: (ReaderOrientation) -> Unit = {},
    linkText: (String) -> String = { it },
    onRetryImages: () -> Unit = {},
) {
    var url by rememberSaveable { mutableStateOf("") }
    var showSources by rememberSaveable(state.document?.source?.identity, state.openingToken) {
        mutableStateOf(false)
    }
    val selection = rememberSelectionAwareBack(state, onBack)
    val snackbar = remember { SnackbarHostState() }
    val missingNotice = state.missingSection?.let { stringResource(R.string.section_missing, it) }
    LaunchedEffect(missingNotice) {
        if (missingNotice != null) {
            // Clear only after showing: clearing first would cancel this effect before the snackbar appears.
            snackbar.showSnackbar(missingNotice)
            onNoticeShown()
        }
    }
    Surface(modifier = Modifier.fillMaxSize()) {
        val document = state.document
        Column(
            // The reader chrome keeps its reading viewport in the safe area itself, so its drawer spans the window.
            modifier = Modifier.fillMaxSize().then(if (document == null) Modifier.safeDrawingPadding() else Modifier),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (document == null) {
                SourceList(state, url, { url = it }, onOpen, onPick, onFolder, onRemove, onClear,
                    Modifier.padding(16.dp))
            } else {
                val visitId = state.session.current?.id
                val listState = rememberSaveable(document.source.identity, saver = LazyListState.Saver) {
                    LazyListState()
                }
                ReaderChrome(state, listState, settings, onTheme, onJustify,
                    { showSources = true }, onOpen, onPick, onOrientation) {
                    SelectableReading(selection, listState) {
                        DocumentReading(state, listState, settings, onLink,
                            { outcome -> visitId?.let { onInitialTarget(it, outcome) } },
                            { position, settled -> visitId?.let { onPosition(it, position, settled) } },
                            { showSources = true }, linkText)
                    }
                }
            }
        }
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.BottomCenter) {
            SnackbarHost(snackbar)
        }
    }
    if (showSources && state.document != null) {
        ModalBottomSheet(onDismissRequest = { showSources = false }) {
            SourceList(state, url, { url = it }, {
                showSources = false
                onOpen(it)
            }, {
                showSources = false
                onPick()
            }, onFolder, onRemove, onClear, Modifier.fillMaxHeight(SOURCE_SHEET_HEIGHT).padding(16.dp),
                onRetryImages)
        }
    }
}

@Composable
private fun DocumentReading(
    state: SourcesState,
    listState: LazyListState,
    settings: ReaderSettings,
    onLink: (String) -> Unit,
    onInitialTarget: (InitialTargetOutcome) -> Unit,
    onPosition: (ReadingPosition, Boolean) -> Unit,
    onSources: () -> Unit,
    linkText: (String) -> String,
) {
    val document = requireNotNull(state.document)
    val hasStatus = state.error != null || state.permissionWarning || state.loading
    val statusDescription = stringResource(R.string.source_attention)
    Box(Modifier.fillMaxSize()) {
        MarkdownReader(
            markdown = document.text,
            sourceIdentity = document.source.identity,
            onLink = { _, target -> onLink(target) },
            modifier = Modifier.fillMaxSize().padding(
                bottom = if (hasStatus) READER_STATUS_SCROLL_SPACE else 0.dp,
            ),
            listState = listState,
            justifyParagraphs = settings.justify,
            initialFragment = state.initialFragment,
            openingToken = state.openingToken,
            initialPosition = state.initialPosition,
            onInitialTarget = onInitialTarget,
            onPositionChange = onPosition,
            linkText = linkText,
            imageContent = { image -> StoredReaderImage(image, state.images.files[image.target]) },
        )
        if (hasStatus) {
            FilledTonalIconButton(
                onClick = onSources,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).size(48.dp)
                    .testTag("reader-status-control")
                    .semantics { contentDescription = statusDescription },
            ) {
                if (state.loading && state.error == null && !state.permissionWarning) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("!", Modifier.clearAndSetSemantics { })
                }
            }
        }
    }
}

@Composable
internal fun ImageStatus(state: ImagesState, onRetry: () -> Unit) {
    if (state.total == 0 && state.failures.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        if (state.total > 0) {
            Text(stringResource(R.string.images_offline, state.files.size, state.total))
            if (state.total > io.github.stopcran.mdreader.core.ImagePolicy.MAX_IMAGES) {
                Text(stringResource(R.string.images_limit, io.github.stopcran.mdreader.core.ImagePolicy.MAX_IMAGES))
            }
        }
        TextButton(onClick = onRetry, enabled = !state.loading) {
            Text(stringResource(if (state.loading) R.string.images_loading else R.string.images_retry))
        }
        state.failures.forEach { (target, message) ->
            Text(stringResource(R.string.image_failure, target, message), color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
internal fun OfflineDate(state: SourcesState) {
    state.document?.takeIf { it.stored }?.let {
        Text(stringResource(R.string.offline_copy,
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it.fetchedAt))),
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SourceList(
    state: SourcesState,
    url: String,
    onUrlChange: (String) -> Unit,
    onOpen: (String) -> Unit,
    onPick: () -> Unit,
    onFolder: () -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    onRetryImages: () -> Unit = {},
) {
    Column(modifier.fillMaxSize()) {
        SourceStatus(state)
        // Image status scrolls with the list, after the URL controls: pinned beside the source status it could hide
        // them, and before them a long failure list would delay reaching them. Stable keys keep the URL field's
        // focus when the status item appears or disappears.
        LazyColumn(Modifier.weight(1f).testTag("source-list"),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "ui:source-controls") { SourceControls(url, onUrlChange, onOpen, onPick, onFolder) }
            if (state.images.total > 0 || state.images.failures.isNotEmpty()) {
                item(key = "ui:image-status") { ImageStatus(state.images, onRetryImages) }
            }
            item(key = "ui:recents-header") {
                Row {
                    Text(stringResource(R.string.recent_documents), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onClear) { Text(stringResource(R.string.clear_history)) }
                }
            }
            items(state.recents, key = { it.identity }) { recent ->
                Row {
                    TextButton(onClick = { onOpen(recent.sourceUrl) }, modifier = Modifier.weight(1f)) {
                        Column {
                            Text(recent.title)
                            recent.lastOpened?.let {
                                Text(DateFormat.getDateTimeInstance().format(Date(it)),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    TextButton(onClick = { onRemove(recent.identity) }) {
                        Text(stringResource(R.string.remove_recent))
                    }
                }
            }
        }
    }
}
