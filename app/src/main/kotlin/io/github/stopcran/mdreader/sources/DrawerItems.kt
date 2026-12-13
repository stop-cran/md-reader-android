package io.github.stopcran.mdreader.sources

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.stopcran.mdreader.core.markdown.MarkdownDocument
import kotlinx.coroutines.flow.first
import java.net.URI

// Reader drawer building blocks styled after Material 3 (#75, #78); ChoiceRow is shared by drawer settings.

/** Horizontal margin between the drawer sheet and its list items (Material 3 navigation drawer item padding). */
internal val DRAWER_MARGIN = 12.dp

/**
 * Leading inset inside every drawer row: section headers, notes, Contents labels, radio buttons, list-item icons,
 * fields and dividers all start [DRAWER_MARGIN] + 16 dp from the sheet edge (#78).
 */
internal val ITEM_INSET = 16.dp

// The current section is placed 1/CURRENT_SECTION_LIFT of the drawer height below its top.
private const val CURRENT_SECTION_LIFT = 3f

/** Material 3 drawer section header (Title small, on-surface-variant), exposed as a heading to TalkBack. */
@Composable
internal fun SectionHeader(text: String) {
    Text(text, Modifier.padding(start = ITEM_INSET, end = ITEM_INSET, top = 16.dp, bottom = 8.dp)
        .semantics { heading() },
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Plain supporting text in the drawer, at the shared leading inset. */
@Composable
internal fun DrawerNote(text: String) {
    Text(text, Modifier.padding(horizontal = ITEM_INSET, vertical = 8.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Material 3 divider between drawer sections, inset like the rows it separates. */
@Composable
internal fun DrawerDivider() {
    HorizontalDivider(Modifier.padding(horizontal = ITEM_INSET, vertical = 8.dp))
}

/**
 * Material 3 navigation-drawer-item styling for a contents entry: a rounded secondary-container indicator marks
 * the current section. The 56 dp minimum height grows with wrapped titles at large font scales; heading levels
 * indent the label by [indent] while the indicator keeps the full row width.
 */
@Composable
internal fun ContentsEntry(title: String, selected: Boolean, indent: Dp, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        selected = selected, onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    ) {
        Box(Modifier.padding(start = ITEM_INSET + indent, end = ITEM_INSET, top = 12.dp, bottom = 12.dp),
            contentAlignment = Alignment.CenterStart) {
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
        modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.extraLarge)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = ITEM_INSET),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * Material 3 list item for a drawer action or a recent document: leading icon, headline and an optional
 * single-line supporting content, on the drawer's own container color with a rounded ripple.
 */
@Composable
internal fun DrawerListItem(
    @DrawableRes icon: Int,
    headline: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: (@Composable () -> Unit)? = null,
) {
    ListItem(
        headlineContent = { Text(headline) },
        modifier = modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).clickable(onClick = onClick),
        supportingContent = supporting,
        leadingContent = { Icon(painterResource(icon), contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

/**
 * A recent document's web address: its authority, whether it is plain HTTP (shown as an `http://` marker; HTTPS
 * shows none) and the rest. Everything is in ASCII form, so bidi or other format characters in the stored address
 * are percent-escaped and cannot reorder the displayed text.
 */
internal data class RecentWebSource(val authority: String, val path: String, val http: Boolean = false)

/** Web address of a recent document, or null for a document on this device. */
internal fun recentWebSource(sourceUrl: String): RecentWebSource? =
    runCatching { URI(URI(sourceUrl).toASCIIString()) }.getOrNull()
        ?.takeIf { (it.scheme == "https" || it.scheme == "http") && !it.host.isNullOrEmpty() }
        ?.let { uri ->
            RecentWebSource(uri.rawAuthority, uri.rawPath.orEmpty() + uri.rawQuery?.let { "?$it" }.orEmpty(),
                http = uri.scheme == "http")
        }

/**
 * One line naming a recent document's source, laid out left to right like any URL, also in RTL. The `http://` marker
 * and then the authority are measured first; an authority too long on its own loses its start, so the registrable end
 * of the host and the marker always show. The path takes the rest, shortened in the middle (#78).
 */
@Composable
internal fun RecentSourceLine(source: RecentWebSource?, onDevice: String) {
    if (source == null) {
        Text(onDevice, maxLines = 1, overflow = TextOverflow.Ellipsis)
        return
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row {
            if (source.http) Text("http://", maxLines = 1)
            Text(source.authority, maxLines = 1, overflow = TextOverflow.StartEllipsis)
            Text(source.path, Modifier.weight(1f, fill = false), maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis)
        }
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
