package io.github.stopcran.mdreader.sources

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

/**
 * The latest drawer jump target: at the end of a document it stays the current section while it is visible. A user
 * scroll of the reader clears it, so the current section follows the reader again (#78): a drag, even one that cannot
 * move the list at the end, or any other user scroll (TalkBack, keyboard, mouse wheel), which runs as a scroll in
 * progress. The reader's own instant repositioning (restoring its position after recreation or a refresh, a
 * relayout) and the jump itself keep it.
 */
@Stable
internal class JumpTarget(state: MutableState<Int?>) {
    var block: Int? by state
        private set
    private var jumping = false

    /** Records [block] as the jump target and runs [scroll], whose own scrolling never clears it. */
    suspend fun jump(block: Int, scroll: suspend () -> Unit) {
        jumping = true
        this.block = block
        try {
            scroll()
        } finally {
            jumping = false
        }
    }

    fun onUserScroll() {
        if (!jumping) block = null
    }
}

@Composable
internal fun rememberJumpTarget(identity: String?, listState: LazyListState): JumpTarget {
    val saved = rememberSaveable(identity) { mutableStateOf<Int?>(null) }
    val target = remember(saved) { JumpTarget(saved) }
    LaunchedEffect(listState, target) {
        launch {
            listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) target.onUserScroll() }
        }
        // Instant scrollToItem repositioning starts and ends within one snapshot, so only real scrolls are seen here.
        snapshotFlow { listState.isScrollInProgress }.filter { it }.collect { target.onUserScroll() }
    }
    return target
}
