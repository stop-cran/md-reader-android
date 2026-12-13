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
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * The latest drawer jump target: at the end of a document it stays the current section while it is visible. A user
 * scroll of the reader clears it, so the current section follows the reader again (#78): a drag, even one that cannot
 * move the list at the end, or any other move of the reader (accessibility, keyboard, mouse wheel) that the jump
 * itself did not make.
 */
@Stable
internal class JumpTarget(state: MutableState<Int?>) {
    var block: Int? by state
        private set
    private var jumping = false
    private var settled: Pair<Int, Int>? = null

    /** Records [block] as the jump target and runs [scroll]; reader moves until it has settled are the jump's own. */
    suspend fun jump(block: Int, list: LazyListState, scroll: suspend () -> Unit) {
        jumping = true
        this.block = block
        try {
            scroll()
            // The scroll is measured, and so clamped at the end of the document, on the next frame.
            withFrameNanos {}
        } finally {
            settled = list.position()
            jumping = false
        }
    }

    fun clear() {
        block = null
    }

    fun onMoved(position: Pair<Int, Int>) {
        if (!jumping && position != settled) clear()
    }
}

private fun LazyListState.position() = firstVisibleItemIndex to firstVisibleItemScrollOffset

@Composable
internal fun rememberJumpTarget(identity: String?, listState: LazyListState): JumpTarget {
    val saved = rememberSaveable(identity) { mutableStateOf<Int?>(null) }
    val target = remember(saved) { JumpTarget(saved) }
    LaunchedEffect(listState, target) {
        launch {
            listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) target.clear() }
        }
        snapshotFlow { listState.position() }.drop(1).collect(target::onMoved)
    }
    return target
}
