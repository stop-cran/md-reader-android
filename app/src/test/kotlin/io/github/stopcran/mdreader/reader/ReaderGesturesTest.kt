package io.github.stopcran.mdreader.reader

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
