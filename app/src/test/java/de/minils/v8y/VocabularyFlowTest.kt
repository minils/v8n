// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.minils.v8y.data.VocabularyFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The app starts without vocabulary; vocabularies are loaded from a file or a URL into the
 * database and deleted again in the settings. The system file picker is skipped: the view
 * model gets file URIs directly, as the picker would deliver them.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w411dp-h891dp-xxhdpi")
abstract class VocabularyFlowBase {

    @get:Rule(order = 0)
    val serviceRule = PlaybackServiceRule()

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    protected val vm get() = ViewModelProvider(rule.activity)[AppViewModel::class.java]

    protected fun shot(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnIdle { view.draw(Canvas(bitmap)) }
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    protected fun waitForText(text: String) {
        rule.waitUntil(10_000) { rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    protected fun vocabularyFile(content: String = DE_RU_FILE.readText()) =
        File(rule.activity.cacheDir, "de-ru.json").apply { writeText(content) }
}

// One test per class: the view model factory keeps the first test's application (and so its
// vocabularies) for the whole JVM, and the build forks a JVM per test class.

class VocabularyFlowTest : VocabularyFlowBase() {

    @Test
    fun loadFromFileChooseAndDelete() {
        rule.onNodeWithText("Willkommen bei V8Y").assertExists()
        assertNull(vm.courseSet.value)
        shot("13_home_no_vocabulary")

        val file = vocabularyFile()
        rule.runOnIdle { vm.installFromFile(Uri.fromFile(file)) }
        waitForText("Wortschatz „Deutsch → Russisch“ installiert.")
        rule.onNodeWithText("Essen und Trinken").assertExists()
        assertEquals("de-ru", vm.courseSet.value?.pair)
        assertEquals("de-ru", vm.settings.value.pair)

        // Some progress, which must survive deleting and loading the vocabulary again.
        val word = vm.courseSet.value!!.allWords[3]
        rule.runOnIdle { vm.getApplication<V8yApp>().graph.updateProgress { it.withAnswer(word.id, correct = false, now = 1L) } }

        rule.runOnIdle { vm.open(Screen.Settings) }
        rule.onNodeWithText("de → ru · Version ${deRu.version} · CC-BY-SA-4.0").assertExists()
        rule.onNodeWithText("${deRu.courses.size} Kurse · ${deRu.allLessons.size} Lektionen · ${deRu.allWords.size} Wörter").assertExists()
        // Loaded from a file: there is no address to update it from.
        rule.onNodeWithContentDescription("Wortschatz aktualisieren").assertDoesNotExist()
        rule.onNodeWithText("de-ru.json").assertExists()
        shot("14_settings_vocabularies")

        rule.onNodeWithContentDescription("Wortschatz löschen").performClick()
        waitForText("„Deutsch → Russisch“ löschen?")
        rule.onNode(hasText("Löschen") and hasClickAction()).performClick()
        waitForText("Noch kein Wortschatz installiert.")
        assertNull(vm.courseSet.value)
        assertTrue(vm.installed.value.isEmpty())
        assertTrue(vm.progress.value.mistakes.isEmpty())

        rule.runOnIdle { vm.installFromFile(Uri.fromFile(file)) }
        rule.waitUntil(10_000) { vm.courseSet.value != null }
        assertEquals(setOf(word.id), vm.progress.value.mistakes.keys)
    }

}

class VocabularyDownloadFlowTest : VocabularyFlowBase() {

    @Test
    fun loadFromUrlAfterErrors() {
        rule.runOnIdle { vm.installFromFile(Uri.fromFile(vocabularyFile("""{"hello": "world"}"""))) }
        waitForText("Die Datei ist kein V8Y-Wortschatz.")
        rule.runOnIdle { vm.installFromUrl("ftp://example.org/de-ru.json") }
        waitForText("Bitte gib eine Webadresse ein")
        assertNull(vm.courseSet.value)
        rule.onNodeWithText("Willkommen bei V8Y").assertExists()

        // What the server offers; changed below to publish new versions.
        var body = DE_RU_FILE.readBytes()
        TestHttpServer { path ->
            if (path == "/v/de-ru.json") TestHttpServer.Response(200, body) else TestHttpServer.Response(404)
        }.use { server ->
            rule.onNodeWithText("Von URL laden").assertExists()
            // The URL dialog is not driven here: a focusable text field in a dialog window never
            // lets Compose become idle under Robolectric. The view model gets what it would send.
            rule.runOnIdle { vm.installFromUrl(server.url("/missing.json")) }
            waitForText("konnte nicht heruntergeladen werden")
            rule.runOnIdle { vm.installFromUrl(server.url("/v/de-ru.json")) }
            waitForText("Essen und Trinken")

            // Updates come from the same address and are installed only if they are newer.
            rule.runOnIdle { vm.open(Screen.Settings) }
            rule.onNodeWithContentDescription("Wortschatz aktualisieren").performClick()
            waitForText("„Deutsch → Russisch“ ist aktuell (Version ${deRu.version}).")

            val newer = deRu.copy(version = deRu.version + 1, courses = deRu.courses.dropLast(1))
            body = VocabularyFormat.encode(newer).toByteArray()
            rule.onNodeWithContentDescription("Wortschatz aktualisieren").performClick()
            waitForText("aktualisiert: Version ${deRu.version} → ${newer.version}.")
            assertEquals(newer.version, vm.courseSet.value?.version)
            assertEquals(newer.courses.size, vm.installed.value.single().courses)
            shot("16_settings_vocabulary_updated")

            body = VocabularyFormat.encode(newer.copy(pair = "de-ru-other", version = 9)).toByteArray()
            rule.onNodeWithContentDescription("Wortschatz aktualisieren").performClick()
            waitForText("anderer Wortschatz")
            assertEquals(listOf("de-ru"), vm.installed.value.map { it.pair })
        }
        assertEquals("de-ru", vm.courseSet.value?.pair)
        assertTrue(vm.installed.value.single().source.endsWith("/v/de-ru.json"))
    }
}
