// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.minils.v8y.data.InstalledVocabulary
import de.minils.v8y.data.VocabularyDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Vocabularies are stored in SQLite and read back unchanged. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class VocabularyDatabaseTest {

    private val db = VocabularyDatabase(ApplicationProvider.getApplicationContext<Application>(), "test-vocabularies.db")

    @After
    fun close() = db.close()

    private fun count(table: String, pair: String): Int =
        db.readableDatabase.rawQuery("SELECT COUNT(*) FROM $table WHERE pair = ?", arrayOf(pair)).use {
            it.moveToFirst()
            it.getInt(0)
        }

    @Test
    fun storesAndLoadsAVocabulary() {
        assertTrue(db.list().isEmpty())
        assertFalse(db.install(deRu, "de-ru.json", 5L))

        assertEquals(
            listOf(InstalledVocabulary("de-ru", "Deutsch", "Русский", "de-ru.json", 5L, courses = 26, lessons = 58, words = 870)),
            db.list(),
        )
        // Everything survives the round trip: order, levels, stress marks, examples.
        assertEquals(deRu, db.load("de-ru"))
        assertNull(db.load("xx-yy"))
    }

    @Test
    fun installingTheSamePairReplacesIt() {
        db.install(deRu, "old.json", 1L)
        val smaller = deRu.copy(courses = deRu.courses.take(1))
        assertTrue(db.install(smaller, "https://example.org/de-ru.json", 2L))

        val listed = db.list().single()
        assertEquals("https://example.org/de-ru.json", listed.source)
        assertEquals(1, listed.courses)
        assertEquals(smaller, db.load("de-ru"))
        assertEquals(smaller.allWords.size, count("word", "de-ru"))
    }

    @Test
    fun deletingRemovesAllWordsOfThatVocabularyOnly() {
        db.install(deRu, "a.json", 1L)
        db.install(deRu.copy(pair = "de-ru-2"), "b.json", 2L)

        assertTrue(db.delete("de-ru"))
        assertFalse(db.delete("de-ru"))
        assertEquals(listOf("de-ru-2"), db.list().map { it.pair })
        for (table in listOf("level", "course", "lesson", "word")) assertEquals(table, 0, count(table, "de-ru"))
        assertEquals(870, count("word", "de-ru-2"))
        assertEquals(deRu.copy(pair = "de-ru-2"), db.load("de-ru-2"))
    }
}
