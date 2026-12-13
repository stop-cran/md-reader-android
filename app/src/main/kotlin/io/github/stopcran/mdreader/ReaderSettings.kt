package io.github.stopcran.mdreader

import android.app.Application
import android.content.pm.ActivityInfo
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class ReaderTheme { SYSTEM, LIGHT, DARK }

enum class ReaderOrientation { SYSTEM, PORTRAIT, LANDSCAPE }

data class ReaderSettings(
    val theme: ReaderTheme = ReaderTheme.SYSTEM,
    val justify: Boolean = true,
    val orientation: ReaderOrientation = ReaderOrientation.SYSTEM,
)

/** Sensor variants allow both sides of the forced orientation; System leaves it to the device, as before. */
internal fun ReaderOrientation.requestedOrientation(): Int = when (this) {
    ReaderOrientation.SYSTEM -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    ReaderOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    ReaderOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
}

class ReaderSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("reader-settings", Application.MODE_PRIVATE)
    private val writer = Dispatchers.IO.limitedParallelism(1)

    // Read synchronously (three small keys) so the first frame, its Back handlers and the requested
    // orientation use the saved settings.
    private val mutableSettings = MutableStateFlow(read())
    val settings = mutableSettings.asStateFlow()
    private val mutableError = MutableStateFlow<IOException?>(null)
    val error = mutableError.asStateFlow()

    private fun read(): ReaderSettings {
        val all = preferences.all
        val name = all["theme"] as? String
        val orientation = all["orientation"] as? String
        return ReaderSettings(
            ReaderTheme.entries.firstOrNull { it.name == name } ?: ReaderTheme.SYSTEM,
            all["justify"] as? Boolean ?: true,
            ReaderOrientation.entries.firstOrNull { it.name == orientation } ?: ReaderOrientation.SYSTEM,
        )
    }

    fun theme(theme: ReaderTheme) = update { it.copy(theme = theme) }

    fun justify(justify: Boolean) = update { it.copy(justify = justify) }

    fun orientation(orientation: ReaderOrientation) = update { it.copy(orientation = orientation) }

    fun errorShown() { mutableError.value = null }

    private fun update(change: (ReaderSettings) -> ReaderSettings) {
        viewModelScope.launch(writer) {
            val next = change(mutableSettings.value)
            val saved = preferences.edit().putString("theme", next.theme.name).putBoolean("justify", next.justify)
                .putString("orientation", next.orientation.name).commit()
            if (saved) {
                mutableSettings.value = next
            } else {
                val failure = IOException(getApplication<Application>().getString(R.string.settings_failed))
                Log.e("ReaderSettings", "Could not persist reader settings", failure)
                mutableError.value = failure
            }
        }
    }
}
