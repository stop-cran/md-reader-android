package io.github.stopcran.mdreader.sources

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.stopcran.mdreader.R
import io.github.stopcran.mdreader.ReaderOrientation
import io.github.stopcran.mdreader.ReaderSettings
import io.github.stopcran.mdreader.ReaderTheme
import io.github.stopcran.mdreader.core.markdown.MarkdownDocument
import io.github.stopcran.mdreader.core.markdown.MarkdownParser
import io.github.stopcran.mdreader.reader.scrollToBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
// The drawer sheet takes this share of a narrow window, up to the Material 3 maximum drawer width.
private const val DRAWER_WIDTH = 0.9f
private val HANDLE_WIDTH = 48.dp
private val HANDLE_HEIGHT = 96.dp

private fun parseContents(text: String, parse: (String) -> MarkdownDocument): ChromeContents = try {
    ChromeContents(parse(text))
} catch (failure: IllegalArgumentException) {
    Log.e("ReaderChrome", "Invalid Markdown parser input", failure)
    ChromeContents(failed = true)
} catch (failure: IllegalStateException) {
    Log.e("ReaderChrome", "Markdown source mapping failed", failure)
    ChromeContents(failed = true)
}

@Composable
internal fun ReaderChrome(
    state: SourcesState,
    listState: LazyListState,
    settings: ReaderSettings,
    onTheme: (ReaderTheme) -> Unit,
    onJustify: (Boolean) -> Unit,
    onSources: () -> Unit,
    onOpen: (String) -> Unit,
    onPick: () -> Unit,
    onOrientation: (ReaderOrientation) -> Unit = {},
    parse: (String) -> MarkdownDocument = { MarkdownParser().parse(it) },
    content: @Composable () -> Unit,
) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val opening by rememberUpdatedState(state.openingToken to state.document?.source?.identity)
    // Only a real document change closes the drawer; recreation (rotation, restore) keeps it open.
    LaunchedEffect(drawer) { snapshotFlow { opening }.drop(1).collect { drawer.close() } }
    val visible = drawer.currentValue == DrawerValue.Open || drawer.targetValue == DrawerValue.Open
    val text = state.document?.text.orEmpty()
    // Parsed on first drawer use per document, then once per text; reopening reuses it and a text change cancels it.
    var wanted by remember(state.document?.source?.identity) { mutableStateOf(false) }
    var jumped by rememberJumpTarget(state.document?.source?.identity, listState)
    LaunchedEffect(visible) { if (visible) wanted = true }
    val parsed by produceState(ChromeContents(), text, wanted) {
        value = ChromeContents()
        if (wanted) value = withContext(Dispatchers.Default) { parseContents(text, parse) }
    }
    val layoutDirection = LocalLayoutDirection.current
    // D-009 reserves the physical left edge, independent of the content's writing direction.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        ModalNavigationDrawer(
            drawerState = drawer,
            // Closed: no full-width open swipe over the text. Visible: scrim taps and swipes dismiss.
            gesturesEnabled = visible,
            drawerContent = {
                ModalDrawerSheet(Modifier.drawerWidth().fillMaxHeight().testTag("reader-drawer-sheet")) {
                    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                        if (visible) {
                            DrawerContents(state, parsed, listState, jumped, settings, onTheme, onJustify,
                                onOrientation, DrawerActions(
                                    onSources = { scope.launch { drawer.close(); onSources() } },
                                    onOpen = { url -> scope.launch { drawer.close(); onOpen(url) } },
                                    onPick = { scope.launch { drawer.close(); onPick() } },
                                    onClose = { scope.launch { drawer.close() } },
                                    onJump = { target ->
                                        jumped = target.blockIndex
                                        scope.launch { drawer.close(); listState.scrollToBlock(target) }
                                    }))
                        }
                    }
                }
            },
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                val open = remember(drawer, scope) { { scope.launch { drawer.open() }; Unit } }
                // The drawer and its scrim span the whole window; only the reading viewport keeps to the safe area,
                // so a closed drawer never peeks into a start-side cutout or bar inset (#78).
                Box(Modifier.fillMaxSize().safeDrawingPadding().edgeSwipe(open)) {
                    content()
                    EdgeHandle(Modifier.align(AbsoluteAlignment.CenterLeft), open)
                }
            }
        }
    }
    // Registered after the source screen's navigation handler: drawer Back never pops a visit,
    // including while the drawer is still animating open.
    BackHandler(drawer.targetValue == DrawerValue.Open) { scope.launch { drawer.close() } }
}

/**
 * The latest drawer jump target: at the end of a document it stays the current section while it is visible. A user
 * scroll of the reader clears it, so the current section follows the reader again (#78).
 */
@Composable
private fun rememberJumpTarget(identity: String?, listState: LazyListState): MutableState<Int?> {
    val jumped = rememberSaveable(identity) { mutableStateOf<Int?>(null) }
    LaunchedEffect(listState, jumped) {
        listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) jumped.value = null }
    }
    return jumped
}

/** [DRAWER_WIDTH] of the window, at most the Material 3 maximum drawer width (360 dp). */
private fun Modifier.drawerWidth() = layout { measurable, constraints ->
    val width = min((constraints.maxWidth * DRAWER_WIDTH).roundToInt(), DrawerDefaults.MaximumDrawerWidth.roundToPx())
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/**
 * Claims only a rightward swipe that starts inside the handle bounds, before long-press timeout,
 * and observes in the Initial pass without consuming, so taps, long-presses and vertical drags
 * in the handle area still reach the reader.
 */
private fun Modifier.edgeSwipe(onOpen: () -> Unit) =
    pointerInput(onOpen) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val inHandle = down.position.x <= HANDLE_WIDTH.toPx() &&
                abs(down.position.y - size.height / 2f) <= HANDLE_HEIGHT.toPx() / 2f
            if (!inHandle) return@awaitEachGesture
            val claimed = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                claimRightSwipe(down.id, viewConfiguration.touchSlop)
            } == true
            if (claimed) {
                onOpen()
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
    }

private suspend fun AwaitPointerEventScope.claimRightSwipe(pointer: PointerId, slop: Float): Boolean {
    var total = Offset.Zero
    var claimed: Boolean? = null
    while (claimed == null) {
        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == pointer }
        if (change == null || !change.pressed || change.isConsumed) {
            claimed = false
        } else {
            total += change.position - change.previousPosition
            if (total.x > slop && total.x > abs(total.y)) {
                change.consume()
                claimed = true
            } else if (abs(total.y) > slop || total.x < -slop) {
                claimed = false
            }
        }
    }
    return claimed
}

@Composable
private fun EdgeHandle(modifier: Modifier, onOpen: () -> Unit) {
    val label = stringResource(R.string.open_reader_menu)
    // No pointer input here: touches fall through to the reader; accessibility gets a click action.
    Box(
        modifier.width(HANDLE_WIDTH).height(HANDLE_HEIGHT)
            .testTag("reader-menu-handle").systemGestureExclusion()
            .semantics {
                contentDescription = label
                role = Role.Button
                onClick(label) { onOpen(); true }
            },
        contentAlignment = AbsoluteAlignment.CenterLeft,
    ) {
        Box(Modifier.absolutePadding(left = 2.dp).size(4.dp, 48.dp)
            .testTag("reader-menu-marker")
            .background(MaterialTheme.colorScheme.outline))
    }
}
