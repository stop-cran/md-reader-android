package io.github.stopcran.mdreader

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.stopcran.mdreader.core.reading.NavigationSession
import io.github.stopcran.mdreader.core.reading.Visit
import io.github.stopcran.mdreader.sources.SourcesViewModel
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainActivityRestoreTest {
    private val executor = Executors.newSingleThreadExecutor()
    private val release = CountDownLatch(1)
    private lateinit var held: Future<*>

    @get:Rule(order = 0)
    val storage = ResetAppStorage()

    @get:Rule(order = 1)
    val pendingRestore = object : ExternalResource() {
        override fun before() {
            val application = RuntimeEnvironment.getApplication() as MdReaderApplication
            val ready = CountDownLatch(1)
            held = executor.submit {
                val document = application.documents.importLocal(
                    "content://tests/restore.md", "restore.md", "# Restored document".toByteArray(), "text/markdown",
                )
                val visit = Visit.opened("saved-visit", document.source.sourceUrl, document.source.identity, null, null)
                application.readingState.saveSession(NavigationSession().open(visit))
                // Hold the real startup read across Activity creation and Back, without replacing the UI wiring.
                synchronized(application.readingState) {
                    ready.countDown()
                    check(release.await(30, TimeUnit.SECONDS)) { "Restore fixture was not released" }
                }
            }
            check(ready.await(10, TimeUnit.SECONDS)) { "Restore fixture was not ready" }
        }

        override fun after() {
            release.countDown()
            try {
                held.get(10, TimeUnit.SECONDS)
            } finally {
                executor.shutdown()
            }
        }
    }

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `Back during startup restore keeps the Activity alive on home`() {
        val activity = composeRule.activity
        val sources = ViewModelProvider(activity)[SourcesViewModel::class.java]
        composeRule.runOnIdle {
            assertTrue("Restore must still be loading", sources.state.value.loading)
            assertTrue(activity.onBackPressedDispatcher.hasEnabledCallbacks())
            activity.onBackPressedDispatcher.onBackPressed()
        }
        release.countDown()
        held.get(10, TimeUnit.SECONDS)
        val job = sources.viewModelScope.coroutineContext[Job]!!
        try {
            composeRule.waitUntil(5000) { job.children.none { !it.isCompleted } }
        } catch (timeout: ComposeTimeoutException) {
            throw AssertionError("Unfinished: ${job.children.filter { !it.isCompleted }.toList()}, " +
                "loading=${sources.state.value.loading}, error=${sources.state.value.error}", timeout)
        }
        composeRule.runOnIdle {
            assertFalse(activity.isFinishing)
            assertFalse(activity.isDestroyed)
            assertFalse(sources.state.value.loading)
            assertNull(sources.state.value.document)
            assertTrue(sources.state.value.session.isClosed)
        }
        composeRule.onNodeWithText(activity.getString(R.string.app_name)).assertIsDisplayed()
        composeRule.onNodeWithText("Restored document").assertDoesNotExist()
        val application = activity.application as MdReaderApplication
        val saved = executor.submit<List<String>> {
            application.readingState.session().visits.map { it.id }
        }.get(10, TimeUnit.SECONDS)
        assertEquals("Cancelled startup must not erase the saved stack", listOf("saved-visit"), saved)
    }
}
