package io.github.stopcran.mdreader.sources

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.stopcran.mdreader.core.markdown.MarkdownDocument
import kotlinx.coroutines.flow.first

// Reader drawer building blocks styled after Material 3 (#75); ChoiceRow is shared by drawer settings.

// The current section is placed 1/CURRENT_SECTION_LIFT of the drawer height below its top.
private const val CURRENT_SECTION_LIFT = 3f

/** Material 3 drawer section header (Title small, on-surface-variant), exposed as a heading to TalkBack. */
@Composable
internal fun SectionHeader(text: String) {
    Text(text, Modifier.padding(top = 8.dp).semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * Material 3 navigation-drawer-item styling for a contents entry: a rounded secondary-container indicator marks
 * the current section. The 48 dp minimum height grows with wrapped titles at large font scales.
 */
@Composable
internal fun ContentsEntry(title: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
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

/**
 * Index into the headings of the reader's current section: the section of its first visible block. At the end of a
 * scrolled document the final headings can never reach the top, so there the latest drawer jump target counts while
 * it is still visible, and otherwise the last visible block does.
 */
internal fun currentSection(document: MarkdownDocument, listState: LazyListState, jumped: Int?): Int? {
    val atEnd = !listState.canScrollForward && listState.canScrollBackward
    val block = if (atEnd) {
        val visible = listState.layoutInfo.visibleItemsInfo.map { it.index }
        jumped?.takeIf { it in visible } ?: visible.lastOrNull() ?: listState.firstVisibleItemIndex
    } else {
        listState.firstVisibleItemIndex
    }
    return document.headingIndexAt(block)
}

/** Scrolls [item] into full view, a third of the viewport below the top, unless it is already fully shown. */
internal suspend fun LazyListState.reveal(item: Int) {
    val layout = snapshotFlow { layoutInfo }.first { it.totalItemsCount > item }
    val shown = layout.visibleItemsInfo.firstOrNull { it.index == item }
    if (shown == null || shown.offset < layout.viewportStartOffset ||
        shown.offset + shown.size > layout.viewportEndOffset) {
        scrollToItem(item)
        scrollBy(-layout.viewportSize.height / CURRENT_SECTION_LIFT)
    }
}
