// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.playback

import de.minils.v8y.data.CourseSet
import de.minils.v8y.data.Progress
import de.minils.v8y.data.Word

/** A sequence of words that is read aloud: a lesson, or the words answered wrongly. */
data class Playlist(
    /** Stable id, see [Playlists]. */
    val id: String,
    val title: String,
    val subtitle: String,
    /** Emoji used as artwork. */
    val icon: String,
    val words: List<Word>,
) {
    /** The lesson this playlist plays, or null. */
    val lessonId: String? get() = Playlists.lessonIdOf(id)
}

/** Texts used for media items outside the course data. */
data class LibraryStrings(
    val courses: String,
    val practice: String,
    val review: String,
    val words: (Int) -> String,
)

/** Creates playlists from the course data. */
object Playlists {
    const val REVIEW = "review"
    const val REVIEW_MAX_WORDS = 30
    private const val LESSON_PREFIX = "lesson:"
    private const val REVIEW_ICON = "🔁"
    private const val DEFAULT_ICON = "📖"

    fun lessonPlaylistId(lessonId: String) = LESSON_PREFIX + lessonId

    fun lessonIdOf(playlistId: String): String? =
        playlistId.takeIf { it.startsWith(LESSON_PREFIX) }?.removePrefix(LESSON_PREFIX)

    fun forLesson(set: CourseSet, lessonId: String): Playlist? {
        val lesson = set.lesson(lessonId) ?: return null
        if (lesson.words.isEmpty()) return null
        val course = set.courseOfLesson(lessonId)
        return Playlist(
            id = lessonPlaylistId(lessonId),
            title = lesson.title,
            subtitle = course?.title.orEmpty(),
            icon = course?.icon ?: DEFAULT_ICON,
            words = lesson.words,
        )
    }

    /** The words answered wrongly, most urgent first; null if there are none. */
    fun review(set: CourseSet, progress: Progress, strings: LibraryStrings): Playlist? {
        val byId = set.allWords.associateBy { it.id }
        val words = progress.mistakeIdsByPriority().mapNotNull { byId[it] }.take(REVIEW_MAX_WORDS)
        if (words.isEmpty()) return null
        return Playlist(REVIEW, strings.review, strings.words(words.size), REVIEW_ICON, words)
    }

    fun resolve(id: String, set: CourseSet, progress: Progress, strings: LibraryStrings): Playlist? =
        if (id == REVIEW) review(set, progress, strings) else lessonIdOf(id)?.let { forLesson(set, it) }

    /** The playlist that follows [playlist] when playback continues: the next lesson. */
    fun next(set: CourseSet, playlist: Playlist): Playlist? {
        val lessonId = playlist.lessonId ?: return null
        val lessons = set.allLessons
        val index = lessons.indexOfFirst { it.id == lessonId }
        if (index < 0) return null
        return lessons.getOrNull(index + 1)?.let { forLesson(set, it.id) }
    }
}
