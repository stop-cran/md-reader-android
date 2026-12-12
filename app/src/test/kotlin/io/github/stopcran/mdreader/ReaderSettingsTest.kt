package io.github.stopcran.mdreader

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReaderSettingsTest {
    @Test
    fun `theme and paragraph alignment survive a new settings owner`() {
        val application = RuntimeEnvironment.getApplication()
        application.getSharedPreferences("reader-settings", Application.MODE_PRIVATE).edit().clear().commit()
        val first = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        val model = ViewModelProvider(first, ViewModelProvider.AndroidViewModelFactory(application))
            .get(ReaderSettingsViewModel::class.java)
        await { model.settings.value == ReaderSettings() }
        model.theme(ReaderTheme.DARK)
        model.justify(false)
        await { model.settings.value == ReaderSettings(ReaderTheme.DARK, false) }
        first.viewModelStore.clear()
        val second = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        val restored = ViewModelProvider(second, ViewModelProvider.AndroidViewModelFactory(application))
            .get(ReaderSettingsViewModel::class.java)
        await { restored.settings.value == ReaderSettings(ReaderTheme.DARK, false) }
        assertEquals(ReaderSettings(ReaderTheme.DARK, false), restored.settings.value)
        second.viewModelStore.clear()
    }

    @Test
    fun `first published settings are the saved ones, never the defaults first`() {
        val application = RuntimeEnvironment.getApplication()
        application.getSharedPreferences("reader-settings", Application.MODE_PRIVATE).edit()
            .clear().putString("theme", ReaderTheme.DARK.name).putBoolean("justify", false).commit()
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        val model = ViewModelProvider(owner, ViewModelProvider.AndroidViewModelFactory(application))
            .get(ReaderSettingsViewModel::class.java)
        val first = runBlocking { withTimeout(5_000) { model.settings.first { it != null } } }
        assertEquals(ReaderSettings(ReaderTheme.DARK, false), first)
        owner.viewModelStore.clear()
    }

    @Test
    fun `unknown or wrongly typed preferences fall back to defaults`() {
        val application = RuntimeEnvironment.getApplication()
        val preferences = application.getSharedPreferences("reader-settings", Application.MODE_PRIVATE)
        preferences.edit().clear().putString("theme", "SEPIA").commit()
        assertEquals(ReaderSettings(), load(application))
        preferences.edit().clear().putInt("theme", 2).putString("justify", "no").commit()
        assertEquals(ReaderSettings(), load(application))
        preferences.edit().clear().commit()
    }

    private fun load(application: Application): ReaderSettings? {
        val owner = object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
        val model = ViewModelProvider(owner, ViewModelProvider.AndroidViewModelFactory(application))
            .get(ReaderSettingsViewModel::class.java)
        val settings = runBlocking { withTimeout(5_000) { model.settings.first { it != null } } }
        owner.viewModelStore.clear()
        return settings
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
