package io.github.stopcran.mdreader.reader

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.text.TextLayoutResult
import io.github.stopcran.mdreader.core.markdown.MarkdownLink

internal fun linkAt(
    position: Offset,
    layout: TextLayoutResult?,
    links: List<MarkdownLink>,
): MarkdownLink? {
    if (layout == null) return null
    val bounds = Rect(0f, 0f, layout.size.width.toFloat(), layout.size.height.toFloat())
    val offset = layout.getOffsetForPosition(position)
    return if (bounds.contains(position) && offset < layout.layoutInput.text.length &&
        layout.getBoundingBox(offset).contains(position)
    ) links.firstOrNull { offset >= it.start && offset < it.end } else null
}

internal suspend fun PointerInputScope.detectMarkdownLinks(
    findLink: (Offset) -> MarkdownLink?,
    onOpen: (String) -> Unit,
    onCopy: (String) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val link = findLink(down.position) ?: return@awaitEachGesture
        // Disable selection only for this link press. Moves remain available to parent scrolling.
        down.consume()
        val finished = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            var done = false
            while (!done) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                when {
                    change == null || change.isConsumed || event.changes.size != 1 ||
                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop -> done = true
                    !change.pressed -> {
                        if (findLink(change.position) == link) onOpen(link.target)
                        change.consume()
                        done = true
                    }
                }
            }
            true
        }
        if (finished == null) {
            onCopy(link.target)
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}
