package io.github.stopcran.mdreader

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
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

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 5_000_000_000L
        while (!condition() && System.nanoTime() < deadline) Thread.sleep(10)
        check(condition()) { "Settings update timed out" }
    }
}
