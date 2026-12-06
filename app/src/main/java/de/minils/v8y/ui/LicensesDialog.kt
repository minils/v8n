// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import de.minils.v8y.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Licence files the build copies into the APK (see the licenseAssets task), in display order. */
val LICENSE_ASSETS = listOf(
    "licenses/NOTICE.txt",
    "licenses/LICENSE.txt",
    "licenses/DATA_LICENSE.txt",
    "licenses/CC-BY-SA-4.0.txt",
)

/** Reads the bundled licence files; a missing file is left out. */
fun readLicenseTexts(context: Context): List<String> = LICENSE_ASSETS.mapNotNull { path ->
    try {
        context.assets.open(path).bufferedReader().use { it.readText().trim() }
    } catch (_: IOException) {
        null
    }
}

/** Shows the app licence (Apache 2.0), the course data licence (CC BY-SA 4.0) and the notices. */
@Composable
fun LicensesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val texts by produceState<List<String>?>(null) {
        value = withContext(Dispatchers.IO) { readLicenseTexts(context) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.licenses_title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()).testTag("licenses"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.licenses_libraries), style = MaterialTheme.typography.bodyMedium)
                texts.orEmpty().forEach { text ->
                    HorizontalDivider()
                    Text(text, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}
