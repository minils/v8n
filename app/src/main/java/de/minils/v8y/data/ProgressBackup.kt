// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.data

import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * File format for exporting and importing the learning progress (completed lessons and
 * mistakes) of all language pairs, e.g. to move it to another device.
 *
 * ```json
 * {
 *   "format": "v8y-progress",
 *   "formatVersion": 1,
 *   "appVersion": "0.5.0",
 *   "exportedAt": 1765000000000,
 *   "pairs": { "de-ru": { "lessons": { … }, "mistakes": { … } } }
 * }
 * ```
 */
@Serializable
data class ProgressBackup(
    /** Always [FORMAT]; identifies the file. */
    val format: String,
    val formatVersion: Int,
    val appVersion: String = "",
    /** Export time in milliseconds since the epoch. */
    val exportedAt: Long = 0,
    /** Progress per language pair, e.g. "de-ru". */
    val pairs: Map<String, Progress> = emptyMap(),
) {
    companion object {
        const val FORMAT = "v8y-progress"
        const val FORMAT_VERSION = 1

        private val json = Json {
            prettyPrint = true
            encodeDefaults = true
            ignoreUnknownKeys = true
        }

        fun create(appVersion: String, exportedAt: Long, pairs: Map<String, Progress>) =
            ProgressBackup(FORMAT, FORMAT_VERSION, appVersion, exportedAt, pairs)

        fun encode(backup: ProgressBackup): String = json.encodeToString(serializer(), backup)

        /** Parses and checks a backup file. */
        fun decode(text: String): ProgressBackup {
            val backup = try {
                json.decodeFromString(serializer(), text)
            } catch (e: SerializationException) {
                throw BackupException(BackupException.Reason.INVALID, e)
            } catch (e: IllegalArgumentException) {
                throw BackupException(BackupException.Reason.INVALID, e)
            }
            if (backup.format != FORMAT) throw BackupException(BackupException.Reason.NOT_A_BACKUP)
            if (backup.formatVersion > FORMAT_VERSION) throw BackupException(BackupException.Reason.TOO_NEW)
            return backup
        }
    }
}

class BackupException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
    enum class Reason {
        /** Not JSON, or JSON of the wrong shape. */
        INVALID,
        /** Valid JSON, but not a progress backup. */
        NOT_A_BACKUP,
        /** Written by a newer app version with a newer format. */
        TOO_NEW,
        /** Contains no progress for any of the bundled courses. */
        EMPTY,
        /** The file could not be read or written. */
        IO,
    }
}

/**
 * Progress of one language pair as it will be imported. Lessons and words that do not exist
 * in the bundled courses (e.g. from another app version) are left out and counted.
 */
data class PairImport(val pair: String, val progress: Progress, val skipped: Int)

/** Restricts [progress] to the lessons and words of [set]. */
fun importablePart(pair: String, progress: Progress, set: CourseSet): PairImport {
    val lessonIds = set.allLessons.mapTo(HashSet()) { it.id }
    val wordIds = set.allWords.mapTo(HashSet()) { it.id }
    val lessons = progress.lessons.filterKeys { it in lessonIds }
    val mistakes = progress.mistakes.filterKeys { it in wordIds }
    val skipped = progress.lessons.size - lessons.size + progress.mistakes.size - mistakes.size
    return PairImport(pair, Progress(lessons, mistakes), skipped)
}
