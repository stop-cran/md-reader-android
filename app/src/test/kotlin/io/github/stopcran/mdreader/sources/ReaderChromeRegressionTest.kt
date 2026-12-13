package io.github.stopcran.mdreader.sources

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import io.github.stopcran.mdreader.MdReaderTheme
import io.github.stopcran.mdreader.core.DocumentSource
import io.github.stopcran.mdreader.data.OpenDocument
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReaderChromeRegressionTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    @Config(sdk = [27])
    fun `long press on ordinary text inside the handle selects without opening the drawer`() {
        val source = DocumentSource("web:handle-selection", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val text = "selectable words ".repeat(300).trim()
        rule.setContent {
            MdReaderTheme {
                SourcesScreen(SourcesState(document = OpenDocument(source, text, 0L, true)),
                    {}, {}, {}, {}, {}, {})
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        val point = glyphInsideHandle(text)
        val textNode = rule.onNodeWithText(text)
        val local = point - textNode.fetchSemanticsNode().boundsInRoot.topLeft
        textNode.performTouchInput {
            down(local)
            advanceEventTime(800)
            up()
        }
        rule.runOnIdle {
            assertTrue("Selection handles must be shown", rule.onAllNodes(isPopup()).fetchSemanticsNodes().size >= 2)
        }
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
    }

    @Test
    fun `early vertical swipe starting on a link inside the handle scrolls without following or opening`() {
        val source = DocumentSource("web:handle-link-drag", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val label = "linked words ".repeat(300).trim()
        val followed = mutableListOf<String>()
        rule.setContent {
            MdReaderTheme {
                SourcesScreen(SourcesState(document = OpenDocument(source,
                    "[$label](https://example.com/next.md)", 0L, true)),
                    {}, {}, {}, { followed += it }, {}, {})
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        val point = glyphInsideHandle(label)
        val reader = rule.onNodeWithTag("markdown-reader")
        val before = reader.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        rule.onRoot().performTouchInput {
            down(point)
            moveTo(point - Offset(0f, 120f), delayMillis = 50)
            up()
        }
        rule.mainClock.advanceTimeBy(800)
        rule.runOnIdle { assertTrue("A link drag must not follow the link", followed.isEmpty()) }
        val after = reader.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        assertTrue("The reader must scroll: $before -> $after", after > before)
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
    }

    @Test
    fun `rightward swipe starting on a link inside the handle opens the drawer without following`() {
        val source = DocumentSource("web:handle-link-swipe", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val label = "linked words ".repeat(300).trim()
        val followed = mutableListOf<String>()
        rule.setContent {
            MdReaderTheme {
                SourcesScreen(SourcesState(document = OpenDocument(source,
                    "[$label](https://example.com/next.md)", 0L, true)),
                    {}, {}, {}, { followed += it }, {}, {})
            }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        val point = glyphInsideHandle(label)
        rule.onRoot().performTouchInput {
            down(point)
            moveTo(point + Offset(120f, 0f), delayMillis = 50)
            up()
        }
        rule.mainClock.advanceTimeBy(800)
        rule.onNodeWithContentDescription("Close menu").assertIsDisplayed()
        rule.runOnIdle { assertTrue("A claimed swipe must not follow the link", followed.isEmpty()) }
    }

    @Test
    fun `a new opening token or document identity closes an open drawer`() {
        val source = DocumentSource("web:first", "https://example.com/first.md",
            "https://example.com/first.md", null, "first.md")
        var state by mutableStateOf(SourcesState(
            document = OpenDocument(source, "# First", 0L, true), openingToken = "first",
        ))
        rule.setContent { MdReaderTheme { SourcesScreen(state, {}, {}, {}, {}, {}, {}) } }
        openMenu()
        rule.onNodeWithContentDescription("Close menu").assertIsDisplayed()
        rule.runOnIdle { state = state.copy(openingToken = "reopened") }
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
        openMenu()
        rule.onNodeWithContentDescription("Close menu").assertIsDisplayed()
        rule.runOnIdle {
            state = state.copy(document = OpenDocument(source.copy(identity = "web:second"), "# Second", 0L, true))
        }
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
        rule.onNodeWithText("Second").assertIsDisplayed()
    }

    private fun openMenu() {
        rule.onNodeWithContentDescription("Open reader menu").performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun glyphInsideHandle(text: String): Offset {
        val interaction = rule.onNodeWithText(text)
        val results = mutableListOf<TextLayoutResult>()
        interaction.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        val origin = interaction.fetchSemanticsNode().boundsInRoot.topLeft
        val handle = rule.onNodeWithTag("reader-menu-handle").fetchSemanticsNode().boundsInRoot
        return text.indices.asSequence().filter { !text[it].isWhitespace() }
            .map { layout.getBoundingBox(it).center + origin }
            .first { handle.contains(it) }
    }
}
