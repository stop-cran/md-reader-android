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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.tappableElementIgnoringVisibility
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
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
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import io.github.stopcran.mdreader.sources.SourcesScreen
import io.github.stopcran.mdreader.sources.SourcesViewModel
import androidx.compose.runtime.getValue
import io.github.stopcran.mdreader.core.github.LinkTarget

class MainActivity : ComponentActivity() {
    // The default factory routes Application-only ViewModels through AndroidViewModelFactory.getInstance, a
    // process-wide singleton that keeps the first Application it saw; the creation extras carry this one's.
    override val defaultViewModelProviderFactory: ViewModelProvider.Factory =
        ViewModelProvider.AndroidViewModelFactory()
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

    @OptIn(ExperimentalLayoutApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Main.immediate applies the saved value synchronously here, before the first frame, so a forced
        // orientation does not first show, then rotate, the content; later changes follow without a frame.
        lifecycleScope.launch { readerSettings.settings.collect { applyOrientation(it.orientation) } }
        setContent {
            val settings by readerSettings.settings.collectAsStateWithLifecycle()
            val settingsError by readerSettings.error.collectAsStateWithLifecycle()
            val state by sources.state.collectAsStateWithLifecycle()
            LaunchedEffect(state.externalLink) {
                state.externalLink?.let { link ->
                    sources.externalLinkShown()
                    openExternal(link)
                }
            }
            LaunchedEffect(settingsError) {
                settingsError?.let { sources.report(it); readerSettings.errorShown() }
            }
            val density = LocalDensity.current
            val direction = LocalLayoutDirection.current
            val tappable = WindowInsets.tappableElementIgnoringVisibility
            val buttons = usesButtonNavigation(tappable.getLeft(density, direction),
                tappable.getRight(density, direction), tappable.getBottom(density))
            MdReaderTheme(settings.theme) {
                val dark = when (settings.theme) {
                    ReaderTheme.SYSTEM -> isSystemInDarkTheme()
                    ReaderTheme.LIGHT -> false
                    ReaderTheme.DARK -> true
                }
                SystemBars(hasDocument = state.document != null, dark = dark, buttons = buttons)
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
                    onOrientation = readerSettings::orientation,
                    linkText = sources::linkText,
                    onRetryImages = sources::retryImages,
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

    @Composable
    private fun SystemBars(hasDocument: Boolean, dark: Boolean, buttons: Boolean) {
        LaunchedEffect(hasDocument, dark, buttons) {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                show(WindowInsetsCompat.Type.statusBars())
                // Hiding bars in gesture mode would disable system edge Back (immersive policy), D-009.
                if (hasDocument && buttons) hide(WindowInsetsCompat.Type.navigationBars())
                else show(WindowInsetsCompat.Type.navigationBars())
            }
        }
    }

    /** A changed request may rotate and recreate the activity; reading state survives it as any rotation (D-008). */
    private fun applyOrientation(orientation: ReaderOrientation) {
        val requested = orientation.requestedOrientation()
        if (requestedOrientation != requested) requestedOrientation = requested
    }

    private fun pickDocument() {
        documentPicker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        })
    }

    /** Routes a link of the displayed document as resolved by `:core` (D-010); unresolvable links are reported. */
    private fun openLink(target: String) {
        when (val link = sources.resolveLink(target)) {
            is LinkTarget.Anchor -> sources.followAnchor(link.fragment)
            is LinkTarget.Internal -> sources.follow(link.url)
            is LinkTarget.External -> openExternal(link.url)
            is LinkTarget.Unresolvable ->
                sources.report(IllegalArgumentException(getString(R.string.link_unresolvable, link.reason)))
        }
    }

    private fun openExternal(url: String) {
        try {
            startActivity(externalLinkIntent(this, url))
        } catch (failure: ActivityNotFoundException) {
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

/** Button (3- or 2-button) navigation has a tappable bar; gesture navigation has none on any side. */
internal fun usesButtonNavigation(left: Int, right: Int, bottom: Int) = left > 0 || right > 0 || bottom > 0

@Composable
internal fun MdReaderTheme(theme: ReaderTheme = ReaderTheme.SYSTEM, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (theme == ReaderTheme.DARK || (theme == ReaderTheme.SYSTEM && isSystemInDarkTheme())) {
            darkColorScheme()
        } else lightColorScheme(),
        content = content,
    )
}
