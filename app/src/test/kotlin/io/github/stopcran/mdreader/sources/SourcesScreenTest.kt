package io.github.stopcran.mdreader.sources

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.DisposableEffect
import android.view.View
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.click
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import io.github.stopcran.mdreader.data.DocumentRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.stopcran.mdreader.MdReaderTheme
import io.github.stopcran.mdreader.ReaderSettings
import io.github.stopcran.mdreader.core.markdown.MarkdownParser
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import io.github.stopcran.mdreader.core.DocumentSource
import io.github.stopcran.mdreader.data.OpenDocument
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SourcesScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `system Back is handled only while a document is shown`() {
        val source = DocumentSource("web:document", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        var state by mutableStateOf(SourcesState(document = OpenDocument(source, "# Shown", 0L, true)))
        var backs = 0
        var dispatcher: OnBackPressedDispatcher? = null
        rule.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            MdReaderTheme { SourcesScreen(state, {}, {}, {}, {}, {}, {}, onBack = { backs++; true }) }
        }
        rule.runOnIdle {
            assertTrue(dispatcher!!.hasEnabledCallbacks())
            dispatcher!!.onBackPressed()
            assertEquals(1, backs)
            state = state.copy(document = null)
        }
        rule.runOnIdle { assertFalse(dispatcher!!.hasEnabledCallbacks()) }
    }

    @Test
    @Config(sdk = [27])
    fun `Back clears a block selection before closing the root document`() {
        selectionBack()
    }

    @Test
    @Config(sdk = [27])
    fun `predictive Back clears selection and cancellation keeps it`() {
        selectionBack(predictive = true)
    }

    @Test
    @Config(sdk = [27])
    fun `drawer Back precedes selection Back and document Back`() {
        selectionBack(drawer = true)
    }

    @Test
    @Config(sdk = [27])
    fun `Back navigates immediately after a tap cleared selection`() {
        selectionBack(dismissal = SelectionDismissal.TAP)
    }

    @Test
    @Config(sdk = [27])
    fun `Back navigates immediately after Copy cleared selection`() {
        selectionBack(dismissal = SelectionDismissal.COPY)
    }

    @Test
    @Config(sdk = [27])
    fun `Back navigates immediately after the selected block scrolls away`() {
        selectionBack(dismissal = SelectionDismissal.SCROLL)
    }

    @Test
    @Config(sdk = [27])
    fun `selection survives a handle drag while its block scrolls away and Back clears it`() {
        selectionBack(dismissal = SelectionDismissal.HANDLE_DRAG_SCROLL)
    }

    @Test
    @Config(sdk = [27])
    fun `one Back navigates when a scroll hid the toolbar before the block left view`() {
        selectionBack(dismissal = SelectionDismissal.HIDDEN_TOOLBAR_SCROLL)
    }

    private enum class SelectionDismissal { BACK, TAP, COPY, SCROLL, HANDLE_DRAG_SCROLL, HIDDEN_TOOLBAR_SCROLL }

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

    private fun selectionBack(
        predictive: Boolean = false,
        drawer: Boolean = false,
        dismissal: SelectionDismissal = SelectionDismissal.BACK,
    ) {
        val source = DocumentSource("web:selection", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val text = "Ordinary selectable text."
        val markdown = "# Title\n\n$text\n\n" + (1..40).joinToString("\n\n") { "Paragraph $it." }
        var state by mutableStateOf(SourcesState(document = OpenDocument(source, markdown, 0L, true)))
        val toolbar = SelectionToolbar()
        var backs = 0
        var dispatcher: OnBackPressedDispatcher? = null
        rule.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            CompositionLocalProvider(LocalTextContextMenuToolbarProvider provides toolbar) {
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
        val point = layouts.single().getBoundingBox(3).center
        rule.onNodeWithText(text).performTouchInput { down(point) }
        rule.mainClock.advanceTimeBy(800)
        rule.onNodeWithText(text).performTouchInput { up() }
        rule.runOnIdle {
            assertTrue(rule.onAllNodes(isPopup()).fetchSemanticsNodes().size >= 2)
            assertTrue(toolbar.visible)
        }
        if (drawer) {
            openMenu()
            rule.runOnIdle { dispatcher!!.onBackPressed() }
            rule.onNodeWithText("Close menu").assertDoesNotExist()
            rule.runOnIdle { assertEquals(0, backs) }
        }
        when (dismissal) {
            SelectionDismissal.TAP -> rule.onNodeWithText(text).performTouchInput { click(point) }
            SelectionDismissal.COPY -> rule.runOnIdle { toolbar.copy() }
            SelectionDismissal.SCROLL -> {
                rule.onNodeWithTag("markdown-reader").performScrollToIndex(20)
                rule.runOnIdle {
                    assertFalse(toolbar.visible)
                    assertFalse(toolbar.hasSelection())
                }
                // The trade-off is intentional: scrolling the block back does not restore the selection.
                rule.onNodeWithTag("markdown-reader").performScrollToIndex(0)
                rule.onNodeWithText(text).assertIsDisplayed()
                rule.runOnIdle {
                    assertTrue(rule.onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty())
                    assertFalse(toolbar.visible)
                    assertFalse(toolbar.hasSelection())
                }
            }
            SelectionDismissal.HIDDEN_TOOLBAR_SCROLL -> {
                rule.runOnIdle { toolbar.hide() }
                rule.runOnIdle { assertFalse(toolbar.visible) }
                rule.onNodeWithTag("markdown-reader").performScrollToIndex(20)
                rule.runOnIdle { dispatcher!!.onBackPressed() }
                rule.runOnIdle {
                    assertEquals(1, backs)
                    assertFalse(toolbar.hasSelection())
                }
                rule.onNodeWithText("MD Reader").assertIsDisplayed()
                return
            }
            SelectionDismissal.HANDLE_DRAG_SCROLL -> {
                val handle = rule.onAllNodes(isPopup())[0]
                handle.performTouchInput {
                    down(center)
                    repeat(5) { moveBy(Offset(0f, 8f)) }
                }
                rule.runOnIdle { assertFalse(toolbar.visible) }
                rule.onNodeWithTag("markdown-reader").performScrollToIndex(20)
                rule.runOnIdle { assertTrue(toolbar.hasSelection()) }
                rule.onNodeWithTag("markdown-reader").performScrollToIndex(0)
                handle.performTouchInput { up() }
                rule.runOnIdle {
                    assertTrue(toolbar.hasSelection())
                    dispatcher!!.onBackPressed()
                }
                rule.runOnIdle {
                    assertEquals(0, backs)
                    assertFalse(toolbar.hasSelection())
                }
            }
            SelectionDismissal.BACK -> {
                if (predictive) {
                    rule.runOnIdle {
                        dispatcher!!.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
                        dispatcher!!.dispatchOnBackProgressed(BackEventCompat(40f, 0f, .5f, BackEventCompat.EDGE_LEFT))
                        dispatcher!!.dispatchOnBackCancelled()
                    }
                    rule.runOnIdle {
                        assertEquals(0, backs)
                        assertTrue(rule.onAllNodes(isPopup()).fetchSemanticsNodes().size >= 2)
                        assertTrue(toolbar.visible)
                        dispatcher!!.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_RIGHT))
                    }
                }
                rule.runOnIdle { dispatcher!!.onBackPressed() }
                rule.onNodeWithText(text).assertIsDisplayed()
                rule.runOnIdle { assertEquals(0, backs) }
            }
        }
        rule.runOnIdle {
            assertTrue(rule.onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty())
            assertFalse(toolbar.visible)
        }
        rule.runOnIdle { dispatcher!!.onBackPressed() }
        rule.runOnIdle { assertEquals(1, backs) }
        rule.onNodeWithText("MD Reader").assertIsDisplayed()
    }

    @Test
    fun `system Back cancels an initial load from home`() {
        var backs = 0
        var dispatcher: OnBackPressedDispatcher? = null
        rule.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            MdReaderTheme {
                SourcesScreen(SourcesState(loading = true), {}, {}, {}, {}, {}, {}, onBack = { backs++; true })
            }
        }
        rule.runOnIdle {
            assertTrue(dispatcher!!.hasEnabledCallbacks())
            dispatcher!!.onBackPressed()
            assertEquals(1, backs)
        }
    }

    @Test
    fun `predictive Back that ends on the home screen is forwarded, not swallowed`() {
        var state by mutableStateOf(SourcesState(loading = true))
        var dispatcher: OnBackPressedDispatcher? = null
        var forwarded = 0
        var handled = 0
        rule.setContent {
            val owner = requireNotNull(LocalOnBackPressedDispatcherOwner.current)
            dispatcher = owner.onBackPressedDispatcher
            // Stands in for the system default, below the screen's handler.
            DisposableEffect(owner) {
                val below = object : OnBackPressedCallback(true) {
                    override fun handleOnBackPressed() { forwarded++ }
                }
                owner.onBackPressedDispatcher.addCallback(below)
                onDispose { below.remove() }
            }
            MdReaderTheme {
                SourcesScreen(state, {}, {}, {}, {}, {}, {}, onBack = {
                    (state.document != null || state.loading).also { if (it) handled++ }
                })
            }
        }
        rule.runOnIdle {
            dispatcher!!.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            // The start-up restore finishes on the home screen while the gesture is in progress.
            state = SourcesState()
        }
        rule.runOnIdle { dispatcher!!.onBackPressed() }
        rule.runOnIdle {
            assertEquals(0, handled)
            assertEquals(1, forwarded)
        }
        rule.runOnIdle { dispatcher!!.onBackPressed() }
        rule.runOnIdle { assertEquals(2, forwarded) }
    }

    /**
     * Shows a loading screen over a stand-in system handler, lets a predictive gesture end on home (so the composed
     * `enabled` is false), optionally shows a document again, then delivers Back, whose [onBack] always declines
     * after running [duringBack]. Returns how many Backs reached the stand-in system handler.
     */
    private fun forwardedAfterUnhandledBack(
        lifecycleOwner: LifecycleOwner? = null,
        documentShownAgain: Boolean = false,
        duringBack: (View) -> Unit = {},
    ): Int {
        var state by mutableStateOf(SourcesState(loading = true))
        var dispatcher: OnBackPressedDispatcher? = null
        var view: View? = null
        var forwarded = 0
        rule.setContent {
            val owner = requireNotNull(LocalOnBackPressedDispatcherOwner.current)
            dispatcher = owner.onBackPressedDispatcher
            view = LocalView.current
            // Stays registered after disposal, like the system default.
            DisposableEffect(owner) {
                owner.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
                    override fun handleOnBackPressed() { forwarded++ }
                })
                onDispose {}
            }
            CompositionLocalProvider(LocalLifecycleOwner provides (lifecycleOwner ?: LocalLifecycleOwner.current)) {
                MdReaderTheme {
                    SourcesScreen(state, {}, {}, {}, {}, {}, {}, onBack = { duringBack(view!!); false })
                }
            }
        }
        rule.runOnIdle {
            dispatcher!!.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            state = SourcesState()
        }
        if (documentShownAgain) {
            val source = DocumentSource("web:again", "https://example.com/doc.md",
                "https://example.com/doc.md", null, "doc.md")
            rule.runOnIdle { state = SourcesState(document = OpenDocument(source, "# Again", 0L, true)) }
        }
        rule.runOnIdle { dispatcher!!.onBackPressed() }
        return rule.runOnIdle { forwarded }
    }

    @Test
    fun `the probe forwards an unhandled Back when no guard applies`() {
        assertEquals(1, forwardedAfterUnhandledBack())
    }

    @Test
    fun `the posted forward is skipped once the handler is no longer registered`() {
        // Disposing the composition runs the handler's onDispose synchronously, before the posted forward runs.
        assertEquals(0, forwardedAfterUnhandledBack { (it.parent as AbstractComposeView).disposeComposition() })
    }

    @Test
    fun `the posted forward is skipped while the lifecycle is below STARTED`() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this).apply {
                currentState = Lifecycle.State.RESUMED
            }
        }
        assertEquals(0, forwardedAfterUnhandledBack(owner) {
            (owner.lifecycle as LifecycleRegistry).currentState = Lifecycle.State.CREATED
        })
    }

    @Test
    fun `the posted forward is skipped when the composed state shows a document again`() {
        assertEquals(0, forwardedAfterUnhandledBack(documentShownAgain = true))
    }

    @Test
    fun `missing section notice is shown before it is cleared`() {
        val source = DocumentSource("web:document", "https://example.com/doc.md",
            "https://example.com/doc.md", "gone", "doc.md")
        var state by mutableStateOf(SourcesState(
            document = OpenDocument(source, "# Shown", 0L, true), missingSection = "gone",
        ))
        rule.setContent {
            MdReaderTheme {
                SourcesScreen(state, {}, {}, {}, {}, {}, {},
                    onNoticeShown = { state = state.copy(missingSection = null) })
            }
        }
        rule.waitUntil(5000) {
            rule.onAllNodesWithText("Section “gone” was not found.").fetchSemanticsNodes().isNotEmpty()
        }
        val notice = rule.onNodeWithText("Section “gone” was not found.")
        notice.assertIsDisplayed()
        val node = notice.fetchSemanticsNode()
        val visible = node.boundsInRoot
        assertTrue("Notice clipped bounds $visible vs laid-out size ${node.size}",
            !visible.isEmpty && visible.width >= node.size.width - 1f && visible.height >= node.size.height - 1f)
    }

    @Test
    fun `loaded document is toolbar free and source actions open from drawer`() {
        val source = DocumentSource("web:document", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val state = SourcesState(document = OpenDocument(source, "# Loaded heading\n\nSaved text.", 0L, true))
        rule.setContent {
            MdReaderTheme {
                SourcesScreen(state, {}, {}, {}, {}, {}, {})
            }
        }
        rule.waitUntil(5000) {
            rule.onAllNodesWithText("Loaded heading").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Loaded heading").assertIsDisplayed()
        rule.onNodeWithText("Saved text.").assertIsDisplayed()
        rule.onNodeWithText("Sources").assertDoesNotExist()
        openMenu()
        rule.onNodeWithText("Offline copy from", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Sources").performClick()
        rule.onNodeWithText("Recently opened").assertIsDisplayed()
        rule.onNodeWithText("File").performClick()
        rule.onNodeWithText("Saved text.").assertIsDisplayed()
    }

    @Test
    fun `same fragment jumps on explicit reopening but not refresh or failed navigation`() {
        val source = DocumentSource("web:document", "https://example.com/doc.md",
            "https://example.com/doc.md", "%74arget", "doc.md")
        val markdown = (1..40).joinToString("\n\n") { "Before target $it." } + "\n\n# Target\n\nReached."
        var state by mutableStateOf(SourcesState(
            document = OpenDocument(source, markdown, 0L, true),
            openingToken = "first",
            initialFragment = "%74arget",
        ))
        rule.setContent { MdReaderTheme { SourcesScreen(state, {}, {}, {}, {}, {}, {}) } }
        rule.waitUntil(5000) { rule.onAllNodesWithText("Target").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Target").assertIsDisplayed()
        rule.onNodeWithTag("markdown-reader").performScrollToIndex(0)
        rule.onNodeWithText("Before target 1.").assertIsDisplayed()
        rule.runOnIdle {
            state = state.copy(document = OpenDocument(
                source, markdown.replace("Before target 1.", "Updated first paragraph."), 1L, false,
            ))
        }
        rule.waitUntil(5000) {
            rule.onAllNodesWithText("Updated first paragraph.").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Updated first paragraph.").assertIsDisplayed()
        rule.runOnIdle { state = state.copy(loading = true) }
        rule.onNodeWithText("Updated first paragraph.").assertIsDisplayed()
        rule.runOnIdle { state = state.copy(loading = false, error = "Another document failed") }
        rule.onNodeWithText("Updated first paragraph.").assertIsDisplayed()
        rule.runOnIdle { state = state.copy(openingToken = "second", error = null) }
        rule.waitUntil(5000) { rule.onAllNodesWithText("Target").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Target").assertIsDisplayed()
    }

    @Test
    fun `attention opens details and lost document state cannot leave a Sources sheet`() {
        val source = DocumentSource("web:document", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        var state by mutableStateOf(SourcesState(
            document = OpenDocument(source, "# Loaded", 0L, true), error = "Refresh failed",
        ))
        rule.setContent { MdReaderTheme { SourcesScreen(state, {}, {}, {}, {}, {}, {}) } }
        rule.onNodeWithText("Open Sources for operation details.").performClick()
        rule.onNodeWithText("Refresh failed", substring = true).assertIsDisplayed()
        rule.runOnIdle { state = state.copy(document = null) }
        rule.onAllNodesWithText("Recently opened").assertCountEquals(1)
        rule.onNodeWithText("MD Reader").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port")
    fun `dated offline notice wraps without ellipsis in portrait at double font scale`() {
        val source = DocumentSource("web:portrait", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val state = SourcesState(document = OpenDocument(source, "# Visible", 0L, true))
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                MdReaderTheme { SourcesScreen(state, {}, {}, {}, {}, {}, {}) }
            }
        }
        openMenu()
        val notice = rule.onNodeWithText("Offline copy from", substring = true)
        notice.performScrollTo().assertIsDisplayed()
        val results = mutableListOf<TextLayoutResult>()
        notice.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        assertTrue(results.single().lineCount >= 2)
        assertFalse(results.single().hasVisualOverflow)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port")
    fun `attention notice stays fully visible beside a wrapped offline date at double font scale`() {
        val source = DocumentSource("web:portrait-error", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val state = SourcesState(document = OpenDocument(source, "# Visible", 0L, true), error = "Refresh failed")
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                MdReaderTheme { SourcesScreen(state, {}, {}, {}, {}, {}, {}) }
            }
        }
        val visible = rule.onNodeWithText("Open Sources for operation details.").fetchSemanticsNode().boundsInRoot
        val visibleDp = visible.height / rule.density.density
        assertTrue("Visible attention height: ${visibleDp}dp", visibleDp >= 48f)
    }

    @Test
    fun `opening status stays visible after scrolling recent documents`() {
        val recents = (1..40).map {
            DocumentRecord("web:$it", "https://example.com/$it.md", "https://example.com/$it.md",
                "$it.md", "unused.document", 0L, null, null, 0L, 0L)
        }
        var state by mutableStateOf(SourcesState(recents = recents))
        rule.setContent { MdReaderTheme { SourcesScreen(state, {}, {}, {}, {}, {}, {}) } }
        rule.onNodeWithTag("source-list").performScrollToIndex(30)
        rule.runOnIdle { state = state.copy(error = "Failure after scrolling", loading = true) }
        rule.onNodeWithText("Failure after scrolling", substring = true).assertIsDisplayed()
        rule.onNodeWithText("30.md").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun `short screen at double font scale retains a readable viewport with errors and recents`() {
        val source = DocumentSource("web:short", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val recent = DocumentRecord(source.identity, source.sourceUrl, source.downloadUrl, source.title,
            "unused.document", 0L, null, null, 0L, 0L)
        val state = SourcesState(document = OpenDocument(source, "# Visible\n\nReadable text.", 0L, true),
            recents = listOf(recent), error = "A long failed navigation message. ".repeat(30))
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                MdReaderTheme { SourcesScreen(state, {}, {}, {}, {}, {}, {}) }
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("markdown-reader").fetchSemanticsNodes().isNotEmpty() }
        val reader = rule.onNodeWithTag("markdown-reader").fetchSemanticsNode().boundsInRoot
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        println("Short-screen root=${root.width / rule.density.density}x${root.height / rule.density.density}dp, " +
            "reader=${reader.height / rule.density.density}dp, fontScale=2")
        assertTrue("Expected landscape width", root.width / rule.density.density >= 600f)
        assertTrue("Reader height: ${reader.height}", reader.height >= 80f * rule.density.density)
        rule.onNodeWithText("Visible").assertIsDisplayed()
        rule.onNodeWithContentDescription("Open reader menu").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    fun `image status scrolls with sources so a short sheet keeps the source list usable`() {
        val source = DocumentSource("web:short-images", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val failures = (1..32).associate { "image-$it.png" to "A long image failure message. ".repeat(4) }
        val state = SourcesState(document = OpenDocument(source, "# Visible", 0L, true),
            error = "A long failed refresh message. ".repeat(30),
            images = ImagesState(total = 32, failures = failures))
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                MdReaderTheme { SourcesScreen(state, {}, {}, {}, {}, {}, {}) }
            }
        }
        rule.onNodeWithText("Open Sources for operation details.").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("source-list").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("A long failed refresh message", substring = true).performTouchInput { swipeUp() }
        rule.waitForIdle()
        val list = rule.onNodeWithTag("source-list").fetchSemanticsNode().boundsInRoot
        val root = rule.onAllNodes(isRoot())[0].fetchSemanticsNode().boundsInRoot
        val listDp = (minOf(list.bottom, root.bottom) - maxOf(list.top, root.top)) / rule.density.density
        println("Short-sheet list=$list root=$root visible=${listDp}dp")
        assertTrue("Source list height: ${listDp}dp", listDp >= 96f)
        rule.onNodeWithTag("source-list").performScrollToIndex(0)
        rule.onNodeWithText("Document URL", substring = true, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `handle swipe opens drawer and Back dismisses before page navigation`() {
        var backs = 0
        var dispatcher: OnBackPressedDispatcher? = null
        val source = DocumentSource("web:chrome", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        rule.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            MdReaderTheme {
                SourcesScreen(SourcesState(document = OpenDocument(source, "# Title", 0L, true)),
                    {}, {}, {}, {}, {}, {}, onBack = { backs++; true })
            }
        }
        rule.onNodeWithTag("reader-menu-handle").performTouchInput {
            swipe(Offset(2f, centerY), Offset(width + 120f, centerY))
        }
        rule.onNodeWithText("Close menu").assertIsDisplayed()
        rule.runOnIdle { dispatcher!!.onBackPressed() }
        rule.onNodeWithText("Close menu").assertDoesNotExist()
        rule.runOnIdle { assertEquals(0, backs); dispatcher!!.onBackPressed(); assertEquals(1, backs) }
        openMenu()
        rule.onNodeWithText("Close menu").performClick()
        rule.onNodeWithText("Close menu").assertDoesNotExist()
    }

    @Test
    fun `TOC and editable source line and percent use the shared block mapping`() {
        val source = DocumentSource("web:chrome", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val markdown = (1..30).joinToString("\n\n") { "Paragraph $it." } +
            "\n\n## Destination\n\n" + (31..60).joinToString("\n\n") { "Paragraph $it." }
        val parsed = io.github.stopcran.mdreader.core.markdown.MarkdownParser().parse(markdown)
        val heading = parsed.headings.single()
        rule.setContent {
            MdReaderTheme { SourcesScreen(SourcesState(document = OpenDocument(source, markdown, 0L, true)),
                {}, {}, {}, {}, {}, {}) }
        }
        openMenu()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("toc-${heading.blockIndex}").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("toc-${heading.blockIndex}").performClick()
        rule.onNodeWithText("Destination").assertIsDisplayed()
        openMenu()
        showGoTo(3)
        rule.onNodeWithTag("go-to-line", useUnmergedTree = true).performScrollTo().performTextReplacement("0")
        rule.onNodeWithText("Go to line").performScrollTo().assertIsNotEnabled()
        rule.onNodeWithTag("go-to-line", useUnmergedTree = true).performScrollTo().performTextReplacement("21")
        rule.onNodeWithText("Go to line").performScrollTo().performClick()
        val target = requireNotNull(io.github.stopcran.mdreader.core.reading.ReadingPositions.atLine(parsed, 21))
        rule.onNodeWithText(parsed.blocks[target.blockIndex].content.text).assertIsDisplayed()
        openMenu()
        showGoTo(3)
        rule.onNodeWithTag("go-to-percent", useUnmergedTree = true).performScrollTo().performTextReplacement("NaN")
        rule.onNodeWithText("Go to percentage").performScrollTo().assertIsNotEnabled()
        rule.onNodeWithTag("go-to-percent", useUnmergedTree = true).performScrollTo().performTextReplacement("50")
        rule.onNodeWithText("Go to percentage").performScrollTo().performClick()
        val halfway = requireNotNull(io.github.stopcran.mdreader.core.reading.ReadingPositions.atFraction(parsed, 0.5f))
        rule.onNodeWithText(parsed.blocks[halfway.blockIndex].content.text).assertIsDisplayed()
    }

    @Test
    fun `slider jumps using the same source fraction and recents open as explicit roots`() {
        val source = DocumentSource("web:chrome", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val markdown = (1..80).joinToString("\n\n") { "Paragraph $it." }
        val recent = DocumentRecord("web:recent", "https://example.com/recent.md", "https://example.com/recent.md",
            "Recent document", "unused.document", 0L, null, null, 0L, 0L)
        var opened = ""
        rule.setContent {
            MdReaderTheme { SourcesScreen(SourcesState(document = OpenDocument(source, markdown, 0L, true),
                recents = listOf(recent)), { opened = it }, {}, {}, {}, {}, {}) }
        }
        openMenu()
        showGoTo(2)
        rule.onNodeWithTag("go-to-slider", useUnmergedTree = true).performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) {
            it(0.5f)
        }
        val parsed = io.github.stopcran.mdreader.core.markdown.MarkdownParser().parse(markdown)
        val target = requireNotNull(io.github.stopcran.mdreader.core.reading.ReadingPositions.atFraction(parsed, 0.5f))
        rule.onNodeWithText(parsed.blocks[target.blockIndex].content.text).assertIsDisplayed()
        openMenu()
        showGoTo(2)
        rule.onNodeWithTag("reader-drawer").performScrollToIndex(4)
        rule.onNodeWithText("Recent document").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(recent.sourceUrl, opened) }
    }

    @Test
    fun `tap and vertical scroll starting inside the handle reach the reader`() {
        val source = DocumentSource("web:handle", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val link = "[" + "word ".repeat(300).trim() + "](https://example.com/far.md)"
        var state by mutableStateOf(SourcesState(document = OpenDocument(source, link, 0L, true)))
        var followed = ""
        rule.setContent {
            MdReaderTheme { SourcesScreen(state, {}, {}, {}, { followed = it }, {}, {}) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("markdown-reader").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("reader-menu-handle").performTouchInput { click(Offset(width - 4f, centerY)) }
        rule.runOnIdle { assertEquals("https://example.com/far.md", followed) }
        rule.onNodeWithText("Close menu").assertDoesNotExist()

        rule.runOnIdle {
            state = state.copy(document = OpenDocument(source.copy(identity = "web:handle-scroll"),
                (1..80).joinToString("\n\n") { "Paragraph $it." }, 0L, true))
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("Paragraph 1.").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("reader-menu-handle").performTouchInput {
            swipe(Offset(width - 4f, centerY + 40f), Offset(width - 4f, centerY - 600f))
        }
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("Paragraph 1.").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText("Close menu").assertDoesNotExist()
    }

    @Test
    fun `scrim tap dismisses the drawer`() {
        var backs = 0
        var dispatcher: OnBackPressedDispatcher? = null
        val source = DocumentSource("web:scrim", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        rule.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            MdReaderTheme {
                SourcesScreen(SourcesState(document = OpenDocument(source, "# Title", 0L, true)),
                    {}, {}, {}, {}, {}, {}, onBack = { backs++; true })
            }
        }
        openMenu()
        rule.onNodeWithText("Close menu").assertIsDisplayed()
        rule.onRoot().performTouchInput { click(Offset(width - 5f, centerY)) }
        rule.onNodeWithText("Close menu").assertDoesNotExist()
        rule.runOnIdle { assertEquals(0, backs) }
    }

    @Test
    fun `Back while the drawer is opening closes it before page navigation`() {
        var backs = 0
        var dispatcher: OnBackPressedDispatcher? = null
        val source = DocumentSource("web:opening", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        rule.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            MdReaderTheme {
                SourcesScreen(SourcesState(document = OpenDocument(source, "# Title", 0L, true)),
                    {}, {}, {}, {}, {}, {}, onBack = { backs++; true })
            }
        }
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Open reader menu").performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeByFrame()
        rule.runOnIdle { dispatcher!!.onBackPressed() }
        rule.mainClock.autoAdvance = true
        rule.onNodeWithText("Close menu").assertDoesNotExist()
        rule.runOnIdle { assertEquals(0, backs) }
    }

    @Test
    fun `open drawer survives recreation`() {
        val restoration = StateRestorationTester(rule)
        val source = DocumentSource("web:restore", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val state = SourcesState(document = OpenDocument(source, "# Title", 0L, true), openingToken = "kept")
        restoration.setContent { MdReaderTheme { SourcesScreen(state, {}, {}, {}, {}, {}, {}) } }
        openMenu()
        rule.onNodeWithText("Close menu").assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Close menu").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port")
    fun `handle and drawer controls are not clipped at double font scale`() {
        val source = DocumentSource("web:large", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val state = SourcesState(document = OpenDocument(source,
            "# Heading\n\n" + (1..20).joinToString("\n\n") { "Paragraph $it." }, 0L, true))
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                MdReaderTheme { SourcesScreen(state, {}, {}, {}, {}, {}, {}) }
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("markdown-reader").fetchSemanticsNodes().isNotEmpty() }
        assertUnclipped(rule.onNodeWithTag("reader-menu-handle"))
        openMenu()
        assertUnclipped(rule.onNodeWithText("Close menu"))
        rule.waitUntil(5000) { rule.onAllNodesWithText("Preparing Markdown…").fetchSemanticsNodes().isEmpty() }
        listOf("Go to line", "Go to percentage", "System", "Light", "Dark", "Justified", "Left aligned")
            .forEach { assertUnclipped(rule.onNodeWithText(it).performScrollTo()) }
    }

    @Test
    fun `go to a line inside a multi-line block reads back the same line`() {
        val source = DocumentSource("web:lines", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val markdown = "# Top\n\n" + (1..11).joinToString("\n") { "Alpha $it" } + "\n\n" +
            (1..80).joinToString("\n\n") { "Paragraph $it." }
        rule.setContent {
            MdReaderTheme { SourcesScreen(SourcesState(document = OpenDocument(source, markdown, 0L, true)),
                {}, {}, {}, {}, {}, {}) }
        }
        for (line in 4..13) {
            openMenu()
            showGoTo(3)
            rule.onNodeWithTag("go-to-line", useUnmergedTree = true).performScrollTo()
                .performTextReplacement(line.toString())
            rule.onNodeWithText("Go to line").performScrollTo().performClick()
            rule.onNodeWithText("Close menu").assertDoesNotExist()
            openMenu()
            showGoTo(3)
            val shown = rule.onNodeWithTag("go-to-line", useUnmergedTree = true).performScrollTo()
                .fetchSemanticsNode().config[SemanticsProperties.EditableText].text
            assertEquals("Line $line round trip", line.toString(), shown)
            rule.onNodeWithTag("reader-drawer").performScrollToIndex(0)
            rule.onNodeWithText("Close menu").performClick()
        }
    }

    @Test
    fun `drawer parses each text once, reuses it on reopening and reparses a refresh`() {
        val parsed = mutableListOf<String>()
        val source = DocumentSource("web:parse", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        var text by mutableStateOf("# One")
        rule.setContent {
            MdReaderTheme {
                ReaderChrome(SourcesState(document = OpenDocument(source, text, 0L, true)),
                    remember { LazyListState() }, ReaderSettings(), {}, {}, {}, {}, {},
                    parse = { parsed += it; MarkdownParser().parse(it) }) { Text("body") }
            }
        }
        rule.runOnIdle { assertEquals(emptyList<String>(), parsed) }
        openMenu()
        rule.waitUntil(5000) { rule.runOnIdle { parsed.size == 1 } }
        rule.onNodeWithText("Close menu").performClick()
        openMenu()
        rule.onNodeWithText("Close menu").assertIsDisplayed()
        rule.runOnIdle { text = "# Two" }
        rule.waitUntil(5000) { rule.runOnIdle { parsed.size >= 2 } }
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(listOf("# One", "# Two"), parsed) }
    }

    private fun openMenu() {
        rule.onNodeWithContentDescription("Open reader menu").performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun assertUnclipped(interaction: SemanticsNodeInteraction) {
        val node = interaction.fetchSemanticsNode()
        val visible = node.boundsInRoot
        assertTrue("Clipped bounds $visible vs laid-out size ${node.size}",
            !visible.isEmpty && visible.width >= node.size.width - 1f && visible.height >= node.size.height - 1f)
    }

    private fun showGoTo(index: Int) {
        rule.waitUntil(5000) { rule.onAllNodesWithText("Preparing Markdown…").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithTag("reader-drawer").performScrollToIndex(index)
    }
}
