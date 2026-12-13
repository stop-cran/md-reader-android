package io.github.stopcran.mdreader

import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.ViewModelProvider
import io.github.stopcran.mdreader.sources.SourcesViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
class MainActivityLinkCopyTest {
    // Opening a document persists a navigation stack that would restore in the next MainActivity test.
    @get:Rule(order = 0)
    val storage = ResetAppStorage()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `reader copy action uses the source model's resolved link text`() {
        val activity = composeRule.activity
        val uri = Uri.parse("content://wiring-provider/links.md")
        Shadows.shadowOf(activity.contentResolver).registerInputStream(uri, "[link](//example.com/a)".byteInputStream())
        composeRule.runOnIdle {
            ViewModelProvider(activity)[SourcesViewModel::class.java].accept(Intent(Intent.ACTION_VIEW, uri))
        }
        composeRule.waitUntil(10_000) { composeRule.onAllNodesWithText("link").fetchSemanticsNodes().isNotEmpty() }
        val actions = composeRule.onNodeWithText("link").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        val copy = actions.single { it.label.startsWith("Copy link") }
        // `//host` resolves to HTTPS in :core, so the raw target differs from what the source model copies.
        assertEquals(activity.getString(R.string.copy_link, "https://example.com/a"), copy.label)
        composeRule.runOnIdle {
            assertTrue(copy.action())
            val clipboard = activity.getSystemService(ClipboardManager::class.java)
            assertEquals("https://example.com/a", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
        }
    }
}
