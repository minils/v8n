// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** A vocabulary in the database, without its words (for the list in the settings). */
data class InstalledVocabulary(
    val pair: String,
    /** Language code of the learner's language ("from"), e.g. "de". */
    val baseLanguage: String,
    /** Language code of the language being learned ("to"), e.g. "ru". */
    val targetLanguage: String,
    val baseLanguageName: String,
    val targetLanguageName: String,
    /** Content version, see [CourseSet.version]. */
    val version: Int,
    val license: String,
    /** File name or URL the vocabulary was loaded from. */
    val source: String,
    val installedAt: Long,
    val courses: Int,
    val lessons: Int,
    val words: Int,
) {
    val title: String get() = "$baseLanguageName → $targetLanguageName"
}

/**
 * SQLite database of the installed vocabularies. One vocabulary is one [CourseSet], identified
 * by its [CourseSet.pair]; levels, courses, lessons and words are stored in their own tables
 * and removed together with the vocabulary.
 *
 * The schema is versioned ([VERSION]): a change adds a step to [onUpgrade], so databases of
 * older app versions are migrated, and [onCreate] always creates the newest schema.
 */
class VocabularyDatabase(context: Context, name: String? = NAME) :
    SQLiteOpenHelper(context.applicationContext, name, null, VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE vocabulary (
                pair TEXT PRIMARY KEY NOT NULL,
                format_version INTEGER NOT NULL,
                base_language TEXT NOT NULL,
                target_language TEXT NOT NULL,
                base_language_name TEXT NOT NULL,
                target_language_name TEXT NOT NULL,
                attribution TEXT NOT NULL,
                source TEXT NOT NULL,
                installed_at INTEGER NOT NULL,
                content_version INTEGER NOT NULL DEFAULT 0,
                license TEXT NOT NULL DEFAULT ''
            )""",
        )
        db.execSQL(
            """CREATE TABLE level (
                pair TEXT NOT NULL REFERENCES vocabulary(pair) ON DELETE CASCADE,
                id TEXT NOT NULL,
                position INTEGER NOT NULL,
                title TEXT NOT NULL,
                PRIMARY KEY (pair, id)
            )""",
        )
        db.execSQL(
            """CREATE TABLE course (
                pair TEXT NOT NULL REFERENCES vocabulary(pair) ON DELETE CASCADE,
                id TEXT NOT NULL,
                position INTEGER NOT NULL,
                title TEXT NOT NULL,
                icon TEXT NOT NULL,
                description TEXT NOT NULL,
                level TEXT NOT NULL,
                PRIMARY KEY (pair, id)
            )""",
        )
        db.execSQL(
            """CREATE TABLE lesson (
                pair TEXT NOT NULL,
                id TEXT NOT NULL,
                course_id TEXT NOT NULL,
                position INTEGER NOT NULL,
                title TEXT NOT NULL,
                PRIMARY KEY (pair, id),
                FOREIGN KEY (pair, course_id) REFERENCES course(pair, id) ON DELETE CASCADE
            )""",
        )
        db.execSQL(
            """CREATE TABLE word (
                pair TEXT NOT NULL,
                id TEXT NOT NULL,
                lesson_id TEXT NOT NULL,
                position INTEGER NOT NULL,
                target TEXT NOT NULL,
                target_accented TEXT,
                base TEXT NOT NULL,
                example_target TEXT NOT NULL,
                example_base TEXT NOT NULL,
                pos TEXT NOT NULL,
                PRIMARY KEY (pair, id),
                FOREIGN KEY (pair, lesson_id) REFERENCES lesson(pair, id) ON DELETE CASCADE
            )""",
        )
        db.execSQL("CREATE INDEX lesson_by_course ON lesson(pair, course_id)")
        db.execSQL("CREATE INDEX word_by_lesson ON word(pair, lesson_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // One step per schema version; each runs in the upgrade transaction.
        if (oldVersion < 2) {
            // Version 2: content version and licence of vocabularies (vocabulary format 2).
            db.execSQL("ALTER TABLE vocabulary ADD COLUMN content_version INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE vocabulary ADD COLUMN license TEXT NOT NULL DEFAULT ''")
        }
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // A database of a newer app version: its vocabularies can be loaded again.
        for (table in listOf("word", "lesson", "course", "level", "vocabulary")) db.execSQL("DROP TABLE IF EXISTS $table")
        onCreate(db)
    }

    /** All installed vocabularies, ordered by pair. */
    fun list(): List<InstalledVocabulary> = readableDatabase.rawQuery(
        """SELECT v.pair, v.base_language_name, v.target_language_name, v.source, v.installed_at,
                (SELECT COUNT(*) FROM course c WHERE c.pair = v.pair),
                (SELECT COUNT(*) FROM lesson l WHERE l.pair = v.pair),
                (SELECT COUNT(*) FROM word w WHERE w.pair = v.pair),
                v.base_language, v.target_language, v.content_version, v.license
           FROM vocabulary v ORDER BY v.pair""",
        null,
    ).use { c ->
        c.map {
            InstalledVocabulary(
                pair = c.getString(0),
                baseLanguage = c.getString(8),
                targetLanguage = c.getString(9),
                baseLanguageName = c.getString(1),
                targetLanguageName = c.getString(2),
                version = c.getInt(10),
                license = c.getString(11),
                source = c.getString(3),
                installedAt = c.getLong(4),
                courses = c.getInt(5),
                lessons = c.getInt(6),
                words = c.getInt(7),
            )
        }
    }

    /**
     * Stores [set], replacing a vocabulary with the same pair. Returns true if one was replaced.
     * The set must have passed [CourseRepository.read]'s checks (unique ids).
     */
    fun install(set: CourseSet, source: String, installedAt: Long): Boolean {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val replaced = db.delete("vocabulary", "pair = ?", arrayOf(set.pair)) > 0
            db.insertOrThrow(
                "vocabulary", null,
                ContentValues().apply {
                    put("pair", set.pair)
                    put("format_version", set.formatVersion)
                    put("base_language", set.baseLanguage)
                    put("target_language", set.targetLanguage)
                    put("base_language_name", set.baseLanguageName)
                    put("target_language_name", set.targetLanguageName)
                    put("attribution", set.attribution)
                    put("content_version", set.version)
                    put("license", set.license)
                    put("source", source)
                    put("installed_at", installedAt)
                },
            )
            set.levels.forEachIndexed { i, level ->
                db.insertOrThrow(
                    "level", null,
                    ContentValues().apply {
                        put("pair", set.pair)
                        put("id", level.id)
                        put("position", i)
                        put("title", level.title)
                    },
                )
            }
            val word = db.compileStatement(
                """INSERT INTO word (pair, id, lesson_id, position, target, target_accented, base,
                       example_target, example_base, pos) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            )
            set.courses.forEachIndexed { ci, course ->
                db.insertOrThrow(
                    "course", null,
                    ContentValues().apply {
                        put("pair", set.pair)
                        put("id", course.id)
                        put("position", ci)
                        put("title", course.title)
                        put("icon", course.icon)
                        put("description", course.description)
                        put("level", course.level)
                    },
                )
                course.lessons.forEachIndexed { li, lesson ->
                    db.insertOrThrow(
                        "lesson", null,
                        ContentValues().apply {
                            put("pair", set.pair)
                            put("id", lesson.id)
                            put("course_id", course.id)
                            put("position", li)
                            put("title", lesson.title)
                        },
                    )
                    lesson.words.forEachIndexed { wi, w ->
                        word.clearBindings()
                        word.bindString(1, set.pair)
                        word.bindString(2, w.id)
                        word.bindString(3, lesson.id)
                        word.bindLong(4, wi.toLong())
                        word.bindString(5, w.target)
                        if (w.targetAccented != null) word.bindString(6, w.targetAccented) else word.bindNull(6)
                        word.bindString(7, w.base)
                        word.bindString(8, w.exampleTarget)
                        word.bindString(9, w.exampleBase)
                        word.bindString(10, w.pos)
                        word.executeInsert()
                    }
                }
            }
            word.close()
            db.setTransactionSuccessful()
            return replaced
        } finally {
            db.endTransaction()
        }
    }

    /** Reads the complete vocabulary [pair], or null if it is not installed. */
    fun load(pair: String): CourseSet? {
        val db = readableDatabase
        val args = arrayOf(pair)
        val header = db.rawQuery(
            """SELECT format_version, base_language, target_language, base_language_name,
                      target_language_name, attribution, content_version, license FROM vocabulary WHERE pair = ?""",
            args,
        ).use { c ->
            if (!c.moveToFirst()) return null
            Header(c.getInt(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5), c.getInt(6), c.getString(7))
        }

        val levels = db.rawQuery("SELECT id, title FROM level WHERE pair = ? ORDER BY position", args).use { c ->
            c.map { Level(c.getString(0), c.getString(1)) }
        }
        val wordsByLesson = db.rawQuery(
            """SELECT lesson_id, id, target, target_accented, base, example_target, example_base, pos
                 FROM word WHERE pair = ? ORDER BY lesson_id, position""",
            args,
        ).use { c ->
            c.map {
                c.getString(0) to Word(
                    id = c.getString(1),
                    target = c.getString(2),
                    targetAccented = if (c.isNull(3)) null else c.getString(3),
                    base = c.getString(4),
                    exampleTarget = c.getString(5),
                    exampleBase = c.getString(6),
                    pos = c.getString(7),
                )
            }
        }.groupBy({ it.first }, { it.second })
        val lessonsByCourse = db.rawQuery(
            "SELECT course_id, id, title FROM lesson WHERE pair = ? ORDER BY course_id, position",
            args,
        ).use { c ->
            c.map { c.getString(0) to Lesson(c.getString(1), c.getString(2), wordsByLesson[c.getString(1)].orEmpty()) }
        }.groupBy({ it.first }, { it.second })
        val courses = db.rawQuery(
            "SELECT id, title, icon, description, level FROM course WHERE pair = ? ORDER BY position",
            args,
        ).use { c ->
            c.map {
                Course(
                    id = c.getString(0),
                    title = c.getString(1),
                    icon = c.getString(2),
                    description = c.getString(3),
                    level = c.getString(4),
                    lessons = lessonsByCourse[c.getString(0)].orEmpty(),
                )
            }
        }
        return CourseSet(
            formatVersion = header.formatVersion,
            pair = pair,
            baseLanguage = header.baseLanguage,
            targetLanguage = header.targetLanguage,
            baseLanguageName = header.baseLanguageName,
            targetLanguageName = header.targetLanguageName,
            attribution = header.attribution,
            version = header.version,
            license = header.license,
            levels = levels,
            courses = courses,
        )
    }

    /** Removes the vocabulary [pair] with all its words. Returns false if it was not installed. */
    fun delete(pair: String): Boolean = writableDatabase.delete("vocabulary", "pair = ?", arrayOf(pair)) > 0

    private class Header(
        val formatVersion: Int,
        val baseLanguage: String,
        val targetLanguage: String,
        val baseLanguageName: String,
        val targetLanguageName: String,
        val attribution: String,
        val version: Int,
        val license: String,
    )

    private inline fun <T> Cursor.map(row: () -> T): List<T> {
        val out = ArrayList<T>(count)
        while (moveToNext()) out += row()
        return out
    }

    companion object {
        const val NAME = "vocabularies.db"
        /** Schema version; see [onUpgrade]. */
        const val VERSION = 2
    }
}
