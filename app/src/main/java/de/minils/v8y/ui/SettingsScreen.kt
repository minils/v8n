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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.minils.v8y.BackupState
import de.minils.v8y.VocabularyState
import de.minils.v8y.BuildConfig
import de.minils.v8y.R
import de.minils.v8y.data.BackupException
import de.minils.v8y.data.CourseSet
import de.minils.v8y.data.InstalledVocabulary
import de.minils.v8y.data.Settings
import de.minils.v8y.tts.VoiceStatus
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: Settings,
    courseSet: CourseSet?,
    installed: List<InstalledVocabulary>,
    vocabulary: VocabularyState?,
    onInstallFile: (Uri) -> Unit,
    onInstallUrl: (String) -> Unit,
    onUpdateVocabulary: (String) -> Unit,
    onDeleteVocabulary: (String) -> Unit,
    onDismissVocabulary: () -> Unit,
    voiceStatus: VoiceStatus?,
    onUpdate: ((Settings) -> Settings) -> Unit,
    onTestVoice: () -> Unit,
    onResetProgress: () -> Unit,
    backup: BackupState?,
    onExport: (Uri) -> Unit,
    onImport: (Uri) -> Unit,
    onConfirmImport: () -> Unit,
    onDismissBackup: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var confirmReset by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }
    val resetDone = stringResource(R.string.settings_reset_done)

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(onExport)
    }
    // Some file managers do not label .json files as JSON, so text and binary files are offered too.
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onImport)
    }
    val exportFileName = stringResource(R.string.backup_file_name, LocalDate.now().toString())
    val backupMessage = backup?.let { backupMessage(it) }
    LaunchedEffect(backup) {
        if (backup != null && backup !is BackupState.ReadyToImport && backupMessage != null) {
            snackbar.showSnackbar(backupMessage)
            onDismissBackup()
        }
    }
    VocabularyMessages(vocabulary, snackbar, onDismissVocabulary)

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.settings), onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionTitle(stringResource(R.string.vocabularies))
            Text(
                stringResource(R.string.vocabulary_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            VocabularyList(
                installed = installed,
                selectedPair = courseSet?.pair,
                onSelect = { pair -> onUpdate { it.copy(pair = pair) } },
                onUpdate = onUpdateVocabulary,
                onDelete = onDeleteVocabulary,
                updating = vocabulary == VocabularyState.Loading,
            )
            VocabularyActions(vocabulary, onInstallFile, onInstallUrl)

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionTitle(stringResource(R.string.settings_speech))
            Text(stringResource(R.string.settings_rate, settings.speechRate))
            Slider(
                value = settings.speechRate,
                onValueChange = { v -> onUpdate { it.copy(speechRate = (v * 10).roundToInt() / 10f) } },
                valueRange = 0.5f..1.5f,
                steps = 9,
            )
            Text(stringResource(R.string.settings_pause, settings.pauseMs / 1000f))
            Slider(
                value = settings.pauseMs.toFloat(),
                onValueChange = { v -> onUpdate { it.copy(pauseMs = ((v / 100).roundToInt() * 100)) } },
                valueRange = 200f..2000f,
                steps = 17,
            )
            SwitchRow(stringResource(R.string.settings_auto_question), settings.autoSpeakQuestion) { checked ->
                onUpdate { it.copy(autoSpeakQuestion = checked) }
            }
            SwitchRow(stringResource(R.string.settings_auto_example), settings.autoSpeakExample) { checked ->
                onUpdate { it.copy(autoSpeakExample = checked) }
            }
            SwitchRow(stringResource(R.string.settings_continue_playback), settings.continuePlayback) { checked ->
                onUpdate { it.copy(continuePlayback = checked) }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionTitle(stringResource(R.string.settings_engine))
            if (courseSet != null) {
                Text(
                    when {
                        voiceStatus?.engine == null -> stringResource(R.string.settings_engine_none)
                        voiceStatus.targetAvailable ->
                            stringResource(R.string.settings_engine_ok, voiceStatus.engine.label, courseSet.targetLanguageName)
                        else -> stringResource(R.string.settings_engine_missing, voiceStatus.engine.label, courseSet.targetLanguageName)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (voiceStatus?.targetAvailable == false) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val engineOptions = listOf("" to stringResource(R.string.settings_engine_auto)) +
                voiceStatus?.engines.orEmpty().map { it.packageName to it.label }
            engineOptions.forEach { (pkg, label) ->
                Row(
                    Modifier.fillMaxWidth().clickable { onUpdate { it.copy(ttsEngine = pkg) } },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = settings.ttsEngine == pkg, onClick = { onUpdate { it.copy(ttsEngine = pkg) } })
                    Text(label)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onTestVoice, enabled = courseSet != null) {
                    Text(stringResource(R.string.settings_test_voice))
                }
                OutlinedButton(onClick = { openTtsSettings(context) }) { Text(stringResource(R.string.settings_tts_system)) }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionTitle(stringResource(R.string.settings_progress))
            Text(
                stringResource(R.string.backup_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { exportLauncher.launch(exportFileName) }) {
                    Text(stringResource(R.string.backup_export))
                }
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }) {
                    Text(stringResource(R.string.backup_import))
                }
                OutlinedButton(onClick = { confirmReset = true }, enabled = courseSet != null) {
                    Text(stringResource(R.string.settings_reset))
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionTitle(stringResource(R.string.settings_about))
            Text(stringResource(R.string.settings_about_text, BuildConfig.VERSION_NAME))
            val attribution = courseSet?.attribution.orEmpty()
            if (attribution.isNotEmpty()) {
                Text(
                    attribution,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(stringResource(R.string.settings_license), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = { showLicenses = true }) { Text(stringResource(R.string.settings_licenses)) }
        }
    }

    if (backup is BackupState.ReadyToImport) {
        AlertDialog(
            onDismissRequest = onDismissBackup,
            title = { Text(stringResource(R.string.backup_import_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.backup_import_summary, backup.lessons, backup.mistakes))
                    if (backup.skipped > 0) Text(stringResource(R.string.backup_import_skipped, backup.skipped))
                    Text(stringResource(R.string.backup_import_replace))
                }
            },
            confirmButton = {
                TextButton(onClick = onConfirmImport) { Text(stringResource(R.string.backup_import_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = onDismissBackup) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (showLicenses) LicensesDialog(onDismiss = { showLicenses = false })

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            text = { Text(stringResource(R.string.settings_reset_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    onResetProgress()
                    scope.launch { snackbar.showSnackbar(resetDone) }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun backupMessage(state: BackupState): String? = when (state) {
    BackupState.Exported -> stringResource(R.string.backup_exported)
    BackupState.Imported -> stringResource(R.string.backup_imported)
    is BackupState.ReadyToImport -> null
    is BackupState.Failed -> when (state.reason) {
        BackupException.Reason.INVALID -> stringResource(R.string.backup_error_invalid)
        BackupException.Reason.NOT_A_BACKUP -> stringResource(R.string.backup_error_not_backup)
        BackupException.Reason.TOO_NEW -> stringResource(R.string.backup_error_too_new)
        BackupException.Reason.EMPTY -> stringResource(R.string.backup_error_empty)
        BackupException.Reason.IO ->
            stringResource(if (state.export) R.string.backup_error_write else R.string.backup_error_read)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
