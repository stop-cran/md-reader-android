package io.github.stopcran.mdreader.sources

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import io.github.stopcran.mdreader.data.DocumentRecord
import org.junit.Assert.assertTrue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.stopcran.mdreader.MdReaderTheme
import io.github.stopcran.mdreader.core.DocumentSource
import io.github.stopcran.mdreader.data.OpenDocument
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
    fun `loaded document renders Markdown in a bounded reader beside source controls`() {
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
        rule.onNodeWithText("Offline copy from", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Sources").performClick()
        rule.onNodeWithText("Recently opened").assertIsDisplayed()
        rule.onNodeWithText("File").performClick()
        rule.onNodeWithText("Saved text.").assertIsDisplayed()
    }

    @Test
    fun `initial fragment opens its heading without jumping back on refresh`() {
        val source = DocumentSource("web:document", "https://example.com/doc.md",
            "https://example.com/doc.md", "%74arget", "doc.md")
        val markdown = (1..40).joinToString("\n\n") { "Before target $it." } + "\n\n# Target\n\nReached."
        var state by mutableStateOf(SourcesState(
            document = OpenDocument(source, markdown, 0L, true),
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
        rule.onNodeWithText("Sources").assertIsDisplayed()
    }
}
