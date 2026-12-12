package io.github.stopcran.mdreader.reader

import android.widget.Toast
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import io.github.stopcran.mdreader.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun SampleReader(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val sample by produceState<String?>(null) {
        value = withContext(Dispatchers.IO) {
            resources.openRawResource(R.raw.reader_sample).bufferedReader().use { it.readText() }
        }
    }
    sample?.let { markdown ->
        MarkdownReader(
            markdown, "bundled:reader-sample",
            onLink = { _, target ->
                Toast.makeText(context, resources.getString(R.string.sample_link, target), Toast.LENGTH_SHORT).show()
            },
            modifier = modifier,
        )
    } ?: Text(stringResource(R.string.reader_loading), modifier)
}
