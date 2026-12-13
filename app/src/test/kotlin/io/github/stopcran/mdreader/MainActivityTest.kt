package io.github.stopcran.mdreader

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.lifecycle.ViewModelProvider
import io.github.stopcran.mdreader.ReaderSettingsTest.FailedPreferencesCommit
import io.github.stopcran.mdreader.sources.SourcesViewModel
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainActivityTest {
    @get:Rule(order = 0)
    val storage = ResetAppStorage()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `launcher displays source entry controls`() {
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.app_name)).assertIsDisplayed()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.document_url)).assertIsDisplayed()
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.pick_document)).assertIsDisplayed()
    }

    @Test
    @Config(shadows = [FailedPreferencesCommit::class])
    fun `failed settings commit reaches source operation details without publishing the value`() {
        val activity = composeRule.activity
        val application = activity.application as MdReaderApplication
        val executor = Executors.newSingleThreadExecutor()
        val source = try {
            executor.submit<String> {
                application.documents.importLocal("content://tests/settings.md", "settings.md",
                    "# Settings failure".toByteArray(), "text/markdown").source.sourceUrl
            }.get(10, TimeUnit.SECONDS)
        } finally {
            executor.shutdown()
        }
        val sources = ViewModelProvider(activity)[SourcesViewModel::class.java]
        val settings = ViewModelProvider(activity)[ReaderSettingsViewModel::class.java]
        val previous = settings.settings.value
        composeRule.runOnUiThread { sources.open(source) }
        composeRule.waitUntil(5000) { sources.state.value.document != null && !sources.state.value.loading }
        composeRule.onNodeWithTag("reader-menu-handle").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("reader-drawer").performScrollToNode(hasText("Dark"))
        composeRule.onNodeWithText("Dark").performScrollTo().performClick()
        val message = activity.getString(R.string.settings_failed)
        try {
            composeRule.waitUntil(5000) { sources.state.value.error == message && settings.error.value == null }
        } catch (timeout: ComposeTimeoutException) {
            throw AssertionError("sources.error=${sources.state.value.error}, settings.error=" +
                "${settings.error.value}, settings=${settings.settings.value}, previous=$previous", timeout)
        }
        composeRule.runOnIdle { assertEquals(previous, settings.settings.value) }
        composeRule.onNodeWithTag("reader-drawer").performScrollToIndex(0)
        composeRule.onNodeWithText("Close menu").performClick()
        composeRule.onNodeWithText("Open Sources for operation details.").performClick()
        composeRule.onNodeWithText(message, substring = true).assertIsDisplayed()
    }

}
