package io.github.stopcran.mdreader.sources

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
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
        rule.onNodeWithText("Recently opened").assertIsDisplayed()
    }
}
