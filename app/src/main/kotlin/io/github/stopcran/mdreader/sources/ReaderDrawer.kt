package io.github.stopcran.mdreader.sources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.stopcran.mdreader.R
import io.github.stopcran.mdreader.ReaderOrientation
import io.github.stopcran.mdreader.ReaderSettings
import io.github.stopcran.mdreader.ReaderTheme
import io.github.stopcran.mdreader.core.markdown.MarkdownDocument
import io.github.stopcran.mdreader.core.reading.BlockTarget
import io.github.stopcran.mdreader.core.reading.ReadingPositions
import kotlin.math.max
import kotlin.math.roundToInt

private const val PERCENT_SCALE = 100f
// Sub-pixel lift so a truncated scroll offset still maps back to the line it was jumped to.
private const val OFFSET_LIFT = 0.02f
// Drawer list items before the first contents entry: the header and the Contents section header.
private const val CONTENTS_FIRST_ITEM = 2
// Below this width a Go to field stacks its button underneath instead of beside it.
private val FIELD_MIN_WIDTH = 120.dp
private val FIELD_GAP = 8.dp
// A labelled outlined field draws its outline this far below its top, leaving room for the floating label.
private val OUTLINE_TOP = 8.dp

/** The drawer's parsed document metadata: null while parsing, or [failed] when the text could not be parsed. */
internal data class ChromeContents(val document: MarkdownDocument? = null, val failed: Boolean = false)

/** Actions of the reader drawer, each of which closes it first. */
internal class DrawerActions(
    val onSources: () -> Unit,
    val onOpen: (String) -> Unit,
    val onPick: () -> Unit,
    val onClose: () -> Unit,
    val onJump: (BlockTarget) -> Unit,
)

@Composable
internal fun DrawerContents(
    state: SourcesState,
    contents: ChromeContents,
    listState: LazyListState,
    jumped: Int?,
    settings: ReaderSettings,
    onTheme: (ReaderTheme) -> Unit,
    onJustify: (Boolean) -> Unit,
    onOrientation: (ReaderOrientation) -> Unit,
    actions: DrawerActions,
) {
    val document = contents.document
    val current by remember(document, listState, jumped) {
        derivedStateOf { document?.let { currentSection(it, listState, jumped) } }
    }
    val drawerList = rememberDrawerList(state.document?.text, contents) { current?.plus(CONTENTS_FIRST_ITEM) }
    // The sheet sits at the physical left edge and ends inside the window, so only those insets reach it.
    val insets = WindowInsets.safeDrawing.only(WindowInsetsSides.Left + WindowInsetsSides.Vertical)
    LazyColumn(Modifier.fillMaxSize().windowInsetsPadding(insets).testTag("reader-drawer"),
        state = drawerList, contentPadding = PaddingValues(DRAWER_MARGIN)) {
        item(key = "ui:header") { DrawerHeader(state, actions.onClose, actions.onSources) }
        item(key = "ui:contents") {
            SectionHeader(stringResource(R.string.contents))
            when {
                contents.failed -> DrawerNote(stringResource(R.string.reader_failed))
                document == null -> DrawerNote(stringResource(R.string.reader_loading))
                document.headings.isEmpty() -> DrawerNote(stringResource(R.string.no_headings))
            }
        }
        itemsIndexed(document?.headings.orEmpty(), key = { _, heading -> heading.blockIndex }) { index, heading ->
            ContentsEntry(heading.title, selected = index == current, indent = ((heading.level - 1) * 12).dp,
                onClick = { actions.onJump(BlockTarget(heading.blockIndex, 0f)) },
                modifier = Modifier.testTag("toc-${heading.blockIndex}"))
        }
        item(key = "ui:go-to") {
            DrawerDivider()
            if (document != null && document.blocks.isNotEmpty()) {
                GoTo(document, listState, actions.onJump)
            }
        }
        item(key = "ui:settings") {
            DisplaySettings(settings, onTheme, onJustify, onOrientation)
            DrawerDivider()
            SectionHeader(stringResource(R.string.recent_documents))
            DrawerListItem(R.drawable.ic_link, stringResource(R.string.open_sources), actions.onSources)
            DrawerListItem(R.drawable.ic_description, stringResource(R.string.pick_document), actions.onPick)
        }
        items(state.recents, key = { "recent:${it.identity}" }) { recent ->
            DrawerListItem(R.drawable.ic_history, recent.title, { actions.onOpen(recent.sourceUrl) },
                supporting = {
                    RecentSourceLine(recentWebSource(recent.sourceUrl), stringResource(R.string.recent_on_device))
                })
        }
    }
}

/**
 * The drawer list keeps its scroll position across activity recreation (rotation, orientation setting, #78). The
 * restored position is applied once the contents are parsed again, since the shorter unparsed list would clamp it.
 * A fresh opening, or new text while open, instead reveals the current section from [currentItem] once.
 */
@Composable
private fun rememberDrawerList(text: String?, contents: ChromeContents, currentItem: () -> Int?): LazyListState {
    val list = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }
    var revealed by rememberSaveable(text) { mutableStateOf(false) }
    // Captured before the first measurement can clamp a restored position.
    var restore by remember {
        mutableStateOf(if (revealed) list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset else null)
    }
    val ready = contents.document != null || contents.failed
    LaunchedEffect(contents, ready) {
        if (!ready) return@LaunchedEffect
        val saved = restore
        if (saved != null) {
            restore = null
            list.scrollToItem(saved.first, saved.second)
        } else if (!revealed) {
            revealed = true
            currentItem()?.let { list.reveal(it) }
        }
    }
    return list
}

@Composable
private fun DrawerHeader(state: SourcesState, onClose: () -> Unit, onSources: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = ITEM_INSET), verticalAlignment = Alignment.CenterVertically) {
        Text(state.document?.source?.title.orEmpty(), Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge)
        IconButton(onClick = onClose, modifier = Modifier.testTag("close-menu")) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.close_menu))
        }
    }
    Column(Modifier.padding(horizontal = ITEM_INSET)) {
        SourceStatus(state)
        OfflineDate(state)
    }
    DrawerListItem(R.drawable.ic_folder_open, stringResource(R.string.sources), onSources)
}

@Composable
private fun DisplaySettings(
    settings: ReaderSettings,
    onTheme: (ReaderTheme) -> Unit,
    onJustify: (Boolean) -> Unit,
    onOrientation: (ReaderOrientation) -> Unit,
) {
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
    SectionHeader(stringResource(R.string.screen_orientation))
    Column(Modifier.selectableGroup()) {
        ReaderOrientation.entries.forEach { orientation ->
            ChoiceRow(stringResource(when (orientation) {
                ReaderOrientation.SYSTEM -> R.string.orientation_system
                ReaderOrientation.PORTRAIT -> R.string.orientation_portrait
                ReaderOrientation.LANDSCAPE -> R.string.orientation_landscape
            }), settings.orientation == orientation, Modifier.testTag("orientation-${orientation.name}")) {
                onOrientation(orientation)
            }
        }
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
    Column(Modifier.padding(horizontal = ITEM_INSET), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Slider(value = slider, onValueChange = {
            slider = it
            percent = (it * PERCENT_SCALE).roundToInt().toString()
            ReadingPositions.atFraction(document, it)?.let { position ->
                line = ReadingPositions.lineOf(document, position).toString()
            }
        },
            onValueChangeFinished = { ReadingPositions.atFraction(document, slider)?.let(onJump) },
            modifier = Modifier.testTag("go-to-slider"))
        val validLine = line.toIntOrNull()?.takeIf { it in 1..document.lineCount }
        GoToField(line, { line = it }, stringResource(R.string.source_line), KeyboardType.Number,
            stringResource(R.string.line_range, document.lineCount).takeIf { validLine == null },
            "go-to-line", stringResource(R.string.go_to_line),
            validLine?.let { { ReadingPositions.atLine(document, it)?.let(onJump) } })
        val validPercent = percent.toFloatOrNull()?.takeIf { it.isFinite() && it in 0f..PERCENT_SCALE }
        GoToField(percent, { percent = it }, stringResource(R.string.percentage), KeyboardType.Decimal,
            stringResource(R.string.percent_range).takeIf { validPercent == null },
            "go-to-percent", stringResource(R.string.go_to_percent),
            validPercent?.let { { ReadingPositions.atFraction(document, it / PERCENT_SCALE)?.let(onJump) } })
    }
}

/**
 * An outlined field with its Material 3 tonal Go button; [onGo] is null while the input is invalid. The error [message]
 * sits below both, so the button centers on the field's outline; the field still carries it for TalkBack.
 */
@Composable
private fun GoToField(
    value: String,
    onValue: (String) -> Unit,
    label: String,
    keyboard: KeyboardType,
    message: String?,
    tag: String,
    action: String,
    onGo: (() -> Unit)?,
) {
    FieldWithAction(
        field = {
            OutlinedTextField(value, onValue, label = { Text(label) }, singleLine = true, isError = message != null,
                keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onGo?.invoke() }),
                modifier = Modifier.testTag(tag).semantics { message?.let { error(it) } })
        },
        action = {
            FilledTonalButton(onClick = { onGo?.invoke() }, enabled = onGo != null) { Text(action) }
        },
    )
    message?.let {
        Text(it, Modifier.padding(start = ITEM_INSET), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error)
    }
}

/**
 * Places [action] beside [field], centered on its outline, or end-aligned below it when the field would be
 * narrower than [FIELD_MIN_WIDTH] scaled by the font scale, so the field's floating label stays on one line at
 * large font scales (narrow drawers too).
 */
@Composable
private fun FieldWithAction(field: @Composable () -> Unit, action: @Composable () -> Unit) {
    Layout(contents = listOf(field, action), modifier = Modifier.fillMaxWidth()) { (fields, actions), constraints ->
        val width = constraints.maxWidth
        val gap = FIELD_GAP.roundToPx()
        val button = actions.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val inline = width - button.width - gap >= (FIELD_MIN_WIDTH * fontScale).roundToPx()
        val fieldWidth = if (inline) width - button.width - gap else width
        val input = fields.first()
            .measure(constraints.copy(minWidth = fieldWidth, maxWidth = fieldWidth, minHeight = 0))
        val outlineTop = OUTLINE_TOP.roundToPx()
        val buttonY = if (inline) {
            (outlineTop + (input.height - outlineTop - button.height) / 2).coerceAtLeast(0)
        } else {
            input.height + gap
        }
        layout(width, max(input.height, buttonY + button.height)) {
            input.place(0, 0)
            button.place(width - button.width, buttonY)
        }
    }
}
