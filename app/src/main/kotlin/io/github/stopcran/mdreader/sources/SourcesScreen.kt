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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.stopcran.mdreader.R
import io.github.stopcran.mdreader.ReaderSettings
import io.github.stopcran.mdreader.ReaderTheme
import io.github.stopcran.mdreader.core.reading.InitialTargetOutcome
import io.github.stopcran.mdreader.core.reading.ReadingPosition
import io.github.stopcran.mdreader.reader.MarkdownReader
import io.github.stopcran.mdreader.reader.StoredReaderImage
import java.text.DateFormat
import java.util.Date

private const val SOURCE_SHEET_HEIGHT = 0.85f

private class ReaderSelectionToolbar(private val delegate: TextContextMenuProvider) : TextContextMenuProvider {
    private var dataProvider by mutableStateOf<TextContextMenuDataProvider?>(null)

    /** Resolves the reader list item holding the selection while its toolbar is visible. */
    var locate: ((TextContextMenuDataProvider) -> Any?)? = null

    /** Key of the list item holding the current selection, located when its toolbar is first shown. */
    var item: Any? = null

    /** True when the list item holding the selection has left the visible items. */
    var offscreen: () -> Boolean = { false }

    /** False while the selection's toolbar is hidden, e.g. while a selection handle is dragged. */
    var showing by mutableStateOf(false)
        private set

    override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
        // Each block has its own provider. A re-show for the same selection may use stale on-screen bounds after
        // the block scrolled away, so the item is located only once per selection.
        if (dataProvider !== this.dataProvider) item = null
        this.dataProvider = dataProvider
        if (item == null) item = locate?.invoke(dataProvider)
        showing = true
        try {
            delegate.showTextContextMenu(dataProvider)
        } finally {
            showing = false
        }
    }

    // Focus outlives selection after a tap or Copy. The read-only menu's snapshot-aware Copy item does not.
    // Keep observing it while the toolbar is hidden (e.g. while dragging a selection handle).
    fun hasSelection(): Boolean =
        dataProvider?.data()?.components?.any { it.key == TextContextMenuKeys.CopyKey } == true
}

/**
 * LazyList keeps the focused block composed while it is offscreen, so a selection scrolled out of view would keep
 * its handles and toolbar, and the next Back would only dismiss the invisible selection. Clear it instead (#36).
 */
@Composable
private fun DismissSelectionScrolledAway(
    selection: ReaderSelectionToolbar?,
    listState: LazyListState,
    viewport: Array<LayoutCoordinates?>,
) {
    if (selection == null) return
    val focusManager = LocalFocusManager.current
    DisposableEffect(selection, listState) {
        selection.locate = { provider ->
            viewport[0]?.takeIf { it.isAttached }?.let { selectedItem(provider, it, listState.layoutInfo) }
        }
        selection.offscreen = {
            selection.item?.let { key -> listState.layoutInfo.visibleItemsInfo.none { it.key == key } } == true
        }
        onDispose {
            selection.locate = null
            selection.offscreen = { false }
            selection.item = null
        }
    }
    LaunchedEffect(selection) {
        // A cleared selection forgets its item, so the next one (even in a reused block node) is located afresh.
        snapshotFlow { selection.hasSelection() }.collect { if (!it) selection.item = null }
    }
    LaunchedEffect(selection, listState) {
        // Only a shown toolbar counts: a handle drag hides it and may auto-scroll the block away mid-drag.
        snapshotFlow { selection.showing to listState.layoutInfo.visibleItemsInfo.map { it.key } }
            .collect { (showing, keys) ->
                val item = selection.item
                if (showing && item != null && item !in keys) {
                    selection.item = null
                    if (selection.hasSelection()) focusManager.clearFocus()
                }
            }
    }
}

private fun selectedItem(
    provider: TextContextMenuDataProvider,
    viewport: LayoutCoordinates,
    info: LazyListLayoutInfo,
): Any? {
    val y = provider.contentBounds(viewport).top
    val gap = info.mainAxisItemSpacing
    return info.visibleItemsInfo.firstOrNull { item ->
        val start = item.offset + info.beforeContentPadding
        y >= start - gap && y < start + item.size + gap
    }?.key
}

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
private fun rememberSelectionAwareBack(state: SourcesState, onBack: () -> Boolean): ReaderSelectionToolbar? {
    val focusManager = LocalFocusManager.current
    val toolbar = LocalTextContextMenuToolbarProvider.current
    val selection = remember(toolbar, state.document?.source?.identity, state.openingToken) {
        toolbar?.let { ReaderSelectionToolbar(it) }
    }
    // The drawer remains above this callback; selection dismisses before any durable navigation.
    // A selection whose block is out of view (e.g. a scroll hid its toolbar first) never swallows Back.
    ForwardingBackHandler(enabled = state.document != null || state.loading) {
        if (selection?.hasSelection() == true) {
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
private fun SelectableReading(
    selection: ReaderSelectionToolbar?,
    listState: LazyListState,
    content: @Composable () -> Unit,
) {
    val viewport = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DismissSelectionScrolledAway(selection, listState, viewport)
    CompositionLocalProvider(LocalTextContextMenuToolbarProvider provides selection) {
        Box(Modifier.onGloballyPositioned { viewport[0] = it }) { content() }
    }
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
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val document = state.document
            if (document == null) {
                SourceList(state, url, { url = it }, onOpen, onPick, onFolder, onRemove, onClear,
                    Modifier.padding(16.dp))
            } else {
                val visitId = state.session.current?.id
                val listState = rememberSaveable(document.source.identity, saver = LazyListState.Saver) {
                    LazyListState()
                }
                ReaderChrome(state, listState, settings, onTheme, onJustify,
                    { showSources = true }, onOpen, onPick) {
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
    Box(Modifier.fillMaxSize()) {
        MarkdownReader(
            markdown = document.text,
            sourceIdentity = document.source.identity,
            onLink = { _, target -> onLink(target) },
            modifier = Modifier.fillMaxSize(),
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
        if (state.error != null || state.permissionWarning || state.loading) {
            TextButton(onClick = onSources,
                modifier = Modifier.align(Alignment.BottomCenter).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.source_attention), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
