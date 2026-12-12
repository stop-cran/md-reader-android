package io.github.stopcran.mdreader.sources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.stopcran.mdreader.R
import io.github.stopcran.mdreader.reader.MarkdownReader
import java.text.DateFormat
import java.util.Date

@Composable
private fun SourceControls(
    state: SourcesState,
    url: String,
    onUrlChange: (String) -> Unit,
    onOpen: (String) -> Unit,
    onPick: () -> Unit,
    onFolder: () -> Unit,
) {
    Column {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
        OutlinedTextField(value = url, onValueChange = onUrlChange,
            label = { Text(stringResource(R.string.document_url)) }, singleLine = true,
            modifier = Modifier.fillMaxWidth())
        Row {
            Button(onClick = { onOpen(url) }, enabled = url.isNotBlank()) {
                Text(stringResource(R.string.open_url))
            }
            TextButton(onClick = onPick) { Text(stringResource(R.string.pick_document)) }
            TextButton(onClick = onFolder) { Text(stringResource(R.string.pick_folder)) }
        }
        if (state.loading) CircularProgressIndicator()
        state.error?.let {
            Text(stringResource(R.string.source_error, it), color = MaterialTheme.colorScheme.error)
        }
        if (state.permissionWarning) Text(stringResource(R.string.permission_warning))
        if (state.folderGranted) Text(stringResource(R.string.folder_saved))
    }
}

@Composable
internal fun SourcesScreen(
    state: SourcesState,
    onOpen: (String) -> Unit,
    onPick: () -> Unit,
    onFolder: () -> Unit,
    onLink: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
) {
    var url by rememberSaveable { mutableStateOf("") }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SourceControls(state, url, { url = it }, onOpen, onPick, onFolder)
            state.document?.let { document ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(document.source.title, style = MaterialTheme.typography.titleLarge)
                    if (document.stored) Text(stringResource(R.string.offline_copy,
                        DateFormat.getDateTimeInstance().format(Date(document.fetchedAt))))
                }
                MarkdownReader(
                    markdown = document.text,
                    sourceIdentity = document.source.identity,
                    onLink = { _, target -> onLink(target) },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    initialFragment = document.source.fragment,
                )
            }
            Row {
                Text(stringResource(R.string.recent_documents), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onClear) { Text(stringResource(R.string.clear_history)) }
            }
            LazyColumn(
                modifier = if (state.document == null) Modifier.weight(1f) else Modifier.heightIn(max = 120.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.recents, key = { it.identity }) { recent ->
                    Row {
                        TextButton(onClick = { onOpen(recent.sourceUrl) }, modifier = Modifier.weight(1f)) {
                            Column {
                                Text(recent.title)
                                recent.lastOpened?.let {
                                    Text(DateFormat.getDateTimeInstance().format(Date(it)),
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        TextButton(onClick = { onRemove(recent.identity) }) {
                            Text(stringResource(R.string.remove_recent))
                        }
                    }
                }
            }
        }
    }
}
