package io.github.stopcran.mdreader

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.ViewModelProvider
import io.github.stopcran.mdreader.ReaderSettingsTest.FailedPreferencesCommit
import io.github.stopcran.mdreader.sources.SourcesViewModel
import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35], shadows = [FailedPreferencesCommit::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainActivitySettingsTest {
    @get:Rule(order = 0)
    val storage = ResetAppStorage()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `failed settings commit reaches source operation details without publishing the value`() {
        val activity = composeRule.activity
        val sources = ViewModelProvider(activity)[SourcesViewModel::class.java]
        val settings = ViewModelProvider(activity)[ReaderSettingsViewModel::class.java]
        val previous = settings.settings.value
        // A local document opens through the Activity's own entry path, as from a file manager.
        val uri = Uri.parse("content://tests/settings.md")
        Shadows.shadowOf(activity.contentResolver).registerInputStreamSupplier(uri) {
            ByteArrayInputStream("# Settings failure".toByteArray())
        }
        composeRule.runOnUiThread { sources.accept(Intent(Intent.ACTION_VIEW, uri)) }
        pumpMainUntil({ "Document did not open: ${sources.state.value.copy(document = null)}" }) {
            sources.state.value.document != null && !sources.state.value.loading
        }
        composeRule.onNodeWithTag("reader-menu-handle").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onNodeWithTag("reader-drawer").performScrollToNode(hasText("Dark"))
        composeRule.onNodeWithText("Dark").performScrollTo().performClick()
        val message = activity.getString(R.string.settings_failed)
        // The failure is published from the ViewModel's IO writer; MainActivity forwards it from a LaunchedEffect,
        // which needs compose frames rather than only the main looper.
        pumpMainUntil({ "settings.error=${settings.error.value}, settings=${settings.settings.value}" }) {
            settings.error.value != null || sources.state.value.error == message
        }
        composeRule.waitUntil(5000) { sources.state.value.error == message && settings.error.value == null }
        composeRule.runOnIdle { assertEquals(previous, settings.settings.value) }
        composeRule.onNodeWithTag("reader-drawer").performScrollToIndex(0)
        composeRule.onNodeWithContentDescription("Close menu").performClick()
        composeRule.onNodeWithContentDescription("Open Sources for operation details.").performClick()
        composeRule.onNodeWithText(message, substring = true).assertIsDisplayed()
    }
}
