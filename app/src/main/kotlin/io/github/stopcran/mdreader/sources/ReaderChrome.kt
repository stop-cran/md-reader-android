package io.github.stopcran.mdreader.sources

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import io.github.stopcran.mdreader.R
import io.github.stopcran.mdreader.ReaderSettings
import io.github.stopcran.mdreader.ReaderTheme
import io.github.stopcran.mdreader.core.markdown.MarkdownDocument
import io.github.stopcran.mdreader.core.markdown.MarkdownParser
import io.github.stopcran.mdreader.core.reading.BlockTarget
import io.github.stopcran.mdreader.core.reading.ReadingPositions
import io.github.stopcran.mdreader.reader.scrollToBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private const val DRAWER_WIDTH = 0.9f
private const val PERCENT_SCALE = 100f
// Sub-pixel lift so a truncated scroll offset still maps back to the line it was jumped to.
private const val OFFSET_LIFT = 0.02f
private val HANDLE_WIDTH = 48.dp
private val HANDLE_HEIGHT = 96.dp
// Drawer list items before the first contents entry: the header and the Contents section header.
private const val CONTENTS_FIRST_ITEM = 2
// The current section is placed 1/CURRENT_SECTION_LIFT of the drawer height below its top.
private const val CURRENT_SECTION_LIFT = 3f
private data class ChromeContents(val document: MarkdownDocument? = null, val failed: Boolean = false)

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
    LaunchedEffect(visible) { if (visible) wanted = true }
    val parsed by produceState(ChromeContents(), text, wanted) {
        value = ChromeContents()
        if (wanted) {
            value = withContext(Dispatchers.Default) {
                try {
                    ChromeContents(parse(text))
                } catch (failure: IllegalArgumentException) {
                    Log.e("ReaderChrome", "Invalid Markdown parser input", failure)
                    ChromeContents(failed = true)
                } catch (failure: IllegalStateException) {
                    Log.e("ReaderChrome", "Markdown source mapping failed", failure)
                    ChromeContents(failed = true)
                }
            }
        }
    }
    val layoutDirection = LocalLayoutDirection.current
    // D-009 reserves the physical left edge, independent of the content's writing direction.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        ModalNavigationDrawer(
            drawerState = drawer,
            // Closed: no full-width open swipe over the text. Visible: scrim taps and swipes dismiss.
            gesturesEnabled = visible,
            drawerContent = {
                ModalDrawerSheet(Modifier.fillMaxWidth(DRAWER_WIDTH).fillMaxHeight().testTag("reader-drawer-sheet")) {
                    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                        if (visible) {
                            DrawerContents(state, parsed, listState, settings, onTheme, onJustify,
                                onSources = { scope.launch { drawer.close(); onSources() } },
                                onOpen = { url -> scope.launch { drawer.close(); onOpen(url) } },
                                onPick = { scope.launch { drawer.close(); onPick() } },
                                onClose = { scope.launch { drawer.close() } },
                                onJump = { target -> scope.launch { drawer.close(); listState.scrollToBlock(target) } })
                        }
                    }
                }
            },
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                val open = remember(drawer, scope) { { scope.launch { drawer.open() }; Unit } }
                Box(Modifier.fillMaxSize().edgeSwipe(open)) {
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

@Composable
private fun DrawerContents(
    state: SourcesState,
    contents: ChromeContents,
    listState: LazyListState,
    settings: ReaderSettings,
    onTheme: (ReaderTheme) -> Unit,
    onJustify: (Boolean) -> Unit,
    onSources: () -> Unit,
    onOpen: (String) -> Unit,
    onPick: () -> Unit,
    onClose: () -> Unit,
    onJump: (BlockTarget) -> Unit,
) {
    val document = contents.document
    val current by remember(document, listState) {
        derivedStateOf { document?.headingIndexAt(listState.firstVisibleItemIndex) }
    }
    val drawerList = rememberLazyListState()
    // Bring the current section into view once per opening (and per parsed text), with earlier entries above it.
    LaunchedEffect(document) { current?.let { drawerList.reveal(it + CONTENTS_FIRST_ITEM) } }
    LazyColumn(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp).testTag("reader-drawer"),
        state = drawerList, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { DrawerHeader(state, onClose, onSources) }
        item {
            SectionHeader(stringResource(R.string.contents))
            when {
                contents.failed -> Text(stringResource(R.string.reader_failed))
                document == null -> Text(stringResource(R.string.reader_loading))
                document.headings.isEmpty() -> Text(stringResource(R.string.no_headings))
            }
        }
        itemsIndexed(document?.headings.orEmpty(), key = { _, heading -> heading.blockIndex }) { index, heading ->
            ContentsEntry(heading.title, selected = index == current,
                onClick = { onJump(BlockTarget(heading.blockIndex, 0f)) },
                modifier = Modifier.padding(start = ((heading.level - 1) * 12).dp)
                    .testTag("toc-${heading.blockIndex}"))
        }
        item {
            HorizontalDivider()
            if (document != null && document.blocks.isNotEmpty()) {
                GoTo(document, listState, onJump)
            }
        }
        item {
            DisplaySettings(settings, onTheme, onJustify)
            HorizontalDivider()
            SectionHeader(stringResource(R.string.recent_documents))
            TextButton(onClick = onSources) { Text(stringResource(R.string.open_sources)) }
            TextButton(onClick = onPick) { Text(stringResource(R.string.pick_document)) }
        }
        items(state.recents, key = { it.identity }) { recent ->
            TextButton(onClick = { onOpen(recent.sourceUrl) }, modifier = Modifier.fillMaxWidth()) {
                Text(recent.title, Modifier.fillMaxWidth())
            }
        }
    }
}

/** Scrolls [item] into full view, a third of the viewport below the top, unless it is already fully shown. */
private suspend fun LazyListState.reveal(item: Int) {
    val layout = snapshotFlow { layoutInfo }.first { it.totalItemsCount > item }
    val shown = layout.visibleItemsInfo.firstOrNull { it.index == item }
    if (shown == null || shown.offset < layout.viewportStartOffset ||
        shown.offset + shown.size > layout.viewportEndOffset) {
        scrollToItem(item)
        scrollBy(-layout.viewportSize.height / CURRENT_SECTION_LIFT)
    }
}

@Composable
private fun DrawerHeader(state: SourcesState, onClose: () -> Unit, onSources: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(state.document?.source?.title.orEmpty(), Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge)
        IconButton(onClick = onClose, modifier = Modifier.testTag("close-menu")) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.close_menu))
        }
    }
    SourceStatus(state)
    OfflineDate(state)
    TextButton(onClick = onSources) { Text(stringResource(R.string.sources)) }
}

@Composable
private fun DisplaySettings(settings: ReaderSettings, onTheme: (ReaderTheme) -> Unit, onJustify: (Boolean) -> Unit) {
    SectionHeader(stringResource(R.string.theme))
    Column(Modifier.selectableGroup()) {
        ReaderTheme.entries.forEach { theme ->
            ChoiceRow(stringResource(when (theme) {
                ReaderTheme.SYSTEM -> R.string.theme_system
                ReaderTheme.LIGHT -> R.string.theme_light
                ReaderTheme.DARK -> R.string.theme_dark
            }), settings.theme == theme) { onTheme(theme) }
        }
    }
    SectionHeader(stringResource(R.string.paragraph_alignment))
    Column(Modifier.selectableGroup()) {
        ChoiceRow(stringResource(R.string.justified), settings.justify) { onJustify(true) }
        ChoiceRow(stringResource(R.string.left_aligned), !settings.justify) { onJustify(false) }
    }
}

/** Material 3 drawer section header (Title small, on-surface-variant), exposed as a heading to TalkBack. */
@Composable
private fun SectionHeader(text: String) {
    Text(text, Modifier.padding(top = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * Material 3 navigation-drawer-item styling for a contents entry: a rounded secondary-container indicator marks
 * the current section. The 48 dp minimum height grows with wrapped titles at large font scales.
 */
@Composable
private fun ContentsEntry(title: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        selected = selected, onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    ) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
            Text(title, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * Material 3 radio-button row: the whole row is the touch target and carries the radio semantics, so the
 * [RadioButton] itself takes no clicks. Place rows of one choice inside a `Modifier.selectableGroup()` parent.
 */
@Composable
internal fun ChoiceRow(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun GoTo(document: MarkdownDocument, listState: LazyListState, onJump: (BlockTarget) -> Unit) {
    val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == listState.firstVisibleItemIndex }
    val target = BlockTarget(listState.firstVisibleItemIndex,
        if (visible != null && visible.size > 0) {
            (listState.firstVisibleItemScrollOffset + OFFSET_LIFT) / visible.size
        } else 0f)
    val fraction = ReadingPositions.fractionOf(document, target.blockIndex, target.blockFraction)
    var slider by remember(document) { mutableStateOf(fraction) }
    var line by rememberSaveable(document) { mutableStateOf(ReadingPositions.lineOf(document, target).toString()) }
    var percent by rememberSaveable(document) { mutableStateOf((fraction * PERCENT_SCALE).roundToInt().toString()) }
    LaunchedEffect(fraction) { slider = fraction }
    SectionHeader(stringResource(R.string.go_to))
    Slider(value = slider, onValueChange = {
        slider = it
        percent = (it * PERCENT_SCALE).roundToInt().toString()
        ReadingPositions.atFraction(document, it)?.let { position ->
            line = ReadingPositions.lineOf(document, position).toString()
        }
    },
        onValueChangeFinished = { ReadingPositions.atFraction(document, slider)?.let(onJump) },
        modifier = Modifier.testTag("go-to-slider"))
    Column {
        val validLine = line.toIntOrNull()?.takeIf { it in 1..document.lineCount }
        OutlinedTextField(line, { line = it }, label = { Text(stringResource(R.string.source_line)) },
            singleLine = true, isError = validLine == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            supportingText = { if (validLine == null) Text(stringResource(R.string.line_range, document.lineCount)) },
            modifier = Modifier.fillMaxWidth().testTag("go-to-line"))
        TextButton(onClick = { validLine?.let { ReadingPositions.atLine(document, it)?.let(onJump) } },
            enabled = validLine != null) { Text(stringResource(R.string.go_to_line)) }
        val validPercent = percent.toFloatOrNull()?.takeIf { it.isFinite() && it in 0f..PERCENT_SCALE }
        OutlinedTextField(percent, { percent = it }, label = { Text(stringResource(R.string.percentage)) },
            singleLine = true, isError = validPercent == null,
            supportingText = { if (validPercent == null) Text(stringResource(R.string.percent_range)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth().testTag("go-to-percent"))
        TextButton(onClick = {
            validPercent?.let { ReadingPositions.atFraction(document, it / PERCENT_SCALE)?.let(onJump) }
        },
            enabled = validPercent != null) { Text(stringResource(R.string.go_to_percent)) }
    }
}
