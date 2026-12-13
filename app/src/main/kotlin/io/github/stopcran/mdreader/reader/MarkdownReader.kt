package io.github.stopcran.mdreader.reader

import android.content.ClipData
import android.content.ClipboardManager
import android.util.Log
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.stopcran.mdreader.R
import io.github.stopcran.mdreader.core.markdown.BlockKind
import io.github.stopcran.mdreader.core.markdown.CellAlignment
import io.github.stopcran.mdreader.core.markdown.MarkdownBlock
import io.github.stopcran.mdreader.core.markdown.MarkdownDocument
import io.github.stopcran.mdreader.core.markdown.MarkdownParser
import io.github.stopcran.mdreader.core.markdown.MarkdownImage
import io.github.stopcran.mdreader.core.reading.BlockTarget
import io.github.stopcran.mdreader.core.reading.InitialTargetOutcome
import io.github.stopcran.mdreader.core.reading.ReadingPosition
import io.github.stopcran.mdreader.core.reading.ReadingPositions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil

/**
 * Standalone rendering boundary. [sourceIdentity] is opaque; callers own document loading and routing.
 * [onLink] receives the original Markdown target, not a resolved or opened URL; long-press and the TalkBack copy
 * action copy [linkText] of that target (the caller's resolved URL, by default the target itself), which also
 * labels that action.
 * [initialFragment] is the raw URL fragment without '#'; it is decoded once and applied only initially.
 * [openingToken] changes for a successful explicit opening, not for a refresh or failed navigation.
 * Once per token the reader applies a found [initialFragment], else [initialPosition], else the top, and reports
 * the [InitialTargetOutcome]. Only afterwards does it emit [onPositionChange] (`settled` = scrolling stopped).
 * New text for the same token (refresh) or recreation re-resolves the last position by source anchor.
 */
@Composable
fun MarkdownReader(
    markdown: String,
    sourceIdentity: String,
    onLink: (sourceIdentity: String, target: String) -> Unit,
    modifier: Modifier = Modifier,
    justifyParagraphs: Boolean = true,
    listState: LazyListState = rememberSaveable(sourceIdentity, saver = LazyListState.Saver) { LazyListState() },
    initialFragment: String? = null,
    openingToken: String? = null,
    initialPosition: ReadingPosition? = null,
    onInitialTarget: (InitialTargetOutcome) -> Unit = {},
    onPositionChange: (position: ReadingPosition, settled: Boolean) -> Unit = { _, _ -> },
    linkText: (target: String) -> String = { it },
    imageContent: @Composable (MarkdownImage) -> Unit = { ImageFallback(it) },
) {
    val parser = remember { MarkdownParser() }
    var initialTargetApplied by rememberSaveable(sourceIdentity, initialFragment, openingToken) {
        mutableStateOf(false)
    }
    var lastPosition by rememberSaveable(sourceIdentity, openingToken, stateSaver = PositionSaver) {
        mutableStateOf<ReadingPosition?>(null)
    }
    val parsed by key(markdown, sourceIdentity) {
        produceState<ParseState>(ParseState.Loading) {
            value = withContext(Dispatchers.Default) {
                try {
                    ParseState.Ready(parser.parse(markdown), markdown)
                } catch (failure: IllegalArgumentException) {
                    Log.e("MarkdownReader", "Invalid Markdown parser input", failure)
                    ParseState.Failed
                } catch (failure: IllegalStateException) {
                    Log.e("MarkdownReader", "Markdown source mapping failed", failure)
                    ParseState.Failed
                }
            }
        }
    }
    LaunchedEffect(parsed, sourceIdentity, initialFragment, openingToken) {
        val state = parsed as? ParseState.Ready ?: return@LaunchedEffect
        // Captured per launch, so a stale document can never report into a newer opening's callbacks.
        val report = onPositionChange
        if (!initialTargetApplied) {
            val outcome = listState.applyInitialTarget(state, initialFragment, initialPosition)
            initialTargetApplied = true
            onInitialTarget(outcome)
        } else {
            lastPosition?.let { ReadingPositions.resolve(state.document, state.text, it) }
                ?.let { listState.scrollToBlock(it.target) }
        }
        listState.positions(state).collect { (position, settled) ->
            lastPosition = position
            report(position, settled)
        }
    }
    Surface(modifier) {
        when (val state = parsed) {
            ParseState.Loading -> Text(stringResource(R.string.reader_loading), Modifier.padding(20.dp))
            ParseState.Failed -> Text(stringResource(R.string.reader_failed), Modifier.padding(20.dp))
            is ParseState.Ready -> key(sourceIdentity) {
                CompositionLocalProvider(LocalReaderImage provides imageContent) {
                    ReadingSurface(state.document, { onLink(sourceIdentity, it) }, justifyParagraphs, listState,
                        linkText)
                }
            }
        }
    }
}

private data class ScrollSample(val index: Int, val offset: Int, val size: Int?, val scrolling: Boolean)

/** Applies a found fragment, else [saved], else keeps the caller's list state (the top for a new one). */
private suspend fun LazyListState.applyInitialTarget(
    state: ParseState.Ready,
    fragment: String?,
    saved: ReadingPosition?,
): InitialTargetOutcome {
    val initial = ReadingPositions.initialTarget(state.document, state.text, fragment, saved)
    initial?.takeIf { it.outcome == InitialTargetOutcome.FRAGMENT || saved != null }?.let { scrollToBlock(it.target) }
    return initial?.outcome
        ?: if (fragment != null) InitialTargetOutcome.FRAGMENT_MISSING else InitialTargetOutcome.TOP
}

/** Anchor-based positions of the first visible block, paired with whether scrolling has stopped. */
private fun LazyListState.positions(state: ParseState.Ready) = snapshotFlow {
    val index = firstVisibleItemIndex
    // The measured size is part of the key, so the first layout after a re-parse still emits.
    val size = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.size
    ScrollSample(index, firstVisibleItemScrollOffset, size, isScrollInProgress)
}.mapNotNull { sample ->
    sample.size?.takeIf { it > 0 }?.let { size ->
        ReadingPositions.capture(state.document, state.text, sample.index, sample.offset.toFloat() / size)
            ?.let { it to !sample.scrolling }
    }
}

private sealed interface ParseState {
    data object Loading : ParseState
    data object Failed : ParseState
    data class Ready(val document: MarkdownDocument, val text: String) : ParseState
}

/** Scrolls so [target]'s block is first, offset by its fraction of the block's measured height. */
internal suspend fun LazyListState.scrollToBlock(target: BlockTarget) {
    scrollToItem(target.blockIndex)
    if (target.blockFraction <= 0f) return
    val size = snapshotFlow { layoutInfo.visibleItemsInfo.firstOrNull { it.index == target.blockIndex }?.size }
        .filterNotNull().first()
    // Rounded up (minus float noise) so the restored offset never falls before the target fraction.
    val offset = ceil(target.blockFraction * size - SCROLL_EPSILON).toInt().coerceIn(0, (size - 1).coerceAtLeast(0))
    scrollToItem(target.blockIndex, offset)
}

private const val SCROLL_EPSILON = 0.01f

private val PositionSaver = Saver<ReadingPosition?, List<List<Number>>>(
    save = { position ->
        position?.let {
            listOf(
                listOf(it.sourceOffset, it.sourceLine),
                listOf(it.blockFingerprint, it.documentFingerprint),
                listOf(it.blockFraction, it.documentFraction),
                listOf(it.duplicateOrdinal, it.duplicateCount),
            )
        }
    },
    restore = { saved ->
        val (offset, line) = saved[0].map { it.toInt() }
        val (blockFingerprint, documentFingerprint) = saved[1].map { it.toInt() }
        val (blockFraction, documentFraction) = saved[2].map { it.toFloat() }
        val (ordinal, count) = saved[3].map { it.toInt() }
        ReadingPosition(offset, line, blockFraction, documentFraction, blockFingerprint, documentFingerprint,
            ordinal, count)
    },
)

@Composable
private fun ReadingSurface(
    document: MarkdownDocument,
    onOpen: (String) -> Unit,
    justify: Boolean,
    state: LazyListState,
    linkText: (String) -> String,
) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val label = stringResource(R.string.link_clip_label)
    val confirmation = stringResource(R.string.link_copied)
    val currentLinkText by rememberUpdatedState(linkText)
    val copy: (String) -> Unit = { target ->
        requireNotNull(context.getSystemService(ClipboardManager::class.java))
            .setPrimaryClip(ClipData.newPlainText(label, currentLinkText(target)))
        scope.launch { snackbar.showSnackbar(confirmation) }
    }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalLinkText provides linkText) {
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize().testTag("markdown-reader"),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(
                    document.blocks, key = { _, block -> block.key }, contentType = { _, block -> block.kind },
                ) { _, block ->
                    BlockSurface(block, justify, onOpen, copy)
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun BlockSurface(
    block: MarkdownBlock,
    justify: Boolean,
    onOpen: (String) -> Unit,
    onCopy: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth().testTag("block-${block.key}")) {
        if (block.quoteDepth > 0) {
            Text(
                "|".repeat(block.quoteDepth),
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        val indent = block.listDepth - block.markers.size.coerceAtLeast(1) + 1
        Row(Modifier.weight(1f).padding(start = (indent * 12).dp)) {
            block.markers.forEach { marker ->
                val text = when (marker.checked) {
                    true -> "[x]"
                    false -> "[ ]"
                    null -> marker.number?.let { "$it." } ?: "\u2022"
                }
                Text(text, Modifier.padding(end = 8.dp))
            }
            Column(Modifier.weight(1f)) {
                BlockContent(block, justify, onOpen, onCopy)
            }
        }
    }
}

@Composable
private fun BlockContent(block: MarkdownBlock, justify: Boolean, onOpen: (String) -> Unit, onCopy: (String) -> Unit) {
    val typography = MaterialTheme.typography
    when (block.kind) {
        BlockKind.RULE -> HorizontalDivider()
        BlockKind.TABLE -> TableSurface(block, onOpen, onCopy)
        BlockKind.CODE, BlockKind.HTML -> ReaderText(
            block.content, onOpen, onCopy,
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            style = typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        )
        BlockKind.HEADING -> ReaderText(
            block.content, onOpen, onCopy, Modifier.fillMaxWidth(),
            style = when (block.headingLevel) {
                1 -> typography.headlineLarge
                2 -> typography.headlineMedium
                3 -> typography.headlineSmall
                else -> typography.titleLarge
            },
        )
        BlockKind.PARAGRAPH -> ReaderText(
            block.content, onOpen, onCopy, Modifier.fillMaxWidth(),
            alignment = if (justify && block.listDepth == 0) TextAlign.Justify else TextAlign.Start,
        )
    }
}

@Composable
private fun TableSurface(block: MarkdownBlock, onOpen: (String) -> Unit, onCopy: (String) -> Unit) {
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        block.table.forEachIndexed { index, row ->
            Row {
                row.forEach { cell ->
                    ReaderText(
                        cell.content, onOpen, onCopy, Modifier.width(180.dp).padding(8.dp),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Normal,
                        ),
                        alignment = when (cell.alignment) {
                            CellAlignment.LEFT -> TextAlign.Start
                            CellAlignment.CENTER -> TextAlign.Center
                            CellAlignment.RIGHT -> TextAlign.End
                        },
                    )
                }
            }
            HorizontalDivider()
        }
    }
}
