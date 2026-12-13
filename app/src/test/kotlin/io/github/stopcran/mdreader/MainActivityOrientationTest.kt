package io.github.stopcran.mdreader

import android.app.Application
import android.content.Context
import android.content.pm.ActivityInfo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import io.github.stopcran.mdreader.sources.SourcesViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MainActivityOrientationTest {
    @get:Rule
    val storage = ResetAppStorage()

    @Test
    fun `saved orientation is requested when the activity is created`() {
        RuntimeEnvironment.getApplication().getSharedPreferences("reader-settings", Context.MODE_PRIVATE).edit()
            .putString("orientation", ReaderOrientation.LANDSCAPE.name).commit()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity {
                assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, it.requestedOrientation)
            }
        }
    }

    @Test
    fun `view models get this activity's application, not the one a process-wide factory kept`() {
        // Robolectric gives each test a new Application in the same JVM; this factory singleton outlives them.
        val singleton = ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance")
            .apply { isAccessible = true }
        val previous = singleton.get(null)
        singleton.set(null, ViewModelProvider.AndroidViewModelFactory(Application()))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity {
                    val provider = ViewModelProvider(it)
                    assertSame(it.application, provider[ReaderSettingsViewModel::class.java].getApplication())
                    assertSame(it.application, provider[SourcesViewModel::class.java].getApplication())
                }
            }
        } finally {
            singleton.set(null, previous)
        }
    }

    @Test
    fun `changing the setting updates the requested orientation, which survives recreation`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var activity: MainActivity
            scenario.onActivity { activity = it }
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, activity.requestedOrientation)
            val settings = ViewModelProvider(activity)[ReaderSettingsViewModel::class.java]
            settings.orientation(ReaderOrientation.PORTRAIT)
            pumpMainUntil({ "requestedOrientation=${activity.requestedOrientation}" }) {
                activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
            scenario.recreate()
            scenario.onActivity {
                assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, it.requestedOrientation)
                activity = it
            }
            ViewModelProvider(activity)[ReaderSettingsViewModel::class.java].orientation(ReaderOrientation.SYSTEM)
            pumpMainUntil({ "requestedOrientation=${activity.requestedOrientation}" }) {
                activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
}
