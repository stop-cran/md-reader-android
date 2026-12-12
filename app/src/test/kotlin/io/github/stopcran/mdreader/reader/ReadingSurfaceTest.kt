package io.github.stopcran.mdreader.reader

import android.content.ClipboardManager
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import io.github.stopcran.mdreader.MdReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReadingSurfaceTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `long press copies actual URL with confirmation`() {
        rule.setContent {
            MdReaderTheme {
                MarkdownReader("[link](../next.md)", "base", { _, _ -> }, Modifier.fillMaxSize())
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("link").fetchSemanticsNodes().isNotEmpty() }
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText("link").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val point = layouts.single().getBoundingBox(1).center
        rule.onNodeWithText("link").performTouchInput { down(point) }
        rule.mainClock.advanceTimeBy(800)
        rule.onNodeWithText("link").performTouchInput { up() }
        rule.onNodeWithText("Link copied").assertIsDisplayed()
        rule.runOnIdle {
            val manager = RuntimeEnvironment.getApplication().getSystemService(ClipboardManager::class.java)
            assertEquals("../next.md", manager.primaryClip?.getItemAt(0)?.text?.toString())
        }
    }

    @Test
    fun `early drag on link scrolls parent lazy list without following`() {
        val state = LazyListState()
        var follows = 0
        rule.setContent {
            MdReaderTheme {
                MarkdownReader(
                    "# Reader\n\nAn introductory paragraph.\n\n[link](next.md)\n\n" +
                        "More ordinary reading text.\n\n".repeat(300),
                    "base", { _, _ -> follows++ }, Modifier.fillMaxSize(), listState = state,
                )
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("link").fetchSemanticsNodes().isNotEmpty() }
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText("link").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val reader = rule.onNodeWithTag("markdown-reader")
        val linkBounds = rule.onNodeWithText("link").fetchSemanticsNode().boundsInRoot
        val readerBounds = reader.fetchSemanticsNode().boundsInRoot
        val start = layouts.single().getBoundingBox(1).center + linkBounds.topLeft - readerBounds.topLeft
        reader.performTouchInput {
            down(start)
            moveTo(start + Offset(0f, -100f), delayMillis = 100)
            up()
        }
        rule.mainClock.advanceTimeBy(800)
        rule.runOnIdle {
            assertEquals(0, follows)
            assertTrue(state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0)
            assertTrue(state.layoutInfo.visibleItemsInfo.size < 303)
        }
    }

    @Test
    fun `replacing source updates content and preserves callback identity`() {
        val markdown = mutableStateOf("[old](old.md)")
        val source = mutableStateOf("old-source")
        val opened = mutableListOf<Pair<String, String>>()
        rule.setContent {
            MdReaderTheme {
                MarkdownReader(markdown.value, source.value, { base, target -> opened += base to target })
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("old").fetchSemanticsNodes().isNotEmpty() }
        rule.runOnIdle {
            markdown.value = "[new](new.md)"
            source.value = "new-source"
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("new").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("old").assertDoesNotExist()
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText("new").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val point = layouts.single().getBoundingBox(1).center
        rule.onNodeWithText("new").performTouchInput { down(point); up() }
        rule.runOnIdle { assertEquals(listOf("new-source" to "new.md"), opened) }
    }

    @Test
    fun `default scroll position resets when source identity changes`() {
        val source = mutableStateOf("a")
        rule.setContent {
            MdReaderTheme {
                MarkdownReader(
                    "# Top ${source.value}\n\n" + "Filler paragraph.\n\n".repeat(200),
                    source.value, { _, _ -> }, Modifier.fillMaxSize(),
                )
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("Top a").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("markdown-reader").performScrollToIndex(150)
        rule.onNodeWithText("Top a").assertDoesNotExist()
        rule.runOnIdle { source.value = "b" }
        rule.waitUntil(5000) { rule.onAllNodesWithText("Top b").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Top b").assertIsDisplayed()
    }

    @Test
    fun `paragraph justification is applied by default and can be disabled`() {
        val justify = mutableStateOf(true)
        val text = "A paragraph with enough words to wrap across several lines so its " +
            "first line can demonstrate the difference between justified and left aligned reading."
        rule.setContent {
            MdReaderTheme {
                MarkdownReader(text, "base", { _, _ -> }, Modifier.fillMaxSize(), justifyParagraphs = justify.value)
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        // Robolectric layout bounds ignore platform justification; the visual result is checked on the emulator.
        fun alignment(): TextAlign {
            val layouts = mutableListOf<TextLayoutResult>()
            rule.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertTrue(layout.lineCount > 1)
            return layout.layoutInput.style.textAlign
        }
        assertEquals(TextAlign.Justify, alignment())
        rule.runOnIdle { justify.value = false }
        assertEquals(TextAlign.Start, alignment())
    }
}
