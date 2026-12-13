package io.github.stopcran.mdreader.sources

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import io.github.stopcran.mdreader.MdReaderTheme
import io.github.stopcran.mdreader.ReaderOrientation
import io.github.stopcran.mdreader.ReaderSettings
import io.github.stopcran.mdreader.ReaderTheme
import io.github.stopcran.mdreader.core.DocumentSource
import io.github.stopcran.mdreader.core.markdown.MarkdownParser
import io.github.stopcran.mdreader.data.DocumentRecord
import io.github.stopcran.mdreader.data.OpenDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Material 3 styling of the reader menu (#75, #78): radio groups, the current-section indicator in Contents, a shared
 * leading inset, recents as list items and the drawer's scroll position across recreation.
 */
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

        // A user scroll ends the jump, even one that stays at the end: the highlight follows the reader again (#78).
        rule.onNodeWithTag("reader-drawer").performScrollToNode(hasTestTag("close-menu"))
        rule.onNodeWithContentDescription("Close menu").performClick()
        rule.onNodeWithTag("markdown-reader").performTouchInput { swipeUp() }
        openMenu()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("toc-${last.blockIndex}").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("toc-${last.blockIndex}").assertIsSelected()
        rule.onNodeWithTag("toc-${penultimate.blockIndex}").assertIsNotSelected()
    }

    @Test
    fun `a reader scroll without a drag also clears the jump target at the end of the document`() {
        val source = DocumentSource("web:wheel", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val markdown = "Intro.\n\n" + (1..60).joinToString("\n\n") { "## Section $it\n\nParagraph $it." }
        val parsed = MarkdownParser().parse(markdown)
        rule.setContent {
            MdReaderTheme { SourcesScreen(SourcesState(document = OpenDocument(source, markdown, 0L, true)),
                {}, {}, {}, {}, {}, {}) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("markdown-reader").fetchSemanticsNodes().isNotEmpty() }
        val last = parsed.headings.last()
        val penultimate = parsed.headings[parsed.headings.size - 2]
        val reader = rule.onNodeWithTag("markdown-reader")
        reader.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        openMenu()
        rule.waitUntil(5000) {
            rule.onAllNodesWithTag("toc-${penultimate.blockIndex}").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("reader-drawer").performScrollToNode(hasTestTag("toc-${penultimate.blockIndex}"))
        rule.onNodeWithTag("toc-${penultimate.blockIndex}").performClick()
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
        openMenu()
        rule.waitUntil(5000) {
            rule.onAllNodesWithTag("toc-${penultimate.blockIndex}").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("toc-${penultimate.blockIndex}").assertIsSelected()
        rule.onNodeWithTag("reader-drawer").performScrollToNode(hasTestTag("close-menu"))
        rule.onNodeWithContentDescription("Close menu").performClick()
        reader.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -300f) }
        reader.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        openMenu()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("toc-${last.blockIndex}").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("toc-${last.blockIndex}").assertIsSelected()
        rule.onNodeWithTag("toc-${penultimate.blockIndex}").assertIsNotSelected()
    }

    @Test
    fun `the jump target survives recreation, when the reader repositions itself without a user scroll`() {
        val source = DocumentSource("web:jump-restore", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val markdown = "Intro.\n\n" + (1..60).joinToString("\n\n") { "## Section $it\n\nParagraph $it." }
        val penultimate = MarkdownParser().parse(markdown).headings.let { it[it.size - 2] }
        val tag = "toc-${penultimate.blockIndex}"
        val restoration = StateRestorationTester(rule)
        restoration.setContent {
            MdReaderTheme { SourcesScreen(SourcesState(document = OpenDocument(source, markdown, 0L, true)),
                {}, {}, {}, {}, {}, {}) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("markdown-reader").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("markdown-reader").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        openMenu()
        rule.waitUntil(5000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("reader-drawer").performScrollToNode(hasTestTag(tag))
        rule.onNodeWithTag(tag).performClick()
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()

        restoration.emulateSavedInstanceStateRestore()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("markdown-reader").fetchSemanticsNodes().isNotEmpty() }
        openMenu()
        rule.waitUntil(5000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag(tag).assertIsSelected()
    }

    @Test
    fun `drawer keeps its scroll position across recreation instead of revealing the current section`() {
        val source = DocumentSource("web:restore", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val markdown = (1..40).joinToString("\n\n") { "## Section $it\n\nParagraph $it." }
        val restoration = StateRestorationTester(rule)
        restoration.setContent {
            MdReaderTheme { SourcesScreen(SourcesState(document = OpenDocument(source, markdown, 0L, true)),
                {}, {}, {}, {}, {}, {}) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("markdown-reader").fetchSemanticsNodes().isNotEmpty() }
        openMenu()
        rule.waitUntil(5000) { rule.onAllNodesWithText("Preparing Markdown…").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithTag("reader-drawer").performScrollToNode(hasTestTag("orientation-LANDSCAPE"))
        rule.onNodeWithTag("orientation-LANDSCAPE").assertIsDisplayed()

        restoration.emulateSavedInstanceStateRestore()
        rule.waitUntil(5000) {
            rule.onAllNodesWithTag("orientation-LANDSCAPE").fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodesWithText("Preparing Markdown…").fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithTag("orientation-LANDSCAPE").assertIsDisplayed()
        rule.onNodeWithTag("toc-0").assertDoesNotExist()
    }

    @Test
    fun `drawer rows share one leading inset and recents are list items naming their source`() {
        val source = DocumentSource("web:inset", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        val markdown = "# One\n\n## Two\n\nText."
        val recents = listOf(
            DocumentRecord("web:recent", "https://example.com/docs/recent.md", "https://example.com/docs/recent.md",
                "Web recent", "recent.md", 0L, null, null, 0L, 0L),
            DocumentRecord("local:recent", "content://provider/document/7", "content://provider/document/7",
                "Local recent", "local.md", 0L, null, null, 0L, 0L),
        )
        var opened = ""
        rule.setContent {
            MdReaderTheme { SourcesScreen(SourcesState(document = OpenDocument(source, markdown, 0L, true),
                recents = recents), { opened = it }, {}, {}, {}, {}, {}) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("markdown-reader").fetchSemanticsNodes().isNotEmpty() }
        openMenu()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("toc-0").fetchSemanticsNodes().isNotEmpty() }
        val drawer = rule.onNodeWithTag("reader-drawer")
        fun left(text: String) = rule.onAllNodesWithText(text, useUnmergedTree = true).onFirst()
            .also { drawer.performScrollToNode(hasText(text)) }.fetchSemanticsNode().boundsInRoot.left
        fun rowLeft(tag: String) = rule.onNodeWithTag(tag).also { drawer.performScrollToNode(hasTestTag(tag)) }
            .fetchSemanticsNode().boundsInRoot.left
        val inset = left("Contents")
        // Level-one Contents labels, section headers and the Go to fields start at the same inset.
        val label = rule.onNode(hasText("One") and hasAnyAncestor(hasTestTag("toc-0")), useUnmergedTree = true)
        assertEquals("One", inset, label.fetchSemanticsNode().boundsInRoot.left, 0.5f)
        listOf("Go to", "Theme", "Recently opened").forEach { assertEquals(it, inset, left(it), 0.5f) }
        drawer.performScrollToNode(hasTestTag("go-to-line"))
        assertEquals("go-to-line", inset,
            rule.onNodeWithTag("go-to-line", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left, 0.5f)
        // Rows (contents indicator, radio rows, list items) share one margin, so their contents line up too.
        val row = rowLeft("toc-0")
        assertEquals(row, rowLeft("orientation-SYSTEM"), 0.5f)
        drawer.performScrollToNode(hasText("Local recent"))
        rule.onNodeWithText("example.com", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("/docs/recent.md", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("On this device", useUnmergedTree = true).assertExists()
        val recent = rule.onNodeWithText("Web recent")
        assertEquals(row, recent.fetchSemanticsNode().boundsInRoot.left, 0.5f)
        recent.performClick()
        rule.runOnIdle { assertEquals("https://example.com/docs/recent.md", opened) }
    }

    @Test
    fun `recent web sources keep port, query and an http scheme, and local or malformed ones have none`() {
        assertEquals(RecentWebSource("github.com", "/o/r/README.md"),
            recentWebSource("https://github.com/o/r/README.md"))
        assertEquals(RecentWebSource("example.com:8443", "/doc.md?ref=v2"),
            recentWebSource("https://example.com:8443/doc.md?ref=v2"))
        assertEquals(RecentWebSource("example.com", "/doc.md", http = true),
            recentWebSource("http://example.com/doc.md"))
        // A right-to-left override in the query is escaped, so it cannot reorder the displayed path.
        assertEquals(RecentWebSource("example.com", "/doc.md?x=%E2%80%AEdm.exe"),
            recentWebSource("https://example.com/doc.md?x=\u202Edm.exe"))
        assertEquals(null, recentWebSource("content://provider/document/7"))
        assertEquals(null, recentWebSource("not a url"))
    }

    @Test
    @Config(qualifiers = "w411dp-h914dp-port")
    fun `go to buttons wrap below their fields at double font scale so labels stay on one line`() {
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
        openMenu()
        rule.waitUntil(5000) { rule.onAllNodesWithText("Preparing Markdown…").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithTag("reader-drawer").performScrollToNode(hasText("Go to line"))
        val field = rule.onNodeWithTag("go-to-line", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val button = rule.onNodeWithText("Go to line").fetchSemanticsNode().boundsInRoot
        assertTrue("Go to line at $button should sit below its field at $field", button.top >= field.bottom)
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
