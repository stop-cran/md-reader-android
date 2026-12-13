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
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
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
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.semantics.Role
import io.github.stopcran.mdreader.ReaderTheme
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
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import io.github.stopcran.mdreader.core.DocumentSource
import io.github.stopcran.mdreader.data.OpenDocument
import java.util.concurrent.CopyOnWriteArrayList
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
        assertUnclipped(rule.onNodeWithText("Open Sources for operation details."))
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
        rule.onNodeWithContentDescription("Close menu").assertIsDisplayed()
        rule.runOnIdle { dispatcher!!.onBackPressed() }
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
        rule.runOnIdle { assertEquals(0, backs); dispatcher!!.onBackPressed(); assertEquals(1, backs) }
        openMenu()
        rule.onNodeWithContentDescription("Close menu").performClick()
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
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
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()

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
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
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
        rule.onNodeWithContentDescription("Close menu").assertIsDisplayed()
        rule.onRoot().performTouchInput { click(Offset(width - 5f, centerY)) }
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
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
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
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
        rule.onNodeWithContentDescription("Close menu").assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithContentDescription("Close menu").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port")
    fun `handle and drawer controls are not clipped at double font scale`() {
        val source = DocumentSource("web:large", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val state = SourcesState(document = OpenDocument(source,
            "# Heading\n\n" + (1..20).joinToString("\n\n") { "Paragraph $it." }, 0L, true),
            error = "Refresh failed")
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                MdReaderTheme { SourcesScreen(state, {}, {}, {}, {}, {}, {}) }
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("markdown-reader").fetchSemanticsNodes().isNotEmpty() }
        assertUnclipped(rule.onNodeWithTag("reader-menu-handle"))
        openMenu()
        assertUnclipped(rule.onNodeWithContentDescription("Close menu"))
        rule.waitUntil(5000) { rule.onAllNodesWithText("Preparing Markdown…").fetchSemanticsNodes().isEmpty() }
        val drawer = rule.onNodeWithTag("reader-drawer")
        listOf("Go to line", "Go to percentage", "System", "Light", "Dark", "Justified", "Left aligned").forEach {
            drawer.performScrollToNode(hasText(it))
            assertUnclipped(rule.onNodeWithText(it).performScrollTo())
        }
        listOf("go-to-line", "go-to-percent").forEach {
            drawer.performScrollToNode(hasText("Go to line"))
            assertUnclipped(rule.onNodeWithTag(it, useUnmergedTree = true).performScrollTo())
        }
        drawer.performScrollToNode(hasText("Go to line"))
        rule.assertSliderUnclipped()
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
            rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
            openMenu()
            showGoTo(3)
            val shown = rule.onNodeWithTag("go-to-line", useUnmergedTree = true).performScrollTo()
                .fetchSemanticsNode().config[SemanticsProperties.EditableText].text
            assertEquals("Line $line round trip", line.toString(), shown)
            rule.onNodeWithTag("reader-drawer").performScrollToIndex(0)
            rule.onNodeWithContentDescription("Close menu").performClick()
        }
    }

    @Test
    fun `drawer parses each text once, reuses it on reopening and reparses a refresh`() {
        val parsed = CopyOnWriteArrayList<String>()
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
        rule.waitUntil(5000) { rule.onAllNodesWithText("One").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("One").assertIsDisplayed()
        rule.onNodeWithContentDescription("Close menu").performClick()
        openMenu()
        rule.onNodeWithContentDescription("Close menu").assertIsDisplayed()
        rule.runOnIdle { text = "# Two" }
        rule.waitUntil(5000) { rule.runOnIdle { parsed.size >= 2 } }
        rule.waitUntil(5000) { rule.onAllNodesWithText("Two").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Two").assertIsDisplayed()
        rule.onNodeWithText("One").assertDoesNotExist()
        rule.runOnIdle { assertEquals(listOf("# One", "# Two"), parsed) }
    }

    @Test
    fun `theme and alignment are radio groups showing and changing the current choice`() {
        val source = DocumentSource("web:radio", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        var settings by mutableStateOf(ReaderSettings(theme = ReaderTheme.DARK, justify = false))
        rule.setContent {
            MdReaderTheme {
                ReaderChrome(SourcesState(document = OpenDocument(source, "# One", 0L, true)),
                    remember { LazyListState() }, settings,
                    { settings = settings.copy(theme = it) }, { settings = settings.copy(justify = it) },
                    {}, {}, {}) { Text("body") }
            }
        }
        openMenu()
        val drawer = rule.onNodeWithTag("reader-drawer")
        fun choice(label: String): SemanticsNodeInteraction {
            drawer.performScrollToNode(hasText(label))
            val node = rule.onNodeWithText(label)
            val semantics = node.fetchSemanticsNode()
            assertEquals(Role.RadioButton, semantics.config[SemanticsProperties.Role])
            assertTrue(SemanticsProperties.SelectableGroup in semantics.parent!!.config)
            return node
        }
        choice("Dark").assertIsSelected()
        listOf("System", "Light", "Justified").forEach { choice(it).assertIsNotSelected() }
        choice("Left aligned").assertIsSelected()
        choice("Light").performClick()
        choice("Justified").performClick()
        choice("Light").assertIsSelected()
        choice("Dark").assertIsNotSelected()
        choice("Justified").assertIsSelected()
        choice("Left aligned").assertIsNotSelected()
        rule.runOnIdle { assertEquals(ReaderSettings(theme = ReaderTheme.LIGHT, justify = true), settings) }
    }

    @Test
    fun `contents highlights the current section, reveals it on opening and follows jumps`() {
        val source = DocumentSource("web:current", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val markdown = "Intro.\n\n" + (1..60).joinToString("\n\n") { "## Section $it\n\nParagraph $it." }
        val parsed = MarkdownParser().parse(markdown)
        rule.setContent {
            MdReaderTheme { SourcesScreen(SourcesState(document = OpenDocument(source, markdown, 0L, true)),
                {}, {}, {}, {}, {}, {}) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("markdown-reader").fetchSemanticsNodes().isNotEmpty() }
        openMenu()
        val first = "toc-${parsed.headings.first().blockIndex}"
        rule.waitUntil(5000) { rule.onAllNodesWithTag(first).fetchSemanticsNodes().isNotEmpty() }
        // Before the first heading nothing is current.
        parsed.headings.take(5).forEach { rule.onNodeWithTag("toc-${it.blockIndex}").assertIsNotSelected() }
        val target = parsed.headings[49]
        rule.onNodeWithTag("reader-drawer").performScrollToNode(hasTestTag("toc-${target.blockIndex}"))
        rule.onNodeWithTag("toc-${target.blockIndex}").performClick()
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
        openMenu()
        rule.waitUntil(5000) {
            rule.onAllNodesWithTag("toc-${target.blockIndex}").fetchSemanticsNodes().isNotEmpty()
        }
        assertUnclipped(rule.onNodeWithTag("toc-${target.blockIndex}").assertIsSelected())
        rule.onNodeWithTag("toc-${parsed.headings[48].blockIndex}").assertIsNotSelected()
        rule.onNodeWithTag("toc-${parsed.headings[50].blockIndex}").assertIsNotSelected()
    }

    private fun openMenu() {
        rule.onNodeWithContentDescription("Open reader menu").performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun assertUnclipped(interaction: SemanticsNodeInteraction) {
        val node = interaction.fetchSemanticsNode()
        val visible = node.boundsInRoot
        assertTrue("Clipped bounds $visible vs laid-out size ${node.size} at ${node.positionInRoot}, " +
            "parent ${node.parent?.boundsInRoot}, tag ${node.config.getOrNull(SemanticsProperties.TestTag)}",
            !visible.isEmpty && visible.width >= node.size.width - 1f && visible.height >= node.size.height - 1f)
    }

    private fun showGoTo(index: Int) {
        rule.waitUntil(5000) { rule.onAllNodesWithText("Preparing Markdown…").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithTag("reader-drawer").performScrollToIndex(index)
    }
}

/**
 * Material3 1.5's Slider widens one internal layer by its thumb overhang and pads it back (measured at 2x font:
 * that layer 312 px, the slider and its track/thumb layer 292 px in a 292 px drawer), and its 48 dp touch target
 * overhangs a 44 dp slider vertically, so its semantics size exceeds the drawer although nothing is cut off.
 * Check that the innermost (drag, track and thumb) layer is unclipped and that the whole slider, unclipped, lies
 * inside the drawer content. The thumb is placed within that innermost box for every value: the measure policy
 * sizes it as track + thumb and offsets the thumb by the coerced fraction of the track width.
 */
private fun SemanticsNodeInteractionsProvider.assertSliderUnclipped() {
    val node = onNodeWithTag("go-to-slider", useUnmergedTree = true).performScrollTo().fetchSemanticsNode()
    val content = onNodeWithTag("reader-drawer").fetchSemanticsNode().boundsInRoot
    val layers = node.layoutInfo.getModifierInfo()
    val track = layers.last().coordinates
    val trackBounds = track.boundsInRoot()
    assertTrue("Slider track ${layers.last().modifier} clipped: $trackBounds vs ${track.size} in $content",
        !trackBounds.isEmpty && trackBounds.width >= track.size.width - 1f &&
            trackBounds.height >= track.size.height - 1f)
    val outer = layers.first().coordinates
    val left = outer.positionInRoot().x
    assertTrue("Slider ${layers.first().modifier} at $left width ${outer.size.width} overflows $content",
        left >= content.left - 0.5f && left + outer.size.width <= content.right + 0.5f)
}
