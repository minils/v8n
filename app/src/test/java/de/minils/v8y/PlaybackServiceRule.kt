// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import android.content.ComponentName
import android.content.Intent
import androidx.media3.session.MediaSessionService
import androidx.test.core.app.ApplicationProvider
import de.minils.v8y.playback.PlaybackService
import org.junit.rules.ExternalResource
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController

/**
 * Creates the real [PlaybackService] and lets the app bind it, as the system would.
 * Use it as an outer rule (order 0) around the activity rule.
 */
class PlaybackServiceRule : ExternalResource() {

    lateinit var controller: ServiceController<PlaybackService>
        private set

    val service: PlaybackService get() = controller.get()

    override fun before() {
        val app = ApplicationProvider.getApplicationContext<V8yApp>()
        val component = ComponentName(app, PlaybackService::class.java)
        controller = Robolectric.buildService(PlaybackService::class.java).create()
        val binder = service.onBind(Intent(MediaSessionService.SERVICE_INTERFACE).setComponent(component))
        shadowOf(app).setComponentNameAndServiceForBindService(component, binder)
    }

    /** Delivers pending start requests (startForegroundService) to the service. */
    fun deliverStartRequests() {
        val app = ApplicationProvider.getApplicationContext<V8yApp>()
        while (true) {
            val intent = shadowOf(app).nextStartedService ?: return
            controller.withIntent(intent).startCommand(0, 1)
        }
    }

    override fun after() {
        // Media3 keeps a process-wide registry of sessions; release ours.
        controller.destroy()
    }
}
