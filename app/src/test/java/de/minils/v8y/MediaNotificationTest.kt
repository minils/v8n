// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import android.app.Notification
import android.app.NotificationManager
import android.os.Looper
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** Playing a lesson shows a media notification with the current word. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "de")
class MediaNotificationTest {

    @get:Rule(order = 0)
    val vocabularyRule = VocabularyRule()

    @get:Rule(order = 1)
    val serviceRule = PlaybackServiceRule()

    @get:Rule(order = 2)
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun playingLessonShowsNotification() {
        val vm = ViewModelProvider(rule.activity)[AppViewModel::class.java]
        rule.runOnIdle { vm.openLesson("food.2") }
        rule.onNodeWithContentDescription("Abspielen").performClick()
        val player = vm.nowPlaying.value!!

        val notifications = shadowOf(rule.activity.getSystemService(NotificationManager::class.java))
        fun mediaNotification(): Notification? =
            notifications.allNotifications.firstOrNull() ?: shadowOf(serviceRule.service).lastForegroundNotification
        // Artwork is decoded on a background thread, so let real time pass as well.
        repeat(50) {
            serviceRule.deliverStartRequests()
            if (mediaNotification() == null) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
                Thread.sleep(50)
            }
        }
        val notification = mediaNotification()
        assertNotNull("no media notification", notification)
        assertEquals(Notification.CATEGORY_TRANSPORT, notification!!.category)
        assertEquals(player.words[0].targetDisplay, notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals(player.words[0].base, notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }
}
