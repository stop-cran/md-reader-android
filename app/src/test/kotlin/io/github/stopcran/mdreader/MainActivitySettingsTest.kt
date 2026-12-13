package io.github.stopcran.mdreader

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.ViewModelProvider
import io.github.stopcran.mdreader.ReaderSettingsTest.FailedPreferencesCommit
import io.github.stopcran.mdreader.core.reading.NavigationSession
import io.github.stopcran.mdreader.core.reading.Visit
import io.github.stopcran.mdreader.sources.SourcesViewModel
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35], shadows = [FailedPreferencesCommit::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainActivitySettingsTest {
    @get:Rule(order = 0)
    val storage = ResetAppStorage()

    /** A local document can only be reopened from storage, so the Activity restores it at start-up. */
    @get:Rule(order = 1)
    val savedDocument = object : ExternalResource() {
        override fun before() {
            val application = RuntimeEnvironment.getApplication() as MdReaderApplication
            val executor = Executors.newSingleThreadExecutor()
            try {
                executor.submit {
                    val document = application.documents.importLocal("content://tests/settings.md", "settings.md",
                        "# Settings failure".toByteArray(), "text/markdown")
                    val visit = Visit.opened("settings-visit", document.source.sourceUrl,
                        document.source.identity, null, null)
                    application.readingState.saveSession(NavigationSession().open(visit))
                }.get(10, TimeUnit.SECONDS)
            } finally {
                executor.shutdown()
            }
        }
    }

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `failed settings commit reaches source operation details without publishing the value`() {
        val activity = composeRule.activity
        val sources = ViewModelProvider(activity)[SourcesViewModel::class.java]
        val settings = ViewModelProvider(activity)[ReaderSettingsViewModel::class.java]
        val previous = settings.settings.value
        pumpMainUntil({ "Document did not open: ${sources.state.value.copy(document = null)}" }) {
            sources.state.value.document != null && !sources.state.value.loading
        }
        composeRule.onNodeWithTag("reader-menu-handle").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("reader-drawer").performScrollToNode(hasText("Dark"))
        composeRule.onNodeWithText("Dark").performScrollTo().performClick()
        val message = activity.getString(R.string.settings_failed)
        pumpMainUntil({
            "sources.error=${sources.state.value.error}, settings.error=${settings.error.value}, " +
                "settings=${settings.settings.value}, previous=$previous"
        }) { sources.state.value.error == message && settings.error.value == null }
        composeRule.runOnIdle { assertEquals(previous, settings.settings.value) }
        composeRule.onNodeWithTag("reader-drawer").performScrollToIndex(0)
        composeRule.onNodeWithText("Close menu").performClick()
        composeRule.onNodeWithText("Open Sources for operation details.").performClick()
        composeRule.onNodeWithText(message, substring = true).assertIsDisplayed()
    }
}
