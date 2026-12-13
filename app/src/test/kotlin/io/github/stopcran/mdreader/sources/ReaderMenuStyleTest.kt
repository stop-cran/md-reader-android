package io.github.stopcran.mdreader.sources

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import io.github.stopcran.mdreader.MdReaderTheme
import io.github.stopcran.mdreader.ReaderOrientation
import io.github.stopcran.mdreader.ReaderSettings
import io.github.stopcran.mdreader.ReaderTheme
import io.github.stopcran.mdreader.core.DocumentSource
import io.github.stopcran.mdreader.core.markdown.MarkdownParser
import io.github.stopcran.mdreader.data.OpenDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Material 3 styling of the reader menu (#75): radio groups and the current-section indicator in Contents. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReaderMenuStyleTest {
    @get:Rule
    val rule = createComposeRule()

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
            // Theme precedes Screen orientation, which also has a "System" row.
            val node = rule.onAllNodesWithText(label).onFirst()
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
    fun `screen orientation is a radio group showing and changing the current choice`() {
        val source = DocumentSource("web:orientation", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        var settings by mutableStateOf(ReaderSettings(orientation = ReaderOrientation.LANDSCAPE))
        rule.setContent {
            MdReaderTheme {
                ReaderChrome(SourcesState(document = OpenDocument(source, "# One", 0L, true)),
                    remember { LazyListState() }, settings, {}, {}, {}, {}, {},
                    onOrientation = { settings = settings.copy(orientation = it) }) { Text("body") }
            }
        }
        openMenu()
        val drawer = rule.onNodeWithTag("reader-drawer")
        drawer.performScrollToNode(hasText("Screen orientation"))
        fun choice(orientation: ReaderOrientation): SemanticsNodeInteraction {
            drawer.performScrollToNode(hasTestTag("orientation-${orientation.name}"))
            val node = rule.onNodeWithTag("orientation-${orientation.name}")
            val semantics = node.fetchSemanticsNode()
            assertEquals(Role.RadioButton, semantics.config[SemanticsProperties.Role])
            assertTrue(SemanticsProperties.SelectableGroup in semantics.parent!!.config)
            return node
        }
        choice(ReaderOrientation.SYSTEM).assertIsNotSelected().assertTextEquals("System")
        choice(ReaderOrientation.PORTRAIT).assertIsNotSelected().assertTextEquals("Portrait")
        choice(ReaderOrientation.LANDSCAPE).assertIsSelected().assertTextEquals("Landscape")
        choice(ReaderOrientation.PORTRAIT).performClick()
        choice(ReaderOrientation.PORTRAIT).assertIsSelected()
        choice(ReaderOrientation.LANDSCAPE).assertIsNotSelected()
        rule.runOnIdle { assertEquals(ReaderOrientation.PORTRAIT, settings.orientation) }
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

        // The last section cannot reach the top of the reader; at the end it is still the current one.
        val last = parsed.headings.last()
        rule.onNodeWithTag("reader-drawer").performScrollToNode(hasTestTag("toc-${last.blockIndex}"))
        rule.onNodeWithTag("toc-${last.blockIndex}").performClick()
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
        openMenu()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("toc-${last.blockIndex}").fetchSemanticsNodes().isNotEmpty() }
        assertUnclipped(rule.onNodeWithTag("toc-${last.blockIndex}").assertIsSelected())
        rule.onNodeWithTag("toc-${parsed.headings[parsed.headings.size - 2].blockIndex}").assertIsNotSelected()

        // Another section on the final screen stays current after a jump to it, not the last one.
        val penultimate = parsed.headings[parsed.headings.size - 2]
        rule.onNodeWithTag("toc-${penultimate.blockIndex}").performClick()
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
        openMenu()
        rule.waitUntil(5000) {
            rule.onAllNodesWithTag("toc-${penultimate.blockIndex}").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("toc-${penultimate.blockIndex}").assertIsSelected()
        rule.onNodeWithTag("toc-${last.blockIndex}").assertIsNotSelected()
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
}
