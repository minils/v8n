// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import android.content.ComponentName
import android.os.Looper
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.minils.v8y.playback.PlaybackService
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Browses and plays lessons through the real service, the way Android Auto does. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "de")
class AutoBrowseTest {

    @get:Rule(order = 0)
    val vocabularyRule = VocabularyRule()

    @get:Rule(order = 1)
    val serviceRule = PlaybackServiceRule()

    private val app = ApplicationProvider.getApplicationContext<V8yApp>()

    private fun <T> ListenableFuture<T>.await(): T {
        repeat(200) {
            if (isDone) return get()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        }
        error("future did not complete")
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun browseAndPlayALesson() {
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val browser = MediaBrowser.Builder(app, token).buildAsync().await()

        val root = browser.getLibraryRoot(null).await().value!!
        val tabs = browser.getChildren(root.mediaId, 0, 100, null).await().value!!
        assertEquals(listOf("Grundwortschatz (A1–A2)", "Fortgeschritten (B1)"), tabs.map { it.mediaMetadata.title.toString() })

        val courses = browser.getChildren(tabs[1].mediaId, 0, 100, null).await().value!!
        assertEquals("Häufige Wörter", courses.first().mediaMetadata.title.toString())
        val lessons = browser.getChildren(courses.first().mediaId, 0, 100, null).await().value!!
        assertEquals("Wichtige Nomen", lessons.first().mediaMetadata.title.toString())
        assertTrue(lessons.first().mediaMetadata.isPlayable == true)

        // Choosing a lesson plays its words; "next" skips to the next word.
        browser.setMediaItem(lessons.first())
        browser.prepare()
        browser.play()
        repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }
        val audio = app.graph.audio.current.value!!
        assertEquals("lesson:frequent.1", audio.playlist.id)
        assertTrue(audio.state.value.playing)
        assertEquals(15, browser.mediaItemCount)
        assertEquals("жизнь", browser.mediaMetadata.title.toString())

        browser.seekToNextMediaItem()
        repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }
        assertEquals(1, audio.state.value.index)
        assertEquals("der Platz, der Ort", browser.mediaMetadata.artist.toString())

        browser.pause()
        idle()
        assertTrue(!audio.state.value.playing)
        browser.release()
        idle()
    }
}
