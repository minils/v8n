// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import android.net.Uri
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.minils.v8y.data.Progress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * Export and import of the progress from the settings screen. The system file picker is
 * skipped: the view model gets file URIs directly, as the picker would deliver them.
 */
@RunWith(AndroidJUnit4::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w411dp-h891dp-xxhdpi")
class BackupFlowTest {

    @get:Rule(order = 0)
    val vocabularyRule = VocabularyRule()

    @get:Rule(order = 1)
    val serviceRule = PlaybackServiceRule()

    @get:Rule(order = 2)
    val rule = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        rule.runOnIdle { view.draw(android.graphics.Canvas(bitmap)) }
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitForText(text: String) {
        rule.waitUntil(5_000) { rule.onAllNodesWithTextCount(text) > 0 }
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onAllNodesWithTextCount(text: String) =
        onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().size

    @Test
    fun exportResetAndImportRestoresProgress() {
        val vm = ViewModelProvider(rule.activity)[AppViewModel::class.java]
        val set = vm.courseSet.value!!
        val progress = Progress()
            .withLessonResult(set.allLessons[2].id, 14, 15, 1_000L)
            .withAnswer(set.allWords[7].id, correct = false, now = 2_000L)
        rule.runOnIdle {
            vm.getApplication<android.app.Application>().graph.updateProgress { progress }
            vm.open(Screen.Settings)
        }

        val file = File(rule.activity.cacheDir, "backup.json")
        rule.runOnIdle { vm.exportProgress(Uri.fromFile(file)) }
        waitForText("Fortschritt exportiert.")
        assertTrue(file.readText(), file.readText().contains(set.allWords[7].id))

        rule.runOnIdle { vm.resetProgress() }
        assertEquals(Progress(), vm.progress.value)

        rule.runOnIdle { vm.readImport(Uri.fromFile(file)) }
        waitForText("Fortschritt importieren?")
        rule.onNodeWithText("1 erledigte Lektionen und 1 Fehlerwörter", substring = true).assertExists()
        rule.onNode(hasText("Importieren") and hasClickAction()).performClick()
        waitForText("Fortschritt importiert.")
        assertEquals(progress, vm.progress.value)
        rule.onNodeWithText("Fortschritt exportieren").performScrollTo()
        shot("12_settings_backup")
    }

    @Test
    fun wrongFileShowsError() {
        val vm = ViewModelProvider(rule.activity)[AppViewModel::class.java]
        val file = File(rule.activity.cacheDir, "other.json").apply { writeText("""{"hello": "world"}""") }
        rule.runOnIdle {
            vm.open(Screen.Settings)
            vm.readImport(Uri.fromFile(file))
        }
        waitForText("keine gültige JSON-Datei")
    }
}
