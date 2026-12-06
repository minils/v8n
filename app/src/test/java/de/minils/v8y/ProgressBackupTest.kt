// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import de.minils.v8y.data.BackupException
import de.minils.v8y.data.CourseRepository
import de.minils.v8y.data.Progress
import de.minils.v8y.data.ProgressBackup
import de.minils.v8y.data.importablePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class ProgressBackupTest {

    private val set = CourseRepository.parse(File("src/main/assets/courses/de-ru.json").readText())

    private val progress = Progress()
        .withLessonResult(set.allLessons[0].id, 13, 15, 1_000L)
        .withLessonResult(set.allLessons[5].id, 15, 15, 2_000L)
        .withAnswer(set.allWords[3].id, correct = false, now = 3_000L)
        .withAnswer(set.allWords[40].id, correct = false, now = 4_000L)

    private fun reasonOf(text: String): BackupException.Reason {
        try {
            ProgressBackup.decode(text)
        } catch (e: BackupException) {
            return e.reason
        }
        fail("accepted: $text")
        error("unreachable")
    }

    @Test
    fun roundTrip() {
        val backup = ProgressBackup.create("0.5.0", 123L, mapOf("de-ru" to progress))
        val text = ProgressBackup.encode(backup)
        assertTrue(text, text.contains("\"format\": \"v8y-progress\""))
        assertEquals(backup, ProgressBackup.decode(text))
    }

    @Test
    fun rejectsOtherFiles() {
        assertEquals(BackupException.Reason.INVALID, reasonOf("not json"))
        assertEquals(BackupException.Reason.INVALID, reasonOf("{}"))
        assertEquals(BackupException.Reason.INVALID, reasonOf("[1, 2]"))
        assertEquals(BackupException.Reason.NOT_A_BACKUP, reasonOf("""{"format": "something-else", "formatVersion": 1}"""))
        assertEquals(BackupException.Reason.TOO_NEW, reasonOf("""{"format": "v8y-progress", "formatVersion": 99}"""))
    }

    @Test
    fun acceptsUnknownFieldsFromLaterVersions() {
        val text = """{"format": "v8y-progress", "formatVersion": 1, "somethingNew": true,
            "pairs": {"de-ru": {"lessons": {}, "mistakes": {}, "extra": 1}}}"""
        assertEquals(Progress(), ProgressBackup.decode(text).pairs["de-ru"])
    }

    @Test
    fun unknownLessonsAndWordsAreSkipped() {
        val withUnknown = progress
            .withLessonResult("gone.1", 10, 15, 5_000L)
            .withAnswer("gone.word", correct = false, now = 6_000L)
        val import = importablePart("de-ru", withUnknown, set)
        assertEquals(progress, import.progress)
        assertEquals(2, import.skipped)
    }
}
