// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import de.minils.v8y.data.Progress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressTest {

    @Test
    fun wrongAnswerMarksWord() {
        val p = Progress().withAnswer("w", correct = false, now = 1)
        assertEquals(1, p.mistakes["w"]!!.wrongCount)
    }

    @Test
    fun correctAnswerForUnknownWordChangesNothing() {
        val p = Progress().withAnswer("w", correct = true, now = 1)
        assertTrue(p.mistakes.isEmpty())
    }

    @Test
    fun wordLeavesListAfterTwoCorrectAnswersInARow() {
        var p = Progress().withAnswer("w", false, 1)
        p = p.withAnswer("w", true, 2)
        assertTrue("w" in p.mistakes)
        p = p.withAnswer("w", true, 3)
        assertFalse("w" in p.mistakes)
    }

    @Test
    fun wrongAnswerResetsStreak() {
        var p = Progress().withAnswer("w", false, 1)
        p = p.withAnswer("w", true, 2)
        p = p.withAnswer("w", false, 3)
        assertEquals(0, p.mistakes["w"]!!.correctStreak)
        assertEquals(2, p.mistakes["w"]!!.wrongCount)
        p = p.withAnswer("w", true, 4)
        assertTrue("w" in p.mistakes)
    }

    @Test
    fun mistakesAreOrderedByDifficulty() {
        var p = Progress()
        p = p.withAnswer("easy", false, 1)
        p = p.withAnswer("hard", false, 2)
        p = p.withAnswer("hard", false, 3)
        p = p.withAnswer("recent", false, 10)
        assertEquals(listOf("hard", "recent", "easy"), p.mistakeIdsByPriority())
    }

    @Test
    fun lessonResultKeepsBestScore() {
        var p = Progress().withLessonResult("l1", correct = 12, total = 15, now = 1)
        p = p.withLessonResult("l1", correct = 9, total = 15, now = 2)
        val r = p.lessons["l1"]!!
        assertEquals(12, r.bestCorrect)
        assertEquals(2, r.timesPlayed)
        assertTrue(p.isCompleted("l1"))
    }
}
