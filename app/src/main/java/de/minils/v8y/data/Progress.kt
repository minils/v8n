// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.data

import kotlinx.serialization.Serializable

/** Learning progress for one language pair. Immutable; every change returns a new instance. */
@Serializable
data class Progress(
    val lessons: Map<String, LessonResult> = emptyMap(),
    val mistakes: Map<String, Mistake> = emptyMap(),
) {
    fun isCompleted(lessonId: String): Boolean = lessons.containsKey(lessonId)

    fun completedCount(course: Course): Int = course.lessons.count { isCompleted(it.id) }

    /** Stores the result of a finished lesson quiz, keeping the best score. */
    fun withLessonResult(lessonId: String, correct: Int, total: Int, now: Long): Progress {
        val old = lessons[lessonId]
        val best = maxOf(old?.bestCorrect ?: 0, correct)
        val result = LessonResult(bestCorrect = best, total = total, lastPlayedAt = now, timesPlayed = (old?.timesPlayed ?: 0) + 1)
        return copy(lessons = lessons + (lessonId to result))
    }

    /**
     * Records one quiz answer.
     *
     * A wrong answer marks the word as a mistake. In review mode a word leaves the mistake
     * list after [REQUIRED_STREAK] correct answers in a row; a correct answer in a normal
     * lesson also counts towards that streak.
     */
    fun withAnswer(wordId: String, correct: Boolean, now: Long): Progress {
        val old = mistakes[wordId]
        return if (!correct) {
            val entry = Mistake(
                wrongCount = (old?.wrongCount ?: 0) + 1,
                correctStreak = 0,
                lastWrongAt = now,
            )
            copy(mistakes = mistakes + (wordId to entry))
        } else if (old != null) {
            val streak = old.correctStreak + 1
            if (streak >= REQUIRED_STREAK) copy(mistakes = mistakes - wordId)
            else copy(mistakes = mistakes + (wordId to old.copy(correctStreak = streak)))
        } else {
            this
        }
    }

    /** Mistake word ids, hardest (most wrong, most recent) first. */
    fun mistakeIdsByPriority(): List<String> =
        mistakes.entries
            .sortedWith(compareByDescending<Map.Entry<String, Mistake>> { it.value.wrongCount - it.value.correctStreak }
                .thenByDescending { it.value.lastWrongAt })
            .map { it.key }

    companion object {
        const val REQUIRED_STREAK = 2
    }
}

@Serializable
data class LessonResult(
    val bestCorrect: Int,
    val total: Int,
    val lastPlayedAt: Long,
    val timesPlayed: Int = 1,
)

@Serializable
data class Mistake(
    val wrongCount: Int,
    val correctStreak: Int = 0,
    val lastWrongAt: Long,
)
