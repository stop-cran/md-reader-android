package io.github.stopcran.mdreader

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class ReaderTheme { SYSTEM, LIGHT, DARK }

data class ReaderSettings(val theme: ReaderTheme = ReaderTheme.SYSTEM, val justify: Boolean = true)

class ReaderSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = application.getSharedPreferences("reader-settings", Application.MODE_PRIVATE)
    private val writer = Dispatchers.IO.limitedParallelism(1)

    // Null until the background read finishes; the UI waits for it so the first frame uses the saved theme.
    private val mutableSettings = MutableStateFlow<ReaderSettings?>(null)
    val settings = mutableSettings.asStateFlow()
    private val mutableError = MutableStateFlow<IOException?>(null)
    val error = mutableError.asStateFlow()

    init {
        viewModelScope.launch(writer) { mutableSettings.value = read() }
    }

    private fun read(): ReaderSettings {
        val all = preferences.all
        val name = all["theme"] as? String
        return ReaderSettings(
            ReaderTheme.entries.firstOrNull { it.name == name } ?: ReaderTheme.SYSTEM,
            all["justify"] as? Boolean ?: true,
        )
    }

    fun theme(theme: ReaderTheme) = update { it.copy(theme = theme) }

    fun justify(justify: Boolean) = update { it.copy(justify = justify) }

    fun errorShown() { mutableError.value = null }

    private fun update(change: (ReaderSettings) -> ReaderSettings) {
        viewModelScope.launch(writer) {
            val next = change(mutableSettings.value ?: read())
            if (preferences.edit().putString("theme", next.theme.name).putBoolean("justify", next.justify).commit()) {
                mutableSettings.value = next
            } else {
                val failure = IOException(getApplication<Application>().getString(R.string.settings_failed))
                Log.e("ReaderSettings", "Could not persist reader settings", failure)
                mutableError.value = failure
            }
        }
    }
}
