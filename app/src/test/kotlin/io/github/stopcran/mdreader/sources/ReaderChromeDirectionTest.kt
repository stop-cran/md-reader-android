package io.github.stopcran.mdreader.sources

import android.graphics.Rect
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import io.github.stopcran.mdreader.MdReaderTheme
import io.github.stopcran.mdreader.ReaderSettings
import io.github.stopcran.mdreader.core.DocumentSource
import io.github.stopcran.mdreader.data.OpenDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReaderChromeDirectionTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `LTR handle drawer and exclusion use the physical left edge`() = checkDirection(LayoutDirection.Ltr)

    @Test
    fun `RTL handle drawer and exclusion use the physical left edge`() = checkDirection(LayoutDirection.Rtl)

    private fun checkDirection(direction: LayoutDirection) {
        var host: View? = null
        var readerDirection: LayoutDirection? = null
        val source = DocumentSource("web:chrome", "https://example.com/doc.md",
            "https://example.com/doc.md", null, "doc.md")
        rule.setContent {
            host = LocalView.current
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                MdReaderTheme {
                    ReaderChrome(
                        SourcesState(document = OpenDocument(source, "# Title", 0L, true)),
                        rememberLazyListState(), ReaderSettings(), {}, {}, {}, {}, {},
                    ) {
                        readerDirection = LocalLayoutDirection.current
                        Box(Modifier.fillMaxSize().testTag("reader-viewport"))
                    }
                }
            }
        }
        val viewport = rule.onNodeWithTag("reader-viewport").fetchSemanticsNode().boundsInRoot
        val handle = rule.onNodeWithTag("reader-menu-handle").fetchSemanticsNode().boundsInRoot
        val density = rule.density.density
        assertEquals(viewport.left, handle.left, 0.5f)
        assertEquals(viewport.center.y, handle.center.y, 0.5f)
        assertEquals(48f * density, handle.width, 0.5f)
        assertEquals(96f * density, handle.height, 0.5f)
        assertMarkerOnPhysicalLeft(handle, density)
        rule.runOnIdle {
            assertEquals(direction, readerDirection)
            assertEquals(listOf(Rect(handle.left.roundToInt(), handle.top.roundToInt(),
                handle.right.roundToInt(), handle.bottom.roundToInt())), host!!.systemGestureExclusionRects)
        }

        // Neither the opposite edge nor the left edge outside the bounded handle opens the menu.
        rule.onNodeWithTag("reader-viewport").performTouchInput {
            swipe(Offset(width - 2f, centerY), Offset(width - 120f, centerY))
            swipe(Offset(2f, 2f), Offset(120f, 2f))
            swipe(Offset(2f, handle.bottom - viewport.top + 16f * density),
                Offset(120f, handle.bottom - viewport.top + 16f * density))
        }
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
        rule.onNodeWithTag("reader-menu-handle").performTouchInput {
            swipe(Offset(2f, centerY), Offset(width + 120f, centerY))
        }
        rule.onNodeWithContentDescription("Close menu").assertIsDisplayed()
        val sheet = rule.onNodeWithTag("reader-drawer-sheet").fetchSemanticsNode().boundsInRoot
        assertEquals(viewport.left, sheet.left, 0.5f)
        assertTrue(sheet.right < viewport.right)
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText("Contents").performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
            it(layouts)
        }
        assertEquals(direction, layouts.single().layoutInput.layoutDirection)
        // Material's closing swipe must also use the physical-left policy.
        rule.onNodeWithTag("reader-drawer-sheet").performTouchInput {
            swipe(Offset(width - 16f, centerY), Offset(2f, centerY))
        }
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
        rule.onNodeWithTag("reader-menu-handle").performSemanticsAction(SemanticsActions.OnClick) { it() }
        rule.onNodeWithContentDescription("Close menu").performClick()
        rule.onNodeWithContentDescription("Close menu").assertDoesNotExist()
    }

    private fun assertMarkerOnPhysicalLeft(handle: ComposeRect, density: Float) {
        val marker = rule.onNodeWithTag("reader-menu-marker", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertEquals(2f * density, marker.left - handle.left, 0.5f)
        assertEquals(4f * density, marker.width, 0.5f)
        assertEquals(48f * density, marker.height, 0.5f)
        assertEquals(handle.center.y, marker.center.y, 0.5f)
    }
}
