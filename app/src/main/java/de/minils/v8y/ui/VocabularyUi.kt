// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.minils.v8y.R
import de.minils.v8y.VocabularyState
import de.minils.v8y.data.InstalledVocabulary
import de.minils.v8y.data.VocabularyException
import kotlinx.coroutines.launch

/** Buttons to load a vocabulary from a file or a URL, with a progress bar while loading. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VocabularyActions(
    state: VocabularyState?,
    onInstallFile: (Uri) -> Unit,
    onInstallUrl: (String) -> Unit,
    /** Filled buttons, for a coloured card. */
    filled: Boolean = false,
) {
    val loading = state == VocabularyState.Loading
    var askUrl by rememberSaveable { mutableStateOf(false) }
    // Some file managers do not label .json files as JSON, so text and binary files are offered too.
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onInstallFile)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(filled, enabled = !loading, onClick = {
                fileLauncher.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
            }) {
                Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                Text(stringResource(R.string.vocabulary_from_file))
            }
            ActionButton(filled, enabled = !loading, onClick = { askUrl = true }) {
                Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                Text(stringResource(R.string.vocabulary_from_url))
            }
        }
        if (loading) {
            Text(stringResource(R.string.vocabulary_loading), style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    if (askUrl) {
        UrlDialog(
            onLoad = { url ->
                askUrl = false
                onInstallUrl(url)
            },
            onDismiss = { askUrl = false },
        )
    }
}

@Composable
private fun ActionButton(filled: Boolean, enabled: Boolean, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    if (filled) Button(onClick = onClick, enabled = enabled, content = content)
    else OutlinedButton(onClick = onClick, enabled = enabled, content = content)
}

@Composable
private fun UrlDialog(onLoad: (String) -> Unit, onDismiss: () -> Unit) {
    var url by rememberSaveable { mutableStateOf("") }
    val load = { if (url.isNotBlank()) onLoad(url.trim()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.vocabulary_url_title)) },
        text = {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text(stringResource(R.string.vocabulary_url_label)) },
                placeholder = { Text("https://…/de-ru.json") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { load() }),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = load, enabled = url.isNotBlank()) { Text(stringResource(R.string.vocabulary_url_load)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** The installed vocabularies: choose the one to learn, or delete one (after a confirmation). */
@Composable
fun VocabularyList(
    installed: List<InstalledVocabulary>,
    selectedPair: String?,
    onSelect: (String) -> Unit,
    onUpdate: (String) -> Unit,
    onDelete: (String) -> Unit,
    updating: Boolean = false,
) {
    var toDelete by rememberSaveable { mutableStateOf<String?>(null) }
    if (installed.isEmpty()) {
        Text(
            stringResource(R.string.vocabulary_none),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    installed.forEach { v ->
        Row(
            Modifier.fillMaxWidth().clickable { onSelect(v.pair) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = v.pair == selectedPair, onClick = { onSelect(v.pair) })
            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                Text(v.title, style = MaterialTheme.typography.bodyLarge)
                // From which language to which one, content version and licence.
                val meta = listOfNotNull(
                    "${v.baseLanguage} → ${v.targetLanguage}",
                    if (v.version > 0) stringResource(R.string.vocabulary_version, v.version) else null,
                    v.license.ifEmpty { null },
                )
                Text(
                    meta.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.vocabulary_counts, v.courses, v.lessons, v.words),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    v.source,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
            }
            if (v.source.startsWith("http://") || v.source.startsWith("https://")) {
                IconButton(onClick = { onUpdate(v.pair) }, enabled = !updating) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.vocabulary_update))
                }
            }
            IconButton(onClick = { toDelete = v.pair }) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.vocabulary_delete))
            }
        }
    }

    val deleting = installed.firstOrNull { it.pair == toDelete }
    if (deleting != null) {
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.vocabulary_delete_title, deleting.title)) },
            text = { Text(stringResource(R.string.vocabulary_delete_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        toDelete = null
                        onDelete(deleting.pair)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

/** Shows the outcome of loading or deleting a vocabulary as a snackbar. */
@Composable
fun VocabularyMessages(state: VocabularyState?, snackbar: SnackbarHostState, onDismiss: () -> Unit) {
    val message = state?.let { vocabularyMessage(it) }
    // Shown in the screen's scope: dismissing the state must not cancel the snackbar.
    val scope = rememberCoroutineScope()
    LaunchedEffect(state) {
        if (message != null) {
            onDismiss()
            scope.launch { snackbar.showSnackbar(message) }
        }
    }
}

@Composable
private fun vocabularyMessage(state: VocabularyState): String? = when (state) {
    VocabularyState.Loading -> null
    is VocabularyState.Installed -> when (val previous = state.previousVersion) {
        null -> stringResource(R.string.vocabulary_installed, state.vocabulary.title)
        state.vocabulary.version -> stringResource(R.string.vocabulary_reloaded, state.vocabulary.title, previous)
        else -> stringResource(R.string.vocabulary_updated, state.vocabulary.title, previous, state.vocabulary.version)
    }
    is VocabularyState.UpToDate -> stringResource(R.string.vocabulary_up_to_date, state.vocabulary.title, state.vocabulary.version)
    is VocabularyState.Deleted -> stringResource(R.string.vocabulary_deleted, state.title)
    is VocabularyState.Failed -> stringResource(
        when (state.reason) {
            VocabularyException.Reason.INVALID_JSON -> R.string.vocabulary_error_invalid_json
            VocabularyException.Reason.NOT_A_VOCABULARY -> R.string.vocabulary_error_not_vocabulary
            VocabularyException.Reason.TOO_NEW -> R.string.vocabulary_error_too_new
            VocabularyException.Reason.EMPTY -> R.string.vocabulary_error_empty
            VocabularyException.Reason.OTHER_VOCABULARY -> R.string.vocabulary_error_other
            VocabularyException.Reason.TOO_LARGE -> R.string.vocabulary_error_too_large
            VocabularyException.Reason.BAD_URL -> R.string.vocabulary_error_bad_url
            VocabularyException.Reason.DOWNLOAD -> R.string.vocabulary_error_download
            VocabularyException.Reason.READ -> R.string.vocabulary_error_read
        },
    )
}
