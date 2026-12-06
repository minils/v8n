// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.minils.v8y.playback.Playlists
import de.minils.v8y.playback.TtsSessionPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The media session player mirrors and controls the app-wide lesson audio. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class SessionPlayerTest {

    private val graph = ApplicationProvider.getApplicationContext<V8yApp>().graph
    private val lesson = graph.courseSet.value.allLessons[4]

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun controlsTheLessonAudio() {
        val player = TtsSessionPlayer(graph)
        assertEquals(Player.STATE_IDLE, player.playbackState)

        // What Android Auto does when a lesson is chosen.
        player.setMediaItem(MediaItem.Builder().setMediaId(Playlists.lessonPlaylistId(lesson.id)).build())
        player.prepare()
        idle()
        val audio = graph.audio.current.value!!
        assertEquals(Playlists.lessonPlaylistId(lesson.id), audio.playlist.id)
        assertEquals(15, player.mediaItemCount)
        assertEquals(lesson.words[0].targetDisplay, player.mediaMetadata.title.toString())

        player.seekToNextMediaItem()
        idle()
        assertEquals(1, audio.state.value.index)
        assertEquals(lesson.words[1].base, player.mediaMetadata.artist.toString())

        player.play()
        idle()
        assertTrue(audio.state.value.playing)
        assertTrue(player.isPlaying)

        // Changes made in the app show up in the session (and so in the notification).
        audio.jumpTo(5)
        idle()
        assertEquals(5, player.currentMediaItemIndex)
        audio.pause()
        idle()
        assertFalse(player.playWhenReady)

        player.clearMediaItems()
        idle()
        assertNull(graph.audio.current.value)
        assertEquals(Player.STATE_IDLE, player.playbackState)
        player.release()
    }

    @Test
    fun resumesTheLastLesson() {
        val audio = graph.audio.load(Playlists.forLesson(graph.courseSet.value, lesson.id)!!, 9)
        idle()
        graph.audio.clear()
        idle()
        assertEquals(Playlists.lessonPlaylistId(lesson.id) to 9, graph.audio.lastPosition())

        val player = TtsSessionPlayer(graph)
        player.prepare()
        idle()
        assertEquals(9, player.currentMediaItemIndex)
        assertEquals(audio.playlist, graph.audio.current.value!!.playlist)
        player.release()
    }

    @Test
    fun lessonScreenPlayerBecomesActiveWhenItPlays() {
        val set = graph.courseSet.value
        val first = graph.audio.load(Playlists.forLesson(set, set.allLessons[0].id)!!, 0)
        val second = graph.audio.playerFor(Playlists.forLesson(set, set.allLessons[1].id)!!)
        assertEquals(first, graph.audio.current.value)
        second.play()
        idle()
        assertEquals(second, graph.audio.current.value)
        assertFalse(first.state.value.playing)
        graph.audio.clear()
    }
}
