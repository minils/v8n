// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import de.minils.v8y.data.CourseRepository
import de.minils.v8y.quiz.QuizEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class DatasetTest {

    private val assetDir = File("src/main/assets/courses")

    private fun allSets() = assetDir.listFiles { f -> f.extension == "json" }!!
        .map { CourseRepository.parse(it.readText()) }

    @Test
    fun everyBundledPairParses() {
        val sets = allSets()
        assertTrue("no course sets bundled", sets.isNotEmpty())
    }

    @Test
    fun everyLessonHasFifteenCompleteWords() {
        for (set in allSets()) {
            assertTrue(set.courses.isNotEmpty())
            for (lesson in set.allLessons) {
                assertEquals("lesson ${lesson.id}", 15, lesson.words.size)
                for (w in lesson.words) {
                    assertTrue(w.id, w.target.isNotBlank() && w.base.isNotBlank())
                    assertTrue(w.id, w.exampleTarget.isNotBlank() && w.exampleBase.isNotBlank())
                    assertTrue(w.id, w.pos in setOf("noun", "verb", "adj", "other"))
                }
            }
        }
    }

    @Test
    fun idsAreUnique() {
        for (set in allSets()) {
            val ids = set.allWords.map { it.id }
            assertEquals(ids.size, ids.toSet().size)
            val lessonIds = set.allLessons.map { it.id }
            assertEquals(lessonIds.size, lessonIds.toSet().size)
        }
    }

    @Test
    fun everyCourseBelongsToADeclaredLevel() {
        for (set in allSets()) {
            assertTrue("no levels declared", set.levels.isNotEmpty())
            val ids = set.levels.map { it.id }.toSet()
            for (course in set.courses) assertTrue(course.id, course.level in ids)
            val grouped = set.coursesByLevel()
            assertEquals(set.levels.map { it.id }, grouped.map { it.first?.id })
            assertEquals(set.courses.size, grouped.sumOf { it.second.size })
        }
    }

    @Test
    fun targetWordsAreUniqueAcrossLevels() {
        for (set in allSets()) {
            val targets = set.allWords.map { it.target.lowercase() }
            val dupes = targets.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            assertTrue("duplicates: $dupes", dupes.isEmpty())
        }
    }

    @Test
    fun accentedSpellingMatchesPlainSpelling() {
        for (set in allSets()) {
            for (w in set.allWords) {
                val accented = w.targetAccented ?: continue
                assertEquals(w.id, w.target, accented.replace("́", ""))
            }
        }
    }

    @Test
    fun everyWordGetsFourDistinctOptions() {
        val random = Random(42)
        for (set in allSets()) {
            for (course in set.courses) {
                val pool = course.lessons.flatMap { it.words }
                for (lesson in course.lessons) {
                    val questions = QuizEngine.buildQuestions(lesson.words, lesson.words, pool, random)
                    for (q in questions) {
                        assertEquals(4, q.options.size)
                        assertEquals(4, q.options.map { it.base.lowercase() }.toSet().size)
                    }
                }
            }
        }
    }
}
