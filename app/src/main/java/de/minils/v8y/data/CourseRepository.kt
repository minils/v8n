// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.data

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.InputStream

/** Why a vocabulary could not be loaded. */
class VocabularyException(val reason: Reason, message: String? = null, cause: Throwable? = null) :
    Exception(message ?: reason.name, cause) {
    enum class Reason {
        /** Not JSON at all. */
        INVALID_JSON,

        /** JSON, but not a vocabulary (missing fields, duplicate ids, invalid pair, ...). */
        NOT_A_VOCABULARY,

        /** Written for a newer app version. */
        TOO_NEW,

        /** A vocabulary without words. */
        EMPTY,

        /** Larger than [CourseRepository.MAX_BYTES]. */
        TOO_LARGE,

        /** The text is not a usable http(s) address. */
        BAD_URL,

        /** The download failed (network, HTTP error). */
        DOWNLOAD,

        /** The file could not be read. */
        READ,
    }
}

/**
 * The installed vocabularies. They are loaded at run time (from a file or a URL), checked
 * with [read] and stored in the [VocabularyDatabase]; complete [CourseSet]s are cached.
 */
class CourseRepository(private val db: VocabularyDatabase) {

    private val cache = mutableMapOf<String, CourseSet>()

    @Synchronized
    fun installed(): List<InstalledVocabulary> = db.list()

    /** The vocabulary [pair], or null if it is not installed. */
    @Synchronized
    fun load(pair: String): CourseSet? = cache[pair] ?: db.load(pair)?.also { cache[pair] = it }

    /** Stores [set] (checked with [read]); returns true if it replaced a vocabulary with the same pair. */
    @Synchronized
    fun install(set: CourseSet, source: String, now: Long = System.currentTimeMillis()): Boolean {
        cache.remove(set.pair)
        return db.install(set, source, now)
    }

    @Synchronized
    fun delete(pair: String): Boolean {
        cache.remove(pair)
        return db.delete(pair)
    }

    companion object {
        /** Newest vocabulary format this app understands. */
        const val FORMAT_VERSION = 1

        /** Vocabularies are a few hundred kilobytes; anything much larger is not one. */
        const val MAX_BYTES = 20 * 1024 * 1024

        /** Pairs end up in file names (progress-<pair>.json), so only simple ids are allowed. */
        private val PAIR = Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")

        private val json = Json { ignoreUnknownKeys = true }

        /** Parses a vocabulary without checking it. */
        fun parse(text: String): CourseSet = json.decodeFromString(CourseSet.serializer(), text)

        /** Parses and checks a vocabulary file. Throws [VocabularyException] if it cannot be used. */
        fun read(text: String): CourseSet {
            val element = try {
                json.parseToJsonElement(text)
            } catch (e: SerializationException) {
                throw VocabularyException(VocabularyException.Reason.INVALID_JSON, cause = e)
            }
            // kotlinx.serialization reads a bare word as a literal; no JSON file a user picks is one.
            if (element is JsonPrimitive) throw VocabularyException(VocabularyException.Reason.INVALID_JSON, "not a document")
            if (element !is JsonObject) throw VocabularyException(VocabularyException.Reason.NOT_A_VOCABULARY, "not an object")
            val set = try {
                json.decodeFromJsonElement(CourseSet.serializer(), element)
            } catch (e: SerializationException) {
                // A newer format may have changed the structure; say so rather than "invalid".
                if (formatVersionOf(element) > FORMAT_VERSION) throw VocabularyException(VocabularyException.Reason.TOO_NEW)
                throw VocabularyException(VocabularyException.Reason.NOT_A_VOCABULARY, e.message, e)
            } catch (e: IllegalArgumentException) {
                throw VocabularyException(VocabularyException.Reason.NOT_A_VOCABULARY, e.message, e)
            }
            check(set)
            return set
        }

        /** Reads a vocabulary file of at most [MAX_BYTES] from [stream] as UTF-8 text. */
        fun readText(stream: InputStream): String {
            val bytes = readAtMost(stream, MAX_BYTES) ?: throw VocabularyException(VocabularyException.Reason.TOO_LARGE)
            return bytes.toString(Charsets.UTF_8).removePrefix("﻿")
        }

        private fun formatVersionOf(element: JsonObject): Int =
            element["formatVersion"]?.toString()?.toIntOrNull() ?: 0

        private fun check(set: CourseSet) {
            fun invalid(message: String): Nothing = throw VocabularyException(VocabularyException.Reason.NOT_A_VOCABULARY, message)

            if (set.formatVersion > FORMAT_VERSION) throw VocabularyException(VocabularyException.Reason.TOO_NEW)
            if (set.formatVersion < 1) invalid("formatVersion ${set.formatVersion}")
            if (!PAIR.matches(set.pair)) invalid("pair '${set.pair}'")
            if (set.baseLanguage.isBlank() || set.targetLanguage.isBlank()) invalid("languages missing")
            if (set.baseLanguageName.isBlank() || set.targetLanguageName.isBlank()) invalid("language names missing")
            if (set.allWords.isEmpty()) throw VocabularyException(VocabularyException.Reason.EMPTY)

            fun unique(kind: String, ids: List<String>) {
                if (ids.any { it.isBlank() }) invalid("empty $kind id")
                val dupes = ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
                if (dupes.isNotEmpty()) invalid("duplicate $kind ids: ${dupes.take(5)}")
            }
            unique("level", set.levels.map { it.id })
            unique("course", set.courses.map { it.id })
            unique("lesson", set.allLessons.map { it.id })
            unique("word", set.allWords.map { it.id })
            for (w in set.allWords) {
                if (w.target.isBlank() || w.base.isBlank()) invalid("word ${w.id} incomplete")
            }
        }
    }
}

/** Reads [stream] completely, or returns null if it is longer than [limit] bytes. */
fun readAtMost(stream: InputStream, limit: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = stream.read(buffer)
        if (n < 0) return out.toByteArray()
        out.write(buffer, 0, n)
        if (out.size() > limit) return null
    }
}
