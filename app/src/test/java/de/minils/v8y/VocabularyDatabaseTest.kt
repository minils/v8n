// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import android.app.Application
import android.database.sqlite.SQLiteDatabase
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
            listOf(
                InstalledVocabulary(
                    pair = "de-ru",
                    baseLanguage = "de",
                    targetLanguage = "ru",
                    baseLanguageName = "Deutsch",
                    targetLanguageName = "Russisch",
                    version = deRu.version,
                    license = "CC-BY-SA-4.0",
                    source = "de-ru.json",
                    installedAt = 5L,
                    courses = deRu.courses.size,
                    lessons = deRu.allLessons.size,
                    words = deRu.allWords.size,
                ),
            ),
            db.list(),
        )
        // Everything survives the round trip: order, levels, stress marks, examples.
        assertEquals(deRu, db.load("de-ru"))
        assertNull(db.load("xx-yy"))
    }

    @Test
    fun migratesADatabaseOfSchemaVersionOne() {
        db.close()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val name = "schema-1.db"
        app.deleteDatabase(name)
        // The schema of app version 0.6.0, with one vocabulary of format 1.
        SQLiteDatabase.openOrCreateDatabase(app.getDatabasePath(name).apply { parentFile?.mkdirs() }, null).use { old ->
            old.execSQL(
                """CREATE TABLE vocabulary (pair TEXT PRIMARY KEY NOT NULL, format_version INTEGER NOT NULL,
                   base_language TEXT NOT NULL, target_language TEXT NOT NULL, base_language_name TEXT NOT NULL,
                   target_language_name TEXT NOT NULL, attribution TEXT NOT NULL, source TEXT NOT NULL,
                   installed_at INTEGER NOT NULL)""",
            )
            old.execSQL(
                """CREATE TABLE level (pair TEXT NOT NULL REFERENCES vocabulary(pair) ON DELETE CASCADE,
                   id TEXT NOT NULL, position INTEGER NOT NULL, title TEXT NOT NULL, PRIMARY KEY (pair, id))""",
            )
            old.execSQL(
                """CREATE TABLE course (pair TEXT NOT NULL REFERENCES vocabulary(pair) ON DELETE CASCADE,
                   id TEXT NOT NULL, position INTEGER NOT NULL, title TEXT NOT NULL, icon TEXT NOT NULL,
                   description TEXT NOT NULL, level TEXT NOT NULL, PRIMARY KEY (pair, id))""",
            )
            old.execSQL(
                """CREATE TABLE lesson (pair TEXT NOT NULL, id TEXT NOT NULL, course_id TEXT NOT NULL,
                   position INTEGER NOT NULL, title TEXT NOT NULL, PRIMARY KEY (pair, id),
                   FOREIGN KEY (pair, course_id) REFERENCES course(pair, id) ON DELETE CASCADE)""",
            )
            old.execSQL(
                """CREATE TABLE word (pair TEXT NOT NULL, id TEXT NOT NULL, lesson_id TEXT NOT NULL, position INTEGER NOT NULL,
                   target TEXT NOT NULL, target_accented TEXT, base TEXT NOT NULL, example_target TEXT NOT NULL,
                   example_base TEXT NOT NULL, pos TEXT NOT NULL, PRIMARY KEY (pair, id),
                   FOREIGN KEY (pair, lesson_id) REFERENCES lesson(pair, id) ON DELETE CASCADE)""",
            )
            old.execSQL("INSERT INTO vocabulary VALUES ('de-ru', 1, 'de', 'ru', 'Deutsch', 'Русский', '', 'old.json', 1)")
            old.execSQL("INSERT INTO course VALUES ('de-ru', 'time', 0, 'Zeit', '🕒', '', '')")
            old.execSQL("INSERT INTO lesson VALUES ('de-ru', 'time.1', 'time', 0, 'Zahlen')")
            old.execSQL("INSERT INTO word VALUES ('de-ru', 'time.odin', 'time.1', 0, 'один', NULL, 'eins', 'a', 'b', 'other')")
            old.version = 1
        }

        VocabularyDatabase(app, name).use { migrated ->
            val listed = migrated.list().single()
            assertEquals(0, listed.version)
            assertEquals("", listed.license)
            assertEquals("Zahlen", migrated.load("de-ru")!!.allLessons.single().title)
            assertEquals(VocabularyDatabase.VERSION, migrated.readableDatabase.version)

            // A new version of the vocabulary replaces the migrated one.
            assertTrue(migrated.install(deRu, "de-ru.json", 2L))
            assertEquals(deRu, migrated.load("de-ru"))
            assertEquals(deRu.version, migrated.list().single().version)
        }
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
        assertEquals(deRu.allWords.size, count("word", "de-ru-2"))
        assertEquals(deRu.copy(pair = "de-ru-2"), db.load("de-ru-2"))
    }
}
