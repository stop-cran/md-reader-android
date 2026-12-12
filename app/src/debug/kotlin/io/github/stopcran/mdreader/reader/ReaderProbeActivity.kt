package io.github.stopcran.mdreader.reader

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.stopcran.mdreader.MdReaderTheme
import io.github.stopcran.mdreader.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SINGLE_BLOCK_REPEATS = 22000
private const val MANY_BLOCK_REPEATS = 17000

/** Debug-only, reproducible 1 MB fixtures; never opens supplied files or URLs. */
class ReaderProbeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val singleBlock = intent.getBooleanExtra("singleBlock", false)
        setContent {
            MdReaderTheme {
                val fixture by produceState<String?>(null) {
                    value = withContext(Dispatchers.Default) {
                        val text = if (singleBlock) {
                            "A large individual paragraph with readable words. ".repeat(SINGLE_BLOCK_REPEATS)
                        } else {
                            "# Section\n\nA paragraph with [link](next.md) and **emphasis**.\n\n"
                                .repeat(MANY_BLOCK_REPEATS)
                        }
                        Log.i(
                            "ReaderProbe",
                            "Fixture bytes=${text.toByteArray(Charsets.UTF_8).size}; singleBlock=$singleBlock",
                        )
                        text
                    }
                }
                val modifier = Modifier.fillMaxSize().safeDrawingPadding()
                fixture?.let {
                    MarkdownReader(it, "debug:fixture", { _, _ -> }, modifier)
                } ?: Text(stringResource(R.string.reader_loading), modifier)
            }
        }
    }
}
