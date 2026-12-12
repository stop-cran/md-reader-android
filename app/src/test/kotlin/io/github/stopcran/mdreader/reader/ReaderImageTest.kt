package io.github.stopcran.mdreader.reader

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import io.github.stopcran.mdreader.MdReaderTheme
import io.github.stopcran.mdreader.core.markdown.MarkdownImage
import io.github.stopcran.mdreader.core.markdown.MarkdownText
import io.github.stopcran.mdreader.data.StoredImage
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReaderImageTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun `image loading replaces alt fallback without changing text geometry`() {
        val saved = mutableStateOf<StoredImage?>(null)
        val content = MarkdownText("Before \uFFFC after", images = listOf(MarkdownImage(7, "diagram", "a.png")))
        rule.setContent {
            MdReaderTheme {
                CompositionLocalProvider(LocalReaderImage provides { StoredReaderImage(it, saved.value) }) {
                    ReaderText(content, {}, {}, Modifier.testTag("image-text"))
                }
            }
        }
        rule.onNodeWithText("Image: diagram", useUnmergedTree = true).assertIsDisplayed()
        val before = rule.onNodeWithTag("image-text").fetchSemanticsNode().boundsInRoot
        val file = temporary.newFile()
        val bitmap = Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888)
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        rule.runOnIdle { saved.value = StoredImage(file, file.length()) }
        rule.waitUntil(5000) {
            rule.onAllNodesWithContentDescription("diagram", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithContentDescription("diagram", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(before, rule.onNodeWithTag("image-text").fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun `repeated occurrences of one stored image share a single decoded bitmap`() = runBlocking {
        val file = temporary.newFile()
        val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val saved = StoredImage(file, file.length())
        val decoded = (1..64).map { async(Dispatchers.Default) { DecodedImages.load(saved) } }.awaitAll()
        assertNotNull(decoded.first())
        assertEquals(1, decoded.map { System.identityHashCode(it) }.toSet().size)
    }

    @Test
    fun `corrupt stored image retains visible alt fallback`() {
        val file = temporary.newFile().apply { writeText("broken") }
        rule.setContent {
            MdReaderTheme {
                StoredReaderImage(MarkdownImage(0, "missing diagram", "a.png"), StoredImage(file, file.length()))
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Image: missing diagram").assertIsDisplayed()
    }
}
