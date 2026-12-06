// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.minils.v8y.ui.LICENSE_ASSETS
import de.minils.v8y.ui.readLicenseTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The licence files are bundled into the app and shown from the settings screen. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "de")
class LicensesTest {

    @get:Rule(order = 0)
    val vocabularyRule = VocabularyRule()

    @get:Rule(order = 1)
    val serviceRule = PlaybackServiceRule()

    @get:Rule(order = 2)
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun licenceFilesAreBundled() {
        val texts = readLicenseTexts(ApplicationProvider.getApplicationContext())
        assertEquals(LICENSE_ASSETS.size, texts.size)
        assertTrue(texts.any { "Apache License" in it && "Version 2.0, January 2004" in it })
        assertTrue(texts.any { "Attribution-ShareAlike 4.0 International" in it })
        assertTrue(texts.any { "OpenRussian" in it && "CC BY-SA 4.0" in it })
    }

    @Test
    fun settingsShowTheLicences() {
        val vm = ViewModelProvider(rule.activity)[AppViewModel::class.java]
        rule.runOnIdle { vm.open(Screen.Settings) }
        rule.onNodeWithText("Apache License 2.0", substring = true).performScrollTo()
        rule.onNodeWithText("Lizenzen").performScrollTo().performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodes(hasText("Version 2.0, January 2004", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Schließen").performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodes(hasText("Version 2.0, January 2004", substring = true)).fetchSemanticsNodes().isEmpty())
    }
}
