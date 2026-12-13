package io.github.stopcran.mdreader

import android.app.Application
import android.content.pm.ActivityInfo
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowSharedPreferences

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReaderSettingsTest {
    @Test
    fun `theme, paragraph alignment and orientation survive a new settings owner`() {
        val application = RuntimeEnvironment.getApplication()
        application.getSharedPreferences("reader-settings", Application.MODE_PRIVATE).edit().clear().commit()
        val first = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        val model = ViewModelProvider(first, ViewModelProvider.AndroidViewModelFactory(application))
            .get(ReaderSettingsViewModel::class.java)
        await { model.settings.value == ReaderSettings() }
        model.theme(ReaderTheme.DARK)
        model.justify(false)
        model.orientation(ReaderOrientation.LANDSCAPE)
        val saved = ReaderSettings(ReaderTheme.DARK, false, ReaderOrientation.LANDSCAPE)
        await { model.settings.value == saved }
        first.viewModelStore.clear()
        val second = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        val restored = ViewModelProvider(second, ViewModelProvider.AndroidViewModelFactory(application))
            .get(ReaderSettingsViewModel::class.java)
        await { restored.settings.value == saved }
        assertEquals(saved, restored.settings.value)
        second.viewModelStore.clear()
    }

    @Test
    fun `saved settings are available when the owner is created, without waiting`() {
        val application = RuntimeEnvironment.getApplication()
        application.getSharedPreferences("reader-settings", Application.MODE_PRIVATE).edit()
            .clear().putString("theme", ReaderTheme.DARK.name).putBoolean("justify", false).commit()
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        val model = ViewModelProvider(owner, ViewModelProvider.AndroidViewModelFactory(application))
            .get(ReaderSettingsViewModel::class.java)
        assertEquals(ReaderSettings(ReaderTheme.DARK, false), model.settings.value)
        owner.viewModelStore.clear()
    }

    @Test
    fun `unknown or wrongly typed preferences fall back to defaults`() {
        val application = RuntimeEnvironment.getApplication()
        val preferences = application.getSharedPreferences("reader-settings", Application.MODE_PRIVATE)
        preferences.edit().clear().putString("theme", "SEPIA").commit()
        assertEquals(ReaderSettings(), load(application))
        preferences.edit().clear().putString("orientation", "REVERSE_PORTRAIT").commit()
        assertEquals(ReaderSettings(), load(application))
        preferences.edit().clear().putInt("theme", 2).putString("justify", "no").putInt("orientation", 1).commit()
        assertEquals(ReaderSettings(), load(application))
        preferences.edit().clear().commit()
    }

    @Test
    @Config(shadows = [FailedPreferencesCommit::class])
    fun `failed commits report an error without publishing either setting`() {
        val application = RuntimeEnvironment.getApplication()
        application.getSharedPreferences("reader-settings", Application.MODE_PRIVATE).edit()
            .clear().putString("theme", ReaderTheme.DARK.name).putBoolean("justify", false).apply()
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        val model = ViewModelProvider(owner, ViewModelProvider.AndroidViewModelFactory(application))
            .get(ReaderSettingsViewModel::class.java)
        val saved = ReaderSettings(ReaderTheme.DARK, false)
        try {
            assertEquals(saved, model.settings.value)
            model.theme(ReaderTheme.LIGHT)
            await { model.error.value != null }
            assertEquals(application.getString(R.string.settings_failed), model.error.value?.message)
            assertEquals(saved, model.settings.value)
            model.errorShown()
            model.justify(true)
            await { model.error.value != null }
            assertEquals(application.getString(R.string.settings_failed), model.error.value?.message)
            assertEquals(saved, model.settings.value)
            model.errorShown()
            model.orientation(ReaderOrientation.PORTRAIT)
            await { model.error.value != null }
            assertEquals(saved, model.settings.value)
        } finally {
            owner.viewModelStore.clear()
            // commit() is shadowed to fail here; apply() still clears the file for later tests.
            application.getSharedPreferences("reader-settings", Application.MODE_PRIVATE).edit().clear().apply()
        }
    }

    private fun load(application: Application): ReaderSettings {
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        val model = ViewModelProvider(owner, ViewModelProvider.AndroidViewModelFactory(application))
            .get(ReaderSettingsViewModel::class.java)
        val settings = model.settings.value
        owner.viewModelStore.clear()
        return settings
    }

    @Implements(className = "android.app.SharedPreferencesImpl\$EditorImpl", isInAndroidSdk = false)
    class FailedPreferencesCommit : ShadowSharedPreferences.ShadowSharedPreferencesEditorImpl() {
        @Implementation
        override fun commit(): Boolean = false
    }

    @Test
    fun `orientation choices map to the activity's requested orientation`() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ReaderOrientation.SYSTEM.requestedOrientation())
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, ReaderOrientation.PORTRAIT.requestedOrientation())
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            ReaderOrientation.LANDSCAPE.requestedOrientation(),
        )
    }

    @Test
    fun `only a tappable navigation bar on any side counts as button navigation`() {
        assertEquals(false, usesButtonNavigation(left = 0, right = 0, bottom = 0))
        assertEquals(true, usesButtonNavigation(left = 0, right = 0, bottom = 126))
        assertEquals(true, usesButtonNavigation(left = 0, right = 126, bottom = 0))
        assertEquals(true, usesButtonNavigation(left = 126, right = 0, bottom = 0))
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 5_000_000_000L
        while (!condition() && System.nanoTime() < deadline) Thread.sleep(10)
        check(condition()) { "Settings update timed out" }
    }
}
