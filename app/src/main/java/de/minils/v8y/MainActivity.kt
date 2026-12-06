// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import android.app.SearchManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import de.minils.v8y.playback.PlaybackService
import de.minils.v8y.ui.AppRoot
import de.minils.v8y.ui.V8yTheme
import com.google.common.util.concurrent.ListenableFuture

class MainActivity : ComponentActivity() {

    private val vm: AppViewModel by viewModels()

    /** Keeps the playback service bound while the app is visible, so it can show the notification. */
    private var controller: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            V8yTheme {
                AppRoot(vm)
            }
        }
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        when (intent?.action) {
            ACTION_SHOW_PLAYING -> vm.showPlaying()
            android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH ->
                vm.playFromSearch(intent.getStringExtra(SearchManager.QUERY).orEmpty())
        }
    }

    override fun onStart() {
        super.onStart()
        vm.setAppVisible(true)
        controller = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
    }

    override fun onResume() {
        super.onResume()
        // The user may have installed a voice in the system settings meanwhile.
        vm.checkVoices()
    }

    override fun onStop() {
        super.onStop()
        vm.setAppVisible(false)
        controller?.let(MediaController::releaseFuture)
        controller = null
        // Lesson audio continues in the background; a quiz word being read out does not.
        if (!isChangingConfigurations && vm.nowPlaying.value?.state?.value?.playing != true) vm.speaker.stop()
    }

    companion object {
        /** Opens the lesson that is playing (used by the media notification). */
        const val ACTION_SHOW_PLAYING = "de.minils.v8y.action.SHOW_PLAYING"
    }
}
