// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import androidx.media3.common.MediaItem
import androidx.media3.session.MediaConstants
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.minils.v8y.data.CourseRepository
import de.minils.v8y.data.Progress
import de.minils.v8y.playback.LibraryStrings
import de.minils.v8y.playback.MediaTree
import de.minils.v8y.playback.Playlists
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class MediaTreeTest {

    private val set = CourseRepository.parse(File("src/main/assets/courses/de-ru.json").readText())
    private val strings = LibraryStrings("Kurse", "Üben", "Fehlerwörter anhören", { "$it Wörter" })
    private val firstLesson = set.allLessons.first()

    private fun tree(progress: Progress = Progress()) = MediaTree(set, progress, strings)

    private fun item(id: String) = MediaItem.Builder().setMediaId(id).build()

    @Test
    fun rootHasOneTabPerLevel() {
        val root = tree().children(MediaTree.ROOT)!!
        assertEquals(set.levels.map { it.title }, root.map { it.mediaMetadata.title.toString() })
        assertTrue(root.all { it.mediaMetadata.isBrowsable == true })
    }

    @Test
    fun practiceTabAppearsWithMistakes() {
        val word = set.allWords[3]
        val progress = Progress().withAnswer(word.id, correct = false, now = 1L)
        val root = tree(progress).children(MediaTree.ROOT)!!
        assertEquals(MediaTree.PRACTICE, root.last().mediaId)
        val review = tree(progress).children(MediaTree.PRACTICE)!!.single()
        assertEquals(Playlists.REVIEW, review.mediaId)
        assertTrue(review.mediaMetadata.isPlayable == true)

        val queue = tree(progress).resolve(listOf(review), 0)!!
        assertEquals(listOf(word.targetDisplay), queue.mediaItems.map { it.mediaMetadata.title.toString() })
    }

    @Test
    fun everyLessonIsReachableAndPlayable() {
        val t = tree(Progress().withLessonResult(firstLesson.id, 15, 15, 1L))
        val lessons = t.children(MediaTree.ROOT)!!
            .flatMap { t.children(it.mediaId)!! }
            .flatMap { t.children(it.mediaId)!! }
        assertEquals(set.allLessons.map { Playlists.lessonPlaylistId(it.id) }, lessons.map { it.mediaId })
        assertTrue(lessons.all { it.mediaMetadata.isPlayable == true && it.mediaMetadata.isBrowsable == false })
        lessons.forEach { assertNotNull(it.mediaId, t.item(it.mediaId)) }

        val status = lessons.map { it.mediaMetadata.extras!!.getInt(MediaConstants.EXTRAS_KEY_COMPLETION_STATUS) }
        assertEquals(MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_FULLY_PLAYED, status.first())
        assertEquals(MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_NOT_PLAYED, status.last())
    }

    @Test
    fun lessonBecomesQueueOfWords() {
        val queue = tree().resolve(listOf(item(Playlists.lessonPlaylistId(firstLesson.id))), 0)!!
        assertEquals(15, queue.mediaItems.size)
        assertEquals(0, queue.startIndex)
        assertEquals(firstLesson.words.map { it.targetDisplay }, queue.mediaItems.map { it.mediaMetadata.title.toString() })
        assertEquals(firstLesson.words[0].base, queue.mediaItems[0].mediaMetadata.artist.toString())

        // A single word (e.g. from playback resumption) restores the whole lesson at that word.
        val wordId = MediaTree.wordId(Playlists.lessonPlaylistId(firstLesson.id), 7)
        val resumed = tree().resolve(listOf(item(wordId)), 0)!!
        assertEquals(15, resumed.mediaItems.size)
        assertEquals(7, resumed.startIndex)
        assertEquals(firstLesson.words[7].targetDisplay, tree().item(wordId)!!.mediaMetadata.title.toString())
    }

    @Test
    fun unknownIdsAreRejected() {
        assertNull(tree().children("course:does-not-exist"))
        assertNull(tree().item("lesson:nope"))
        assertNull(tree().resolve(listOf(item("whatever")), 0))
        assertNull(tree().children(MediaTree.PRACTICE)?.firstOrNull())
        assertNull(MediaTree.parseWordId("lesson:food.1"))
        assertEquals("lesson:food.1" to 3, MediaTree.parseWordId("lesson:food.1|3"))
    }

    @Test
    fun playbackContinuesWithTheNextLessonAcrossCourses() {
        val lessons = set.allLessons
        val lastOfFirstCourse = set.courses.first().lessons.last()
        val next = Playlists.next(set, Playlists.forLesson(set, lastOfFirstCourse.id)!!)!!
        assertEquals(Playlists.lessonPlaylistId(set.courses[1].lessons.first().id), next.id)
        assertNull(Playlists.next(set, Playlists.forLesson(set, lessons.last().id)!!))
        assertFalse(Playlists.REVIEW.startsWith("lesson:"))
    }

    @Test
    fun voiceSearchFindsLessonsCoursesAndMistakes() {
        val t = tree()
        assertEquals("lesson:food.2", t.searchPlaylist("Obst und Gemüse")!!.id)
        assertEquals("lesson:${set.course("feelings")!!.lessons.first().id}", t.searchPlaylist("gefühle und beziehungen")!!.id)
        assertEquals(Playlists.lessonPlaylistId(firstLesson.id), t.searchPlaylist("")!!.id)
        assertNull(t.searchPlaylist("Quantenphysik"))
        assertTrue(t.search("essen").isNotEmpty())

        val withMistake = tree(Progress().withAnswer(set.allWords[0].id, correct = false, now = 1L))
        assertEquals(Playlists.REVIEW, withMistake.searchPlaylist("Fehlerwörter")!!.id)

        val voice = MediaItem.Builder()
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("Obst und Gemüse").build())
            .build()
        assertEquals(15, t.resolve(listOf(voice), 0)!!.mediaItems.size)
    }
}
