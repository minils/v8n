package app.v8n.data

import kotlinx.serialization.Serializable

/**
 * A complete course set for one language pair, e.g. German speakers learning Russian.
 *
 * "target" always means the language being learned, "base" the learner's own language.
 * This keeps the model independent of a concrete language pair.
 */
@Serializable
data class CourseSet(
    val formatVersion: Int,
    val pair: String,
    val baseLanguage: String,
    val targetLanguage: String,
    val baseLanguageName: String,
    val targetLanguageName: String,
    val attribution: String = "",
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
}

@Serializable
data class Course(
    val id: String,
    val title: String,
    val icon: String,
    val description: String = "",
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
