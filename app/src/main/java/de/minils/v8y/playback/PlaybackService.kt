// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionError
import de.minils.v8y.MainActivity
import de.minils.v8y.graph
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Media session for the lesson audio. It provides the media notification (play/pause and
 * skipping words while the app is in the background) and the browsable library that
 * Android Auto shows. Media3 moves the service to the foreground while audio plays.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null
    private val scope = MainScope()

    override fun onCreate() {
        super.onCreate()
        val graph = application.graph
        val openApp = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_SHOW_PLAYING)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val librarySession = MediaLibrarySession.Builder(this, TtsSessionPlayer(graph), LibraryCallback())
            .setSessionActivity(
                PendingIntent.getActivity(this, 0, openApp, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
            .build()
        session = librarySession

        // Lesson ticks and the "practice" tab depend on the progress.
        scope.launch {
            graph.progress
                .map { it.lessons.keys to it.mistakes.keys }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    librarySession.notifyChildrenChanged(MediaTree.ROOT, Int.MAX_VALUE, null)
                    librarySession.notifyChildrenChanged(MediaTree.PRACTICE, Int.MAX_VALUE, null)
                }
        }
        // The whole library changes when a vocabulary is installed, deleted or chosen.
        scope.launch {
            graph.courseSet.drop(1).collect {
                librarySession.notifyChildrenChanged(MediaTree.ROOT, Int.MAX_VALUE, null)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep running while a lesson plays, like a music player; otherwise go away with the app.
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private fun <T> paged(items: List<T>, page: Int, pageSize: Int): List<T> {
        if (page < 0 || pageSize <= 0) return items
        val from = page.toLong() * pageSize
        return if (from >= items.size) emptyList() else items.drop(from.toInt()).take(pageSize)
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        private val tree get() = application.graph.mediaTree()

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(LibraryResult.ofItem(tree.root(), params))

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val item = tree.item(mediaId)
            return Futures.immediateFuture(
                if (item != null) LibraryResult.ofItem(item, null) else LibraryResult.ofError(SessionError.ERROR_BAD_VALUE),
            )
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val children = tree.children(parentId)
                ?: return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(paged(children, page, pageSize)), params))
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> {
            session.notifySearchResultChanged(browser, query, tree.search(query).size, params)
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(paged(tree.search(query), page, pageSize)), params))

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> =
            Futures.immediateFuture(tree.resolve(mediaItems, 0)?.mediaItems ?: mediaItems)

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaItemsWithStartPosition> = Futures.immediateFuture(
            tree.resolve(mediaItems, startIndex) ?: MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs),
        )

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaItemsWithStartPosition> {
            val (playlistId, index) = application.graph.audio.lastPosition()
                ?: return Futures.immediateFailedFuture(UnsupportedOperationException("nothing played yet"))
            val resumed = tree.resolve(listOf(MediaItem.Builder().setMediaId(MediaTree.wordId(playlistId, index)).build()), 0)
                ?: return Futures.immediateFailedFuture(UnsupportedOperationException("playlist no longer exists"))
            return Futures.immediateFuture(resumed)
        }
    }
}
