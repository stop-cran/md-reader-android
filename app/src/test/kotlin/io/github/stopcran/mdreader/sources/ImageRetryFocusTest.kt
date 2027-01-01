package io.github.stopcran.mdreader.sources

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import io.github.stopcran.mdreader.MdReaderTheme
import io.github.stopcran.mdreader.R
import io.github.stopcran.mdreader.core.DocumentSource
import io.github.stopcran.mdreader.data.HttpTransport
import io.github.stopcran.mdreader.data.ImageStore
import io.github.stopcran.mdreader.data.OpenDocument
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w480dp-h720dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageRetryFocusTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun `retry keeps accessibility focus on the same status control`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(requireNotNull(context.getSystemService(AccessibilityManager::class.java))).apply {
            setEnabled(true)
            setTouchExplorationEnabled(true)
            setEnabledAccessibilityServiceList(listOf(AccessibilityServiceInfo().apply {
                feedbackType = AccessibilityServiceInfo.FEEDBACK_SPOKEN
                flags = AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE
            }))
        }
        val base = "https://example.com/doc.md"
        val document = OpenDocument(
            DocumentSource(base, base, base, null, "doc"), "![image](file:///image.png)", 0, true,
        )
        val store = ImageStore(temporary.newFolder(), HttpTransport { _, _ -> error("Unexpected request") },
            syncDirectory = {})
        val fixture = RetryFixture(document)
        rule.setContent {
            val scope = rememberCoroutineScope()
            val loader = remember { DocumentImages(scope, { store }, fixture::update) }
            LaunchedEffect(loader) { loader.open(document) }
            MdReaderTheme {
                SourcesScreen(fixture.state, {}, {}, {}, {}, {}, {}, onRetryImages = { fixture.retry(loader) })
            }
        }

        val retryLabel = context.getString(R.string.images_retry)
        rule.onNodeWithContentDescription("Open Sources for operation details.").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText(retryLabel).fetchSemanticsNodes().isNotEmpty() }
        val retry = rule.onNodeWithText(retryLabel).performScrollTo().assertIsDisplayed()
        val node = retry.fetchSemanticsNode()
        val provider = requireNotNull((node.root as ViewRootForTest).view.accessibilityNodeProvider)
        rule.runOnIdle {
            assertTrue(provider.performAction(node.id, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null))
            assertTrue(provider.createAccessibilityNodeInfo(node.id)?.isAccessibilityFocused == true)
        }

        retry.performClick()
        val loading = rule.onNodeWithText(context.getString(R.string.images_loading)).assertIsDisplayed()
        assertEquals("Retry must not replace the accessibility node", node.id, loading.fetchSemanticsNode().id)
        rule.runOnIdle { assertTrue(provider.createAccessibilityNodeInfo(node.id)?.isAccessibilityFocused == true) }

        rule.waitUntil(5_000) { fixture.held.get()?.loading == false }
        rule.runOnIdle { fixture.showCompletion() }
        assertEquals(node.id, retry.fetchSemanticsNode().id)
        rule.runOnIdle { assertTrue(provider.createAccessibilityNodeInfo(node.id)?.isAccessibilityFocused == true) }
    }
}

private class RetryFixture(private val document: OpenDocument) {
    var state by mutableStateOf(SourcesState(document = document, error = "Document refresh failed"))
        private set
    val held = AtomicReference<ImagesState?>()
    private var retryStarted = false
    private var holdUpdates = false

    fun retry(loader: DocumentImages) {
        retryStarted = true
        loader.open(document, refresh = true)
    }

    fun update(images: ImagesState) {
        // Let Compose render the first retry emission even if the loader finishes before the next frame.
        if (holdUpdates) {
            held.set(images)
        } else {
            state = state.copy(images = images)
            holdUpdates = retryStarted
        }
    }

    fun showCompletion() {
        state = state.copy(images = requireNotNull(held.get()))
    }
}
