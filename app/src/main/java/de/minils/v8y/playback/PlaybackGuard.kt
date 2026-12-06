// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Keeps lesson audio well-behaved while it plays:
 * - requests audio focus and pauses when another app (navigation, phone call) takes it,
 *   resuming after a short interruption;
 * - pauses when headphones are unplugged;
 * - holds a partial wake lock, so the pauses between spoken parts are not stretched by
 *   the CPU going to sleep while the screen is off.
 */
class PlaybackGuard(
    context: Context,
    private val onPause: () -> Unit,
    private val onResume: () -> Unit,
) {
    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val wakeLock = appContext.getSystemService(PowerManager::class.java)
        ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "v8y:lesson-audio")
        ?.apply { setReferenceCounted(false) }

    private var holdsFocus = false
    private var resumeOnGain = false
    private var noisyRegistered = false

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        // Speech is hard to follow when ducked, so pause instead.
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener(::onFocusChange, handler)
        .build()

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) onPause()
        }
    }

    fun onPlayingChanged(playing: Boolean) {
        if (playing) {
            resumeOnGain = false
            if (!holdsFocus) {
                val result = audioManager?.requestAudioFocus(focusRequest) ?: AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                holdsFocus = result != AudioManager.AUDIOFOCUS_REQUEST_FAILED
                if (!holdsFocus) {
                    Log.i(TAG, "Audio focus denied")
                    handler.post(onPause)
                }
            }
            wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MS)
            if (!noisyRegistered) {
                ContextCompat.registerReceiver(
                    appContext, noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                noisyRegistered = true
            }
        } else {
            if (wakeLock?.isHeld == true) wakeLock.release()
            if (noisyRegistered) {
                runCatching { appContext.unregisterReceiver(noisyReceiver) }
                noisyRegistered = false
            }
            // After a short interruption focus is kept, so playback can resume on its return.
            if (holdsFocus && !resumeOnGain) {
                audioManager?.abandonAudioFocusRequest(focusRequest)
                holdsFocus = false
            }
        }
    }

    private fun onFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnGain = false
                onPause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (holdsFocus) {
                    resumeOnGain = true
                    onPause()
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> if (resumeOnGain) {
                resumeOnGain = false
                onResume()
            }
        }
    }

    private companion object {
        const val TAG = "PlaybackGuard"
        /** Safety net; the lock is released as soon as playback pauses. */
        const val WAKE_LOCK_TIMEOUT_MS = 3 * 60 * 60 * 1000L
    }
}
