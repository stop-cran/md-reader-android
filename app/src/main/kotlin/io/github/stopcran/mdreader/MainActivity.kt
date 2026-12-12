package io.github.stopcran.mdreader

import android.os.Bundle
import android.content.Intent
import android.content.ActivityNotFoundException
import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.stopcran.mdreader.sources.SourcesScreen
import io.github.stopcran.mdreader.sources.SourcesViewModel
import androidx.compose.runtime.getValue
import io.github.stopcran.mdreader.core.DocumentSources
import java.net.URISyntaxException

class MainActivity : ComponentActivity() {
    private val sources by lazy { ViewModelProvider(this)[SourcesViewModel::class.java] }
    private val readerSettings by lazy { ViewModelProvider(this)[ReaderSettingsViewModel::class.java] }
    private val documentPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.let { sources.accept(Intent(it).setAction(Intent.ACTION_VIEW)) }
        }
    }
    private val folderPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.let { data -> data.data?.let { sources.folder(it, data.flags) } }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by readerSettings.settings.collectAsStateWithLifecycle()
            val settingsError by readerSettings.error.collectAsStateWithLifecycle()
            val state by sources.state.collectAsStateWithLifecycle()
            LaunchedEffect(settingsError) {
                settingsError?.let { sources.report(it); readerSettings.errorShown() }
            }
            MdReaderTheme(settings.theme) {
                val dark = when (settings.theme) {
                    ReaderTheme.SYSTEM -> isSystemInDarkTheme()
                    ReaderTheme.LIGHT -> false
                    ReaderTheme.DARK -> true
                }
                LaunchedEffect(state.document != null, dark) {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        show(WindowInsetsCompat.Type.statusBars())
                        if (state.document != null) hide(WindowInsetsCompat.Type.navigationBars())
                        else show(WindowInsetsCompat.Type.navigationBars())
                    }
                }
                SourcesScreen(
                    state, sources::open, ::pickDocument, ::pickFolder, ::openLink,
                    sources::removeRecent, sources::clearRecents,
                    onBack = sources::back,
                    onPosition = sources::onPosition,
                    onInitialTarget = sources::onInitialTarget,
                    onNoticeShown = sources::noticeShown,
                    settings = settings,
                    onTheme = readerSettings::theme,
                    onJustify = readerSettings::justify,
                )
            }
        }
        // Lifecycle stop checkpoints the latest scroll position before the process may be killed.
        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) sources.flushPosition()
        })
        if (savedInstanceState == null) sources.accept(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        sources.accept(intent)
    }

    private fun pickDocument() {
        documentPicker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        })
    }

    private fun openLink(target: String) {
        try {
            if (target.startsWith("#")) {
                sources.followAnchor(target.substring(1))
            } else if (DocumentSources.isMarkdownLink(target)) {
                sources.follow(target)
            } else {
                startActivity(externalLinkIntent(this, target))
            }
        } catch (failure: ActivityNotFoundException) {
            sources.report(failure)
        } catch (failure: IllegalArgumentException) {
            sources.report(failure)
        } catch (failure: URISyntaxException) {
            sources.report(failure)
        } catch (failure: SecurityException) {
            sources.report(failure)
        }
    }

    private fun pickFolder() {
        folderPicker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        })
    }
}

@Composable
internal fun MdReaderTheme(theme: ReaderTheme = ReaderTheme.SYSTEM, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (theme == ReaderTheme.DARK || (theme == ReaderTheme.SYSTEM && isSystemInDarkTheme())) {
            darkColorScheme()
        } else lightColorScheme(),
        content = content,
    )
}
