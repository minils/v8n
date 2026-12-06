// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.playback

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import de.minils.v8y.data.CourseSet
import de.minils.v8y.data.Level
import de.minils.v8y.data.Progress
import de.minils.v8y.data.Word

/**
 * The browsable media library, as shown by Android Auto:
 *
 * ```
 * root
 * ├── level:<id>            one tab per level, e.g. "Grundwortschatz (A1–A2)"
 * │   └── course:<id>       courses of the level
 * │       └── lesson:<id>   playable: the lesson's words
 * └── practice              tab, only when there are mistakes
 *     └── review            playable: the words answered wrongly
 * ```
 *
 * When a lesson is played, it becomes a queue of word items ("<playlist id>|<index>"), so
 * "next" and "previous" skip between words.
 */
@OptIn(UnstableApi::class)
class MediaTree(
    private val set: CourseSet,
    private val progress: Progress,
    private val strings: LibraryStrings,
    private val artwork: (String) -> ByteArray? = { null },
    /** Playlist played last; played when a voice search says only "play V8Y". */
    private val lastPlaylistId: String? = null,
) {
    fun root(): MediaItem = browsable(ROOT, set.targetLanguageName, null, null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)

    /** Children of [parentId], or null if there is no such node. */
    fun children(parentId: String): List<MediaItem>? = when {
        parentId == ROOT -> {
            val levels = set.coursesByLevel().map { (level, _) -> levelItem(level) }
            val practice = if (review() != null) listOf(practiceItem()) else emptyList()
            levels + practice
        }
        parentId.startsWith(LEVEL) -> {
            val levelId = parentId.removePrefix(LEVEL)
            set.coursesByLevel().firstOrNull { (level, _) -> levelKey(level) == levelId }?.second?.map(::courseItem)
        }
        parentId.startsWith(COURSE) -> set.course(parentId.removePrefix(COURSE))?.lessons?.mapNotNull { lessonItem(it.id) }
        parentId == PRACTICE -> listOfNotNull(review()?.let(::playlistItem))
        else -> null
    }

    /** The item with [mediaId], or null if there is none. */
    fun item(mediaId: String): MediaItem? = when {
        mediaId == ROOT -> root()
        mediaId == PRACTICE -> if (review() != null) practiceItem() else null
        mediaId.startsWith(LEVEL) -> set.coursesByLevel().firstOrNull { levelKey(it.first) == mediaId.removePrefix(LEVEL) }?.let { levelItem(it.first) }
        mediaId.startsWith(COURSE) -> set.course(mediaId.removePrefix(COURSE))?.let(::courseItem)
        else -> parseWordId(mediaId)?.let { (playlistId, index) ->
            playlist(playlistId)?.let { p -> p.words.getOrNull(index)?.let { wordItem(p, index, it) } }
        } ?: playlist(mediaId)?.let(::playlistItem)
    }

    /** The queue for [playlist]: one playable item per word. */
    fun wordItems(playlist: Playlist): List<MediaItem> = playlist.words.mapIndexed { i, w -> wordItem(playlist, i, w) }

    /**
     * Turns the items a controller wants to play into word items. A lesson or review item
     * becomes the queue of its words; a word item becomes the queue of its playlist, starting
     * at that word. Returns null if nothing could be resolved.
     */
    fun resolve(items: List<MediaItem>, startIndex: Int): MediaItemsWithStartPosition? {
        val chosen = items.getOrNull(startIndex.coerceAtLeast(0)) ?: items.firstOrNull() ?: return null
        val query = chosen.requestMetadata.searchQuery
        if (chosen.mediaId.isEmpty() && query != null) {
            // Voice search ("play fruit and vegetables on V8Y").
            val found = searchPlaylist(query) ?: return null
            return MediaItemsWithStartPosition(wordItems(found), 0, androidx.media3.common.C.TIME_UNSET)
        }
        val word = parseWordId(chosen.mediaId)
        val playlist = playlist(word?.first ?: chosen.mediaId) ?: return null
        val start = (word?.second ?: 0).coerceIn(0, playlist.words.lastIndex)
        return MediaItemsWithStartPosition(wordItems(playlist), start, androidx.media3.common.C.TIME_UNSET)
    }

    /**
     * The best playlist for a spoken query: a matching lesson, the first unfinished lesson of a
     * matching course, the mistakes, or (for an empty query) the last or next unfinished lesson.
     */
    fun searchPlaylist(query: String): Playlist? {
        val q = normalize(query)
        if (q.isEmpty()) return lastPlaylistId?.let(::playlist) ?: firstOpenLesson(set.allLessons.map { it.id })
        if (normalize(strings.review).let { it.contains(q) || q.contains(it) } || REVIEW_WORDS.any { q.contains(it) }) {
            review()?.let { return it }
        }
        set.allLessons.firstOrNull { matches(it.title, q) }?.let { return Playlists.forLesson(set, it.id) }
        set.courses.firstOrNull { matches(it.title, q) }?.let { course -> return firstOpenLesson(course.lessons.map { it.id }) }
        return null
    }

    /** Lessons matching a search typed in Android Auto. */
    fun search(query: String): List<MediaItem> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        val courseIds = set.courses.filter { matches(it.title, q) }.map { it.id }.toSet()
        return set.courses.flatMap { course ->
            course.lessons.filter { course.id in courseIds || matches(it.title, q) }
        }.mapNotNull { lessonItem(it.id) }
    }

    private fun firstOpenLesson(lessonIds: List<String>): Playlist? {
        val id = lessonIds.firstOrNull { !progress.isCompleted(it) } ?: lessonIds.firstOrNull() ?: return null
        return Playlists.forLesson(set, id)
    }

    private fun matches(title: String, q: String): Boolean {
        val t = normalize(title)
        return t.contains(q) || (q.length > 3 && q.contains(t))
    }

    private fun normalize(text: String) = text.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    fun playlist(id: String): Playlist? = Playlists.resolve(id, set, progress, strings)

    private fun review(): Playlist? = Playlists.review(set, progress, strings)

    private fun levelKey(level: Level?): String = level?.id ?: OTHER_LEVEL

    private fun levelItem(level: Level?): MediaItem =
        browsable(LEVEL + levelKey(level), level?.title ?: strings.courses, null, null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)

    private fun practiceItem(): MediaItem =
        browsable(PRACTICE, strings.practice, null, null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)

    private fun courseItem(course: de.minils.v8y.data.Course): MediaItem {
        val words = course.lessons.sumOf { it.words.size }
        return browsable(COURSE + course.id, course.title, strings.words(words), course.icon, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
    }

    private fun lessonItem(lessonId: String): MediaItem? = Playlists.forLesson(set, lessonId)?.let(::playlistItem)

    private fun playlistItem(playlist: Playlist): MediaItem {
        val extras = Bundle()
        playlist.lessonId?.let { lessonId ->
            extras.putInt(
                MediaConstants.EXTRAS_KEY_COMPLETION_STATUS,
                if (progress.isCompleted(lessonId)) MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_FULLY_PLAYED
                else MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_NOT_PLAYED,
            )
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(playlist.title)
            .setSubtitle(subtitle(playlist))
            .setArtist(subtitle(playlist))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
            .setExtras(extras)
            .withArtwork(playlist.icon)
            .build()
        return MediaItem.Builder().setMediaId(playlist.id).setMediaMetadata(metadata).build()
    }

    private fun subtitle(playlist: Playlist): String =
        if (playlist.lessonId != null) "${playlist.subtitle} · ${strings.words(playlist.words.size)}" else playlist.subtitle

    private fun wordItem(playlist: Playlist, index: Int, word: Word): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(word.targetDisplay)
            .setArtist(word.base)
            .setSubtitle(word.base)
            .setDescription("${word.exampleTarget} — ${word.exampleBase}")
            .setAlbumTitle(playlist.title)
            .setAlbumArtist(playlist.subtitle)
            .setTrackNumber(index + 1)
            .setTotalTrackCount(playlist.words.size)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MIXED)
            .withArtwork(playlist.icon)
            .build()
        return MediaItem.Builder().setMediaId(wordId(playlist.id, index)).setMediaMetadata(metadata).build()
    }

    private fun browsable(id: String, title: String, subtitle: String?, icon: String?, type: Int): MediaItem {
        val extras = Bundle().apply {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(type)
            .setExtras(extras)
            .apply { if (icon != null) withArtwork(icon) }
            .build()
        return MediaItem.Builder().setMediaId(id).setMediaMetadata(metadata).build()
    }

    private fun MediaMetadata.Builder.withArtwork(icon: String): MediaMetadata.Builder {
        artwork(icon)?.let { setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER) }
        return this
    }

    companion object {
        const val ROOT = "root"
        const val PRACTICE = "practice"
        private const val LEVEL = "level:"
        private const val COURSE = "course:"
        private const val OTHER_LEVEL = "*"
        private const val WORD_SEPARATOR = '|'
        private val REVIEW_WORDS = listOf("fehler", "mistake", "review", "wiederhol")

        fun wordId(playlistId: String, index: Int) = "$playlistId$WORD_SEPARATOR$index"

        /** Splits a word item id into playlist id and word index. */
        fun parseWordId(mediaId: String): Pair<String, Int>? {
            val sep = mediaId.lastIndexOf(WORD_SEPARATOR)
            if (sep <= 0) return null
            val index = mediaId.substring(sep + 1).toIntOrNull() ?: return null
            return mediaId.substring(0, sep) to index
        }
    }
}
