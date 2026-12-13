package io.github.stopcran.mdreader.sources

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import io.github.stopcran.mdreader.MdReaderTheme
import io.github.stopcran.mdreader.core.DocumentSource
import io.github.stopcran.mdreader.data.OpenDocument
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Back with an active reader text selection (#36). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReaderSelectionBackTest {
    @get:Rule
    val rule = createComposeRule()

    private val text = "Ordinary selectable text."
    private val toolbar = SelectionToolbar()
    private var backs = 0
    private var dispatcher: OnBackPressedDispatcher? = null
    private var point = Offset.Zero

    @Test
    fun `Back clears a block selection before closing the root document`() {
        select()
        backClearsSelection()
        assertClearedThenBackNavigates()
    }

    @Test
    fun `Back clears a selection shown by the platform toolbar the app does not provide`() {
        // Production has no app-level toolbar provider: foundation installs one inside each SelectionContainer.
        select(injectToolbar = false)
        rule.runOnIdle { dispatcher!!.onBackPressed() }
        rule.onNodeWithText(text).assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(0, backs)
            assertTrue(rule.onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty())
            dispatcher!!.onBackPressed()
        }
        rule.runOnIdle { assertEquals(1, backs) }
        rule.onNodeWithText("MD Reader").assertIsDisplayed()
    }

    @Test
    fun `predictive Back clears selection and cancellation keeps it`() {
        select()
        rule.runOnIdle {
            dispatcher!!.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher!!.dispatchOnBackProgressed(BackEventCompat(40f, 0f, .5f, BackEventCompat.EDGE_LEFT))
            dispatcher!!.dispatchOnBackCancelled()
        }
        rule.runOnIdle {
            assertEquals(0, backs)
            assertSelectionShown()
            dispatcher!!.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_RIGHT))
        }
        backClearsSelection()
        assertClearedThenBackNavigates()
    }

    @Test
    fun `drawer Back precedes selection Back and document Back`() {
        select()
        rule.onNodeWithContentDescription("Open reader menu").performSemanticsAction(SemanticsActions.OnClick)
        rule.runOnIdle { dispatcher!!.onBackPressed() }
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
        rule.runOnIdle { assertEquals(0, backs) }
        backClearsSelection()
        assertClearedThenBackNavigates()
    }

    @Test
    fun `Back navigates immediately after a tap cleared selection`() {
        select()
        rule.onNodeWithText(text).performTouchInput { click(point) }
        assertClearedThenBackNavigates()
    }

    @Test
    fun `Back navigates immediately after Copy cleared selection`() {
        select()
        rule.runOnIdle { toolbar.copy() }
        assertClearedThenBackNavigates()
    }

    @Test
    fun `Back navigates immediately after the selected block scrolls away`() {
        select()
        scrollTo(20)
        rule.runOnIdle {
            assertFalse(toolbar.visible)
            assertFalse(toolbar.hasSelection())
        }
        // The trade-off is intentional: scrolling the block back does not restore the selection.
        scrollTo(0)
        rule.onNodeWithText(text).assertIsDisplayed()
        rule.runOnIdle { assertFalse(toolbar.hasSelection()) }
        assertClearedThenBackNavigates()
    }

    @Test
    fun `selection survives a handle drag while its block scrolls away and Back clears it`() {
        select()
        val handle = rule.onAllNodes(isPopup())[0]
        handle.performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(0f, 8f)) }
        }
        rule.runOnIdle { assertFalse(toolbar.visible) }
        scrollTo(20)
        rule.runOnIdle { assertTrue(toolbar.hasSelection()) }
        scrollTo(0)
        handle.performTouchInput { up() }
        rule.runOnIdle {
            assertTrue(toolbar.hasSelection())
            dispatcher!!.onBackPressed()
        }
        rule.runOnIdle {
            assertEquals(0, backs)
            assertFalse(toolbar.hasSelection())
        }
        assertClearedThenBackNavigates()
    }

    @Test
    fun `one Back navigates when a scroll hid the toolbar before the block left view`() {
        select()
        rule.runOnIdle { toolbar.hide() }
        rule.runOnIdle { assertFalse(toolbar.visible) }
        scrollTo(20)
        rule.runOnIdle { dispatcher!!.onBackPressed() }
        rule.runOnIdle {
            assertEquals(1, backs)
            assertFalse(toolbar.hasSelection())
        }
        rule.onNodeWithText("MD Reader").assertIsDisplayed()
    }

    private fun select(injectToolbar: Boolean = true) {
        val source = DocumentSource("web:selection", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val markdown = "# Title\n\n$text\n\n" + (1..40).joinToString("\n\n") { "Paragraph $it." }
        var state by mutableStateOf(SourcesState(document = OpenDocument(source, markdown, 0L, true)))
        rule.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            CompositionLocalProvider(LocalTextContextMenuToolbarProvider provides toolbar.takeIf { injectToolbar }) {
                MdReaderTheme {
                    SourcesScreen(state, {}, {}, {}, {}, {}, {}, onBack = {
                        backs++
                        state = state.copy(document = null)
                        true
                    })
                }
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        point = layouts.single().getBoundingBox(3).center
        rule.onNodeWithText(text).performTouchInput { down(point) }
        rule.mainClock.advanceTimeBy(800)
        rule.onNodeWithText(text).performTouchInput { up() }
        rule.runOnIdle {
            assertTrue(rule.onAllNodes(isPopup()).fetchSemanticsNodes().size >= 2)
            if (injectToolbar) assertTrue(toolbar.visible)
        }
    }

    private fun scrollTo(index: Int) = rule.onNodeWithTag("markdown-reader").performScrollToIndex(index)

    private fun assertSelectionShown() {
        assertTrue(rule.onAllNodes(isPopup()).fetchSemanticsNodes().size >= 2)
        assertTrue(toolbar.visible)
    }

    private fun backClearsSelection() {
        rule.runOnIdle { dispatcher!!.onBackPressed() }
        rule.onNodeWithText(text).assertIsDisplayed()
        rule.runOnIdle { assertEquals(0, backs) }
    }

    private fun assertClearedThenBackNavigates() {
        rule.runOnIdle {
            assertTrue(rule.onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty())
            assertFalse(toolbar.visible)
        }
        rule.runOnIdle { dispatcher!!.onBackPressed() }
        rule.runOnIdle { assertEquals(1, backs) }
        rule.onNodeWithText("MD Reader").assertIsDisplayed()
    }

    private class SelectionToolbar : TextContextMenuProvider {
        var visible = false
        var data: TextContextMenuDataProvider? = null
        private var closed = CompletableDeferred<Unit>()
        private val session = object : TextContextMenuSession {
            override fun close() { closed.complete(Unit) }
        }

        override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
            data = dataProvider
            closed = CompletableDeferred()
            visible = true
            try {
                closed.await()
            } finally {
                visible = false
            }
        }

        /** Hides the toolbar without touching the selection, as a platform toolbar may during a scroll. */
        fun hide() = session.close()

        fun copy() {
            requireNotNull(data).data().components.filterIsInstance<TextContextMenuItem>()
                .single { it.key == TextContextMenuKeys.CopyKey }.onClick(session)
        }

        fun hasSelection() = data?.data()?.components?.any { it.key == TextContextMenuKeys.CopyKey } == true
    }
}
