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
    private val mutableSettings = MutableStateFlow(ReaderSettings())
    val settings = mutableSettings.asStateFlow()
    private val mutableError = MutableStateFlow<IOException?>(null)
    val error = mutableError.asStateFlow()

    init {
        viewModelScope.launch(writer) {
            val name = preferences.getString("theme", ReaderTheme.SYSTEM.name)
            mutableSettings.value = ReaderSettings(
                ReaderTheme.entries.firstOrNull { it.name == name } ?: ReaderTheme.SYSTEM,
                preferences.getBoolean("justify", true),
            )
        }
    }

    fun theme(theme: ReaderTheme) = update { it.copy(theme = theme) }

    fun justify(justify: Boolean) = update { it.copy(justify = justify) }

    fun errorShown() { mutableError.value = null }

    private fun update(change: (ReaderSettings) -> ReaderSettings) {
        viewModelScope.launch(writer) {
            val next = change(mutableSettings.value)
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
