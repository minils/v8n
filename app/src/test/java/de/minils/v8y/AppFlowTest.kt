// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import android.graphics.Bitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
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
 * Drives the app through a complete lesson on the JVM (Robolectric) and stores
 * screenshots in app/build/screenshots for a visual check.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "de-w411dp-h891dp-xxhdpi")
class AppFlowTest {

    @get:Rule(order = 0)
    val vocabularyRule = VocabularyRule()

    @get:Rule(order = 1)
    val serviceRule = PlaybackServiceRule()

    @get:Rule(order = 2)
    val rule = createAndroidComposeRule<MainActivity>()

    private val outDir = File("build/screenshots").apply { mkdirs() }

    private fun shot(name: String) {
        rule.waitForIdle()
        // Draw the window directly; captureToImage() relies on frame callbacks that
        // Robolectric does not always deliver.
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnIdle { view.draw(android.graphics.Canvas(bitmap)) }
        File(outDir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun clickText(text: String): SemanticsNodeInteraction = clickNode(rule.onNodeWithText(text, substring = true))

    private fun clickNode(node: SemanticsNodeInteraction): SemanticsNodeInteraction {
        // Scroll only where the node sits inside a scrollable container.
        runCatching { node.performScrollTo() }
        return node.performClick()
    }

    @Test
    fun completeLessonAndPractiseMistakes() {
        shot("01_home")
        clickText("Essen und Trinken")
        shot("02_course")
        clickText("Obst und Gemüse")
        shot("03_listen")

        clickText("Weiter zur Abfrage")
        shot("04_quiz")

        val vm = androidx.lifecycle.ViewModelProvider(rule.activity)[AppViewModel::class.java]
        val session = vm.session.value!!
        // Answer every question: the first one wrong, the rest correctly.
        for (i in 0 until 15) {
            val quiz = session.quiz.value!!
            val q = quiz.state.value.current!!
            val pick = if (i == 0) (q.correctIndex + 1) % 4 else q.correctIndex
            clickNode(rule.onNode(hasText(q.options[pick].base) and hasClickAction()))
            if (i == 0) shot("05_quiz_wrong")
            if (i == 1) shot("06_quiz_right")
            val label = if (i == 14) "Fertig" else "Weiter"
            clickNode(rule.onNode(hasText(label) and hasClickAction()))
        }
        shot("07_result")
        assertTrue(vm.progress.value.mistakes.size == 1)
        assertTrue(vm.progress.value.isCompleted("food.2"))

        clickNode(rule.onNode(hasText("Fehler üben") and hasClickAction()))
        shot("08_review")
        rule.runOnIdle { vm.back() }
        rule.runOnIdle { vm.back() }
        shot("09_home_after")
        rule.runOnIdle { vm.open(Screen.Settings) }
        shot("10_settings")
    }

    @Test
    fun lessonAudioKeepsPlayingInMiniPlayer() {
        clickText("Essen und Trinken")
        clickText("Obst und Gemüse")
        val vm = androidx.lifecycle.ViewModelProvider(rule.activity)[AppViewModel::class.java]
        clickNode(rule.onNodeWithContentDescription("Abspielen"))
        val player = vm.nowPlaying.value!!
        assertTrue(player.state.value.playing)
        assertEquals("lesson:food.2", player.playlist.id)

        // Leaving the lesson does not stop the audio; a mini player shows it instead.
        rule.runOnIdle { vm.back() }
        rule.runOnIdle { vm.back() }
        rule.onNodeWithContentDescription("Pause").assertExists()
        shot("11_mini_player")

        clickNode(rule.onNodeWithContentDescription("Beenden und schließen"))
        rule.runOnIdle { assertNull(vm.nowPlaying.value) }
        assertTrue(!player.state.value.playing)
    }
}
