package io.github.stopcran.mdreader

import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.lifecycle.ViewModelProvider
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

/** The navigation stack and Back-restored positions survive the recreation a forced orientation causes (#76). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainActivityOrientationRecreationTest {
    @get:Rule(order = 0)
    val storage = ResetAppStorage()

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `forcing an orientation keeps the visit stack and Back restores the previous visit's position`() {
        val activity = composeRule.activity
        val sources = ViewModelProvider(activity)[SourcesViewModel::class.java]
        val uri = Uri.parse("content://tests/orientation-stack.md")
        val markdown = (1..60).joinToString("\n\n") { "Paragraph $it." } + "\n\n## Target\n\nTarget text."
        Shadows.shadowOf(activity.contentResolver).registerInputStreamSupplier(uri) {
            ByteArrayInputStream(markdown.toByteArray())
        }
        composeRule.runOnUiThread { sources.accept(Intent(Intent.ACTION_VIEW, uri)) }
        pumpMainUntil({ "Document did not open: ${sources.state.value.copy(document = null)}" }) {
            sources.state.value.document != null && !sources.state.value.loading
        }
        composeRule.waitUntil(5000) {
            composeRule.onAllNodesWithTag("markdown-reader").fetchSemanticsNodes().isNotEmpty()
        }
        val first = requireNotNull(sources.state.value.session.current).id
        composeRule.onNodeWithTag("markdown-reader").performScrollToIndex(20)
        composeRule.runOnIdle { sources.flushPosition() }
        val saved = requireNotNull(sources.state.value.session.current?.position) { "No position was recorded" }
        assertEquals("Scrolled position is paragraph 21", 41, saved.sourceLine)

        composeRule.runOnUiThread { sources.followAnchor("target") }
        pumpMainUntil({ "Anchor visit not shown: ${sources.state.value.session}" }) {
            sources.state.value.session.visits.size == 2 && !sources.state.value.loading
        }
        val stack = sources.state.value.session.visits.map { it.id }

        ViewModelProvider(activity)[ReaderSettingsViewModel::class.java].orientation(ReaderOrientation.PORTRAIT)
        pumpMainUntil({ "requestedOrientation=${activity.requestedOrientation}" }) {
            activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
        // Robolectric does not rotate on a requested orientation; recreate as the platform would.
        composeRule.activityRule.scenario.recreate()

        lateinit var recreated: MainActivity
        composeRule.activityRule.scenario.onActivity { recreated = it }
        val restored = ViewModelProvider(recreated)[SourcesViewModel::class.java]
        composeRule.runOnIdle {
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, recreated.requestedOrientation)
            assertEquals(stack, restored.state.value.session.visits.map { it.id })
            assertEquals(stack.last(), restored.state.value.session.current?.id)
            recreated.onBackPressedDispatcher.onBackPressed()
        }
        pumpMainUntil({ "Back did not restore the first visit: ${restored.state.value.session}" }) {
            restored.state.value.session.current?.id == first && !restored.state.value.loading
        }
        composeRule.runOnIdle {
            assertEquals(listOf(first), restored.state.value.session.visits.map { it.id })
            assertEquals(saved, restored.state.value.initialPosition)
            restored.flushPosition()
            assertEquals(saved.sourceLine, restored.state.value.session.current?.position?.sourceLine)
        }
    }
}
