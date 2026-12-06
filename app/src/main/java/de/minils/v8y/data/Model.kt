// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.data

import kotlinx.serialization.Serializable

/**
 * A complete course set for one language pair (a vocabulary), e.g. German speakers learning
 * Russian. Read from a vocabulary file by [VocabularyFormat], which also defines the file format.
 *
 * "target" always means the language being learned, "base" the learner's own language
 * ("from" and "to" in the file). This keeps the model independent of a concrete language pair.
 */
data class CourseSet(
    /** Format version of the file the vocabulary was read from. */
    val formatVersion: Int,
    /** Id of the vocabulary, e.g. "de-ru"; its progress is stored under this id. */
    val pair: String,
    val baseLanguage: String,
    val targetLanguage: String,
    val baseLanguageName: String,
    val targetLanguageName: String,
    val attribution: String = "",
    /** Content version, raised with every change of the vocabulary; 0 = unversioned (format 1). */
    val version: Int = 0,
    /** Licence of the vocabulary, as an SPDX id such as "CC-BY-SA-4.0"; empty if not given. */
    val license: String = "",
    /** Difficulty levels, easiest first. Older datasets have none. */
    val levels: List<Level> = emptyList(),
    val courses: List<Course>,
) {
    /** All lessons of all courses, in display order. */
    val allLessons: List<Lesson> get() = courses.flatMap { it.lessons }

    /** All words of all courses, in display order. */
    val allWords: List<Word> get() = courses.flatMap { c -> c.lessons.flatMap { it.words } }

    fun course(id: String): Course? = courses.firstOrNull { it.id == id }

    fun lesson(id: String): Lesson? = allLessons.firstOrNull { it.id == id }

    fun courseOfLesson(lessonId: String): Course? =
        courses.firstOrNull { c -> c.lessons.any { it.id == lessonId } }

    /**
     * Courses grouped by level in level order. Courses with an unknown or missing level
     * end up in a group whose level is null.
     */
    fun coursesByLevel(): List<Pair<Level?, List<Course>>> {
        val known = levels.map { level -> level to courses.filter { it.level == level.id } }
        val ids = levels.map { it.id }.toSet()
        val rest = courses.filter { it.level !in ids }
        return (known + listOf(null to rest)).filter { it.second.isNotEmpty() }
    }

    companion object {
        /** No vocabulary: used where something must be shown before one is installed. */
        val EMPTY = CourseSet(
            formatVersion = 1,
            pair = "",
            baseLanguage = "",
            targetLanguage = "",
            baseLanguageName = "",
            targetLanguageName = "",
            courses = emptyList(),
        )
    }
}

@Serializable
data class Level(
    val id: String,
    val title: String,
)

@Serializable
data class Course(
    val id: String,
    val title: String,
    val icon: String,
    val description: String = "",
    /** Id of the course's [Level]. */
    val level: String = "",
    val lessons: List<Lesson>,
)

@Serializable
data class Lesson(
    val id: String,
    val title: String,
    val words: List<Word>,
)

@Serializable
data class Word(
    val id: String,
    /** The word in the target language, plain spelling (used for text-to-speech). */
    val target: String,
    /** Optional display spelling with stress marks (U+0301). */
    val targetAccented: String? = null,
    val base: String,
    val exampleTarget: String,
    val exampleBase: String,
    /** Rough part of speech: noun, verb, adj or other. Used to pick plausible distractors. */
    val pos: String = "other",
) {
    val targetDisplay: String get() = targetAccented ?: target
}
