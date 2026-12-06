// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import de.minils.v8y.data.Word
import de.minils.v8y.quiz.QuizEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QuizEngineTest {

    private fun word(id: String, base: String, pos: String = "noun") =
        Word(id = id, target = id, base = base, exampleTarget = "x", exampleBase = "y", pos = pos)

    @Test
    fun questionContainsCorrectAnswerAtCorrectIndex() {
        val words = (1..15).map { word("w$it", "base $it") }
        repeat(50) { seed ->
            val questions = QuizEngine.buildQuestions(words, words, words, Random(seed))
            assertEquals(15, questions.size)
            assertEquals(words.map { it.id }.toSet(), questions.map { it.word.id }.toSet())
            for (q in questions) {
                assertEquals(q.word.id, q.options[q.correctIndex].id)
                assertEquals(4, q.options.distinctBy { it.id }.size)
            }
        }
    }

    @Test
    fun prefersDistractorsWithSamePartOfSpeech() {
        val nouns = (1..5).map { word("n$it", "der Ding $it", "noun") }
        val verbs = (1..5).map { word("v$it", "tun $it", "verb") }
        val all = nouns + verbs
        repeat(20) { seed ->
            val q = QuizEngine.buildQuestion(verbs[0], all, all, Random(seed))
            assertTrue(q.options.all { it.pos == "verb" })
        }
    }

    @Test
    fun skipsDistractorsWithSameTranslation() {
        val target = word("a", "gut")
        val duplicate = word("b", "Gut")
        val others = (1..5).map { word("o$it", "anders $it") }
        repeat(20) { seed ->
            val q = QuizEngine.buildQuestion(target, listOf(duplicate) + others, others, Random(seed))
            assertTrue(q.options.none { it.id == "b" })
        }
    }

    @Test
    fun fallsBackToPoolWhenNeighboursAreTooFew() {
        val target = word("a", "eins", "other")
        val pool = listOf(word("b", "Haus"), word("c", "Baum"), word("d", "Hund"))
        val q = QuizEngine.buildQuestion(target, emptyList(), pool, Random(1))
        assertEquals(4, q.options.size)
    }
}
