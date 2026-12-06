// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.playback

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import de.minils.v8y.AppGraph
import de.minils.v8y.lesson.ListenPlayer
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * Exposes the app's lesson audio ([AppGraph.audio]) as a Media3 [Player], so the media
 * session can show it in the notification, on the lock screen and in Android Auto.
 *
 * Every word of the active playlist is one media item: "next" and "previous" skip words.
 * Text-to-speech has no timeline, so items have no duration and cannot be seeked within.
 */
@OptIn(UnstableApi::class, ExperimentalCoroutinesApi::class)
class TtsSessionPlayer(private val graph: AppGraph) : SimpleBasePlayer(Looper.getMainLooper()) {

    private val scope = MainScope()
    private var cachedPlaylist: Playlist? = null
    private var cachedItems: List<MediaItemData> = emptyList()

    init {
        scope.launch {
            graph.audio.current
                .flatMapLatest { player -> player?.state ?: flowOf(null) }
                .collect { invalidateState() }
        }
    }

    private val active: ListenPlayer? get() = graph.audio.current.value

    override fun getState(): State {
        val builder = State.Builder().setAvailableCommands(COMMANDS)
        val player = active ?: return builder.setPlaybackState(Player.STATE_IDLE).build()
        val state = player.state.value
        return builder
            .setPlaylist(itemsFor(player.playlist))
            .setCurrentMediaItemIndex(state.index.coerceIn(0, player.words.lastIndex))
            .setContentPositionMs(0)
            .setPlayWhenReady(state.playing, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            // Never ENDED: "play" after the last word starts the lesson again from the beginning.
            .setPlaybackState(Player.STATE_READY)
            .build()
    }

    private fun itemsFor(playlist: Playlist): List<MediaItemData> {
        if (playlist != cachedPlaylist) {
            cachedItems = graph.mediaTree().wordItems(playlist).map { item ->
                MediaItemData.Builder(item.mediaId)
                    .setMediaItem(item)
                    .setIsSeekable(false)
                    .setIsDynamic(false)
                    .setDurationUs(C.TIME_UNSET)
                    .build()
            }
            cachedPlaylist = playlist
        }
        return cachedItems
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (active == null && playWhenReady) graph.restoreLastPlaylist()
        if (playWhenReady) active?.play() else active?.pause()
        return done()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        graph.restoreLastPlaylist()
        return done()
    }

    override fun handleStop(): ListenableFuture<*> {
        active?.pause()
        return done()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        if (mediaItemIndex != C.INDEX_UNSET) active?.jumpTo(mediaItemIndex)
        return done()
    }

    override fun handleSetMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        val resolved = graph.mediaTree().resolve(mediaItems, if (startIndex == C.INDEX_UNSET) 0 else startIndex)
        val playlistId = resolved?.mediaItems?.firstOrNull()?.mediaId?.let(MediaTree::parseWordId)?.first
        val playlist = playlistId?.let(graph::resolvePlaylist)
        if (playlist != null) graph.audio.load(playlist, resolved.startIndex)
        return done()
    }

    // The queue is always a whole playlist; other edits of the queue are ignored, except
    // clearing it, which stops playback.
    override fun handleAddMediaItems(index: Int, mediaItems: List<MediaItem>): ListenableFuture<*> = done()

    override fun handleMoveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int): ListenableFuture<*> = done()

    override fun handleReplaceMediaItems(fromIndex: Int, toIndex: Int, mediaItems: List<MediaItem>): ListenableFuture<*> = done()

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
        val size = active?.words?.size ?: 0
        if (fromIndex <= 0 && toIndex >= size) graph.audio.clear()
        return done()
    }

    override fun handleRelease(): ListenableFuture<*> {
        scope.cancel()
        return done()
    }

    private fun done(): ListenableFuture<*> = Futures.immediateVoidFuture()

    private companion object {
        val COMMANDS: Player.Commands = Player.Commands.Builder()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_PREPARE,
                Player.COMMAND_STOP,
                Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_MEDIA_ITEM,
                Player.COMMAND_SET_MEDIA_ITEM,
                Player.COMMAND_CHANGE_MEDIA_ITEMS,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_TIMELINE,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_RELEASE,
            )
            .build()
    }
}
