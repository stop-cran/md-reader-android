package io.github.stopcran.mdreader.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.platform.testTag
import io.github.stopcran.mdreader.MdReaderTheme
import io.github.stopcran.mdreader.core.markdown.MarkdownLink
import io.github.stopcran.mdreader.core.markdown.MarkdownText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
class ReaderGesturesTest {
    @get:Rule
    val rule = createComposeRule()
    private val opened = mutableListOf<String>()
    private val copied = mutableListOf<String>()

    private fun showText() {
        rule.setContent {
            MdReaderTheme {
                ReaderText(
                    MarkdownText("link and ordinary selectable text", links = listOf(MarkdownLink(0, 4, "../next.md"))),
                    { opened += it }, { copied += it },
                    Modifier.fillMaxWidth().testTag("text"),
                )
            }
        }
    }

    private fun point(offset: Int): Offset {
        val results = mutableListOf<TextLayoutResult>()
        rule.onNodeWithTag("text").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single().getBoundingBox(offset).center
    }

    @Test
    fun `tap opens target exactly once`() {
        showText()
        val link = point(1)
        rule.onNodeWithTag("text").performTouchInput { down(link); up() }
        rule.runOnIdle {
            assertEquals(listOf("../next.md"), opened)
            assertEquals(emptyList<String>(), copied)
        }
    }

    @Test
    fun `long press copies instead of following`() {
        showText()
        val link = point(1)
        rule.onNodeWithTag("text").performTouchInput { down(link) }
        rule.mainClock.advanceTimeBy(800)
        rule.onNodeWithTag("text").performTouchInput { up() }
        rule.runOnIdle {
            assertEquals(emptyList<String>(), opened)
            assertEquals(listOf("../next.md"), copied)
        }
    }

    @Test
    fun `early drag starting on link does not open or copy`() {
        showText()
        val link = point(1)
        rule.onNodeWithTag("text").performTouchInput {
            down(link)
            moveTo(link + Offset(0f, 100f), delayMillis = 50)
            up()
        }
        rule.mainClock.advanceTimeBy(800)
        rule.runOnIdle {
            assertEquals(emptyList<String>(), opened)
            assertEquals(emptyList<String>(), copied)
        }
    }

    @Test
    fun `tap on the right half of a middle link glyph opens it`() {
        showText()
        val results = mutableListOf<TextLayoutResult>()
        rule.onNodeWithTag("text").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val box = results.single().getBoundingBox(1)
        rule.onNodeWithTag("text").performTouchInput { down(Offset(box.left + box.width * 0.75f, box.center.y)); up() }
        rule.runOnIdle { assertEquals(listOf("../next.md"), opened) }
    }

    @Test
    fun `both halves of every link glyph hit it in LTR and RTL runs, and blank line ends do not`() {
        var layout: TextLayoutResult? = null
        // Line 0: an LTR link, a Hebrew (RTL) link, plain text and a link ending the line; line 1 starts with a link.
        val text = "ab \u05D0\u05D1\u05D2 cd ef\ngh rest"
        val links = listOf(MarkdownLink(0, 2, "ltr"), MarkdownLink(3, 6, "rtl"), MarkdownLink(10, 12, "end"),
            MarkdownLink(13, 15, "next"))
        rule.setContent {
            MdReaderTheme {
                androidx.compose.material3.Text(text, Modifier.fillMaxWidth(), onTextLayout = { layout = it })
            }
        }
        rule.runOnIdle {
            val result = requireNotNull(layout)
            links.forEach { link ->
                (link.start until link.end).forEach { glyph ->
                    val box = result.getBoundingBox(glyph)
                    listOf(0.25f, 0.75f).forEach { fraction ->
                        val tap = Offset(box.left + box.width * fraction, box.center.y)
                        assertEquals("glyph $glyph at $fraction", link.target, linkAt(tap, result, links)?.target)
                    }
                }
            }
            // Spaces next to links are not part of them, on either half.
            listOf(2, 6).forEach { glyph ->
                val box = result.getBoundingBox(glyph)
                listOf(0.25f, 0.75f).forEach { fraction ->
                    assertNull("glyph $glyph at $fraction",
                        linkAt(Offset(box.left + box.width * fraction, box.center.y), result, links))
                }
            }
            // Just either side of the boundary between the lines, inside the glyphs that meet there.
            val end = result.getBoundingBox(11)
            assertEquals("end", linkAt(Offset(end.center.x, result.getLineBottom(0) - 0.5f), result, links)?.target)
            val next = result.getBoundingBox(13)
            assertEquals("next", linkAt(Offset(next.center.x, result.getLineTop(1) + 0.5f), result, links)?.target)
            // Blank space after the line-ending link is not part of it.
            assertNull(linkAt(Offset(result.size.width - 1f, end.center.y), result, links))
        }
    }

    @Test
    fun `both halves of line-final link glyphs hit across line breaks and at text end in LTR and RTL`() {
        val layouts = mutableMapOf<String, TextLayoutResult>()
        val fixtures = mapOf("LTR" to "ab \ncd ef", "RTL" to "\u05D0\u05D1 \n\u05D2\u05D3 \u05D4\u05D5")
        val links = listOf(MarkdownLink(0, 6, "spanning"), MarkdownLink(7, 9, "text-end"))
        rule.setContent {
            MdReaderTheme {
                Column {
                    fixtures.forEach { (direction, text) ->
                        androidx.compose.material3.Text(
                            text, Modifier.fillMaxWidth(), onTextLayout = { layouts[direction] = it },
                        )
                    }
                }
            }
        }
        rule.runOnIdle {
            fixtures.forEach { (direction, text) ->
                val result = requireNotNull(layouts[direction])
                assertEquals("$direction line count", 2, result.lineCount)
                assertEquals("$direction first line end includes newline", 4, result.getLineEnd(0))
                assertEquals("$direction final line ends at text end", text.length, result.getLineEnd(1))
                links.forEach { link ->
                    val firstLine = result.getLineForOffset(link.start)
                    val lastLine = result.getLineForOffset(link.end - 1)
                    assertEquals("$direction ${link.target} first line",
                        if (link.target == "spanning") 0 else 1, firstLine)
                    assertEquals("$direction ${link.target} last line", 1, lastLine)
                    (firstLine..lastLine).forEach { line ->
                        // The linked space before the newline pins the non-visible line end too.
                        val glyph = minOf(link.end, result.getLineEnd(line)) - 1
                        val lastGlyph = if (text[glyph] == '\n') glyph - 1 else glyph
                        val box = result.getBoundingBox(lastGlyph)
                        val label = "$direction ${link.target} line $line final glyph $lastGlyph"
                        assertTrue("$label has nonzero bounds", box.width > 0f && box.height > 0f)
                        listOf(0.25f, 0.75f).forEach { fraction ->
                            val tap = Offset(box.left + box.width * fraction, box.center.y)
                            assertEquals("$label at $fraction", link.target, linkAt(tap, result, links)?.target)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `hit testing does not treat trailing blank space as a link`() {
        var layout: TextLayoutResult? = null
        rule.setContent {
            MdReaderTheme {
                androidx.compose.material3.Text("link", Modifier.fillMaxWidth(), onTextLayout = { layout = it })
            }
        }
        rule.runOnIdle {
            val result = requireNotNull(layout)
            assertNull(linkAt(Offset(result.size.width - 1f, 1f), result, listOf(MarkdownLink(0, 4, "x"))))
        }
    }

    // API 28+ uses the platform Magnifier, whose PixelCopy fails under Robolectric.
    @Test
    @Config(sdk = [27])
    fun `ordinary text long press shows selection handles`() {
        showText()
        val ordinary = point(12)
        rule.onNodeWithTag("text").performTouchInput { down(ordinary) }
        rule.mainClock.advanceTimeBy(800)
        rule.onNodeWithTag("text").performTouchInput { up() }
        rule.runOnIdle { assertTrue(rule.onAllNodes(isPopup()).fetchSemanticsNodes().size >= 2) }
    }

    @Test
    fun `quick double tap on ordinary text does not select`() {
        showText()
        val ordinary = point(12)
        rule.onNodeWithTag("text").performTouchInput {
            down(ordinary); up()
            advanceEventTime(100)
            down(ordinary); up()
        }
        rule.runOnIdle { assertTrue(rule.onAllNodes(isPopup()).fetchSemanticsNodes().isEmpty()) }
    }
}
