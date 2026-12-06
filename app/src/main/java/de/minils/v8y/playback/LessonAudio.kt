// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.playback

import android.content.SharedPreferences
import de.minils.v8y.data.Settings
import de.minils.v8y.lesson.ListenPlayer
import de.minils.v8y.tts.Speaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Owns the lesson audio of the whole app.
 *
 * At most one [ListenPlayer] is active ([current]); the media session (notification, Android
 * Auto) and the mini player show and control that one. A lesson screen gets its own player
 * from [playerFor], which becomes the active one as soon as it starts playing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LessonAudio(
    private val scope: CoroutineScope,
    private val speaker: Speaker,
    private val locales: () -> Pair<Locale, Locale>,
    private val settings: () -> Settings,
    private val nextPlaylist: (Playlist) -> Playlist?,
    private val prefs: SharedPreferences,
) {
    private val _current = MutableStateFlow<ListenPlayer?>(null)
    val current: StateFlow<ListenPlayer?> = _current.asStateFlow()

    /** True while the active player is speaking. */
    val playing: Flow<Boolean> =
        current.flatMapLatest { p -> p?.state?.map { it.playing } ?: flowOf(false) }.distinctUntilChanged()

    /**
     * Playlist that is visible on screen right now. When it ends, the lesson continues with
     * its quiz in the app, so playback does not move on to the next lesson by itself.
     */
    var visiblePlaylistId: String? = null

    init {
        scope.launch {
            current.flatMapLatest { p -> p?.state?.map { p.playlist.id to it.index } ?: emptyFlow() }
                .distinctUntilChanged()
                .collect { (id, index) -> prefs.edit().putString(KEY_PLAYLIST, id).putInt(KEY_INDEX, index).apply() }
        }
    }

    /** The active player if it plays [playlist], otherwise a new player that is not active yet. */
    fun playerFor(playlist: Playlist): ListenPlayer =
        _current.value?.takeIf { it.playlist == playlist } ?: create(playlist)

    /** Makes [playlist] the active playlist, positioned at [startIndex] but not playing. */
    fun load(playlist: Playlist, startIndex: Int): ListenPlayer {
        val player = _current.value?.takeIf { it.playlist == playlist } ?: create(playlist).also(::activate)
        player.jumpTo(startIndex)
        return player
    }

    fun pause() {
        _current.value?.pause()
    }

    /** Stops playback and removes the active playlist (this also removes the notification). */
    fun clear() {
        _current.value?.pause()
        _current.value = null
    }

    /** Playlist id and word index that were played last. */
    fun lastPosition(): Pair<String, Int>? {
        val id = prefs.getString(KEY_PLAYLIST, null) ?: return null
        return id to prefs.getInt(KEY_INDEX, 0)
    }

    private fun create(playlist: Playlist): ListenPlayer {
        val (target, base) = locales()
        return ListenPlayer(playlist, scope, speaker, target, base, settings, onPlay = ::activate, onFinished = ::finished)
    }

    private fun activate(player: ListenPlayer) {
        val old = _current.value
        if (old === player) return
        old?.pause()
        _current.value = player
    }

    private fun finished(player: ListenPlayer) {
        if (player !== _current.value || !settings().continuePlayback) return
        if (player.playlist.id == visiblePlaylistId) return
        val next = nextPlaylist(player.playlist) ?: return
        // Posted, so the finished player's coroutine completes before it is replaced.
        scope.launch(Dispatchers.Main) {
            if (_current.value !== player) return@launch
            load(next, 0).play()
        }
    }

    private companion object {
        const val KEY_PLAYLIST = "playlist"
        const val KEY_INDEX = "index"
    }
}
