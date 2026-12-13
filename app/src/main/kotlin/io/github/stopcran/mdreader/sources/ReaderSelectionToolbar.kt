package io.github.stopcran.mdreader.sources

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.awaitCancellation

internal class ReaderSelectionToolbar : TextContextMenuProvider {
    /** Shows the toolbar: the platform provider, unless an ancestor supplied another. */
    var delegate: TextContextMenuProvider? = null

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
            delegate?.showTextContextMenu(dataProvider) ?: awaitCancellation()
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

@Composable
internal fun SelectableReading(
    selection: ReaderSelectionToolbar?,
    listState: LazyListState,
    content: @Composable () -> Unit,
) {
    val viewport = remember { arrayOfNulls<LayoutCoordinates>(1) }
    DismissSelectionScrolledAway(selection, listState, viewport)
    WithToolbarProvider { platform ->
        SideEffect { selection?.delegate = platform }
        CompositionLocalProvider(LocalTextContextMenuToolbarProvider provides selection) {
            Box(Modifier.onGloballyPositioned { viewport[0] = it }) { content() }
        }
    }
}

/**
 * Foundation installs its platform toolbar provider inside each `SelectionContainer` (internal API), so the app
 * level sees none. An outer container with selection disabled hosts one here for the reader to wrap (#36).
 */
@Composable
private fun WithToolbarProvider(content: @Composable (TextContextMenuProvider?) -> Unit) {
    val outer = LocalTextContextMenuToolbarProvider.current
    if (outer != null) {
        content(outer)
    } else {
        SelectionContainer { DisableSelection { content(LocalTextContextMenuToolbarProvider.current) } }
    }
}
