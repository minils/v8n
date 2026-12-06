// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.quiz

import de.minils.v8y.data.Word
import kotlin.random.Random

/** One multiple-choice question: a target word and four base-language options. */
data class Question(
    val word: Word,
    val options: List<Word>,
    val correctIndex: Int,
) {
    init {
        require(options[correctIndex].id == word.id) { "correct option must be the asked word" }
    }
}

object QuizEngine {
    const val OPTION_COUNT = 4

    /**
     * Builds one question per word, in random order.
     *
     * Distractors are taken first from [neighbours] (usually the same lesson), then from
     * [pool] (the whole course set). Words with the same part of speech are preferred so
     * that the wrong answers are plausible, and options never repeat a translation.
     */
    fun buildQuestions(
        words: List<Word>,
        neighbours: List<Word>,
        pool: List<Word>,
        random: Random = Random.Default,
        shuffleQuestions: Boolean = true,
    ): List<Question> {
        val ordered = if (shuffleQuestions) words.shuffled(random) else words
        return ordered.map { buildQuestion(it, neighbours, pool, random) }
    }

    fun buildQuestion(word: Word, neighbours: List<Word>, pool: List<Word>, random: Random): Question {
        val distractors = pickDistractors(word, neighbours, pool, OPTION_COUNT - 1, random)
        val options = (distractors + word).shuffled(random)
        return Question(word, options, options.indexOfFirst { it.id == word.id })
    }

    internal fun pickDistractors(
        word: Word,
        neighbours: List<Word>,
        pool: List<Word>,
        count: Int,
        random: Random,
    ): List<Word> {
        val chosen = mutableListOf<Word>()
        val usedTexts = mutableSetOf(normalize(word.base))

        fun takeFrom(candidates: List<Word>) {
            for (c in candidates.shuffled(random)) {
                if (chosen.size >= count) return
                val text = normalize(c.base)
                if (c.id == word.id || text in usedTexts) continue
                chosen += c
                usedTexts += text
            }
        }

        // Most plausible first: same part of speech nearby, then anywhere, then anything.
        takeFrom(neighbours.filter { it.pos == word.pos })
        takeFrom(pool.filter { it.pos == word.pos })
        takeFrom(neighbours)
        takeFrom(pool)
        return chosen
    }

    private fun normalize(text: String) = text.trim().lowercase()
}
