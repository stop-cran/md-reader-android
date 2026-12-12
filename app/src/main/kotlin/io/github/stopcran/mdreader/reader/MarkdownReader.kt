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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Standalone rendering boundary. [sourceIdentity] is opaque; callers own document loading and routing.
 * [onLink] receives the original Markdown target, not a resolved or opened URL.
 * [initialFragment] is the raw URL fragment without '#'; it is decoded once and applied only initially.
 * [openingToken] changes for a successful explicit opening, not for a refresh or failed navigation.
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
) {
    val parser = remember { MarkdownParser() }
    var initialTargetApplied by rememberSaveable(sourceIdentity, initialFragment, openingToken) {
        mutableStateOf(false)
    }
    val parsed by key(markdown, sourceIdentity) {
        produceState<ParseState>(ParseState.Loading) {
            value = withContext(Dispatchers.Default) {
                try {
                    ParseState.Ready(parser.parse(markdown))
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
        val state = parsed
        if (state is ParseState.Ready && initialFragment != null && !initialTargetApplied) {
            state.document.blockForAnchor(initialFragment)?.let { listState.scrollToItem(it) }
            initialTargetApplied = true
        }
    }
    Surface(modifier) {
        when (val state = parsed) {
            ParseState.Loading -> Text(stringResource(R.string.reader_loading), Modifier.padding(20.dp))
            ParseState.Failed -> Text(stringResource(R.string.reader_failed), Modifier.padding(20.dp))
            is ParseState.Ready -> key(sourceIdentity) {
                ReadingSurface(state.document, { onLink(sourceIdentity, it) }, justifyParagraphs, listState)
            }
        }
    }
}

private sealed interface ParseState {
    data object Loading : ParseState
    data object Failed : ParseState
    data class Ready(val document: MarkdownDocument) : ParseState
}

@Composable
private fun ReadingSurface(
    document: MarkdownDocument,
    onOpen: (String) -> Unit,
    justify: Boolean,
    state: LazyListState,
) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val label = stringResource(R.string.link_clip_label)
    val confirmation = stringResource(R.string.link_copied)
    val copy: (String) -> Unit = { target ->
        requireNotNull(context.getSystemService(ClipboardManager::class.java))
            .setPrimaryClip(ClipData.newPlainText(label, target))
        scope.launch { snackbar.showSnackbar(confirmation) }
    }
    Box(Modifier.fillMaxSize()) {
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
