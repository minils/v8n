// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.data

import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * The vocabulary file format.
 *
 * Every file carries a `formatVersion`. The current format is [CURRENT]; older formats are
 * still read and converted, so vocabularies made for an older app keep working. A change of
 * the structure gets a new format version, a new file class here and a branch in [decode].
 *
 * - **2** (current): `"format": "v8y-vocabulary"`, a content `version` (raised with every
 *   change of the words, so installed copies can be updated), the languages as
 *   `"languages": {"from": {"code", "name"}, "to": {"code", "name"}}` ("from" is the learner's
 *   language, "to" the language being learned), an optional `license` (SPDX id) and
 *   `attribution`, then `levels` and `courses`.
 * - **1**: languages as `baseLanguage`/`targetLanguage` with names, no content version.
 */
object VocabularyFormat {
    const val FORMAT = "v8y-vocabulary"
    const val CURRENT = 2

    private val json = Json { ignoreUnknownKeys = true }
    private val writer = Json { prettyPrint = true }

    @Serializable
    class Language(val code: String, val name: String)

    @Serializable
    class Languages(val from: Language, val to: Language)

    @Serializable
    class FileV2(
        val format: String,
        val formatVersion: Int,
        val pair: String,
        val version: Int,
        val languages: Languages,
        val license: String = "",
        val attribution: String = "",
        val levels: List<Level> = emptyList(),
        val courses: List<Course>,
    )

    @Serializable
    class FileV1(
        val formatVersion: Int,
        val pair: String,
        val baseLanguage: String,
        val targetLanguage: String,
        val baseLanguageName: String,
        val targetLanguageName: String,
        val attribution: String = "",
        val levels: List<Level> = emptyList(),
        val courses: List<Course>,
    )

    /** The format version a file claims, or 0 if it has none. */
    fun formatVersionOf(element: JsonObject): Int = (element["formatVersion"] as? JsonPrimitive)?.intOrNull ?: 0

    /**
     * Converts a vocabulary file of any supported format into a [CourseSet], without the
     * checks of [CourseRepository.read]. Throws [VocabularyException].
     */
    fun decode(element: JsonObject): CourseSet {
        val formatVersion = formatVersionOf(element)
        try {
            return when (formatVersion) {
                1 -> json.decodeFromJsonElement(FileV1.serializer(), element).toCourseSet()
                2 -> {
                    val file = json.decodeFromJsonElement(FileV2.serializer(), element)
                    if (file.format != FORMAT) {
                        throw VocabularyException(VocabularyException.Reason.NOT_A_VOCABULARY, "format '${file.format}'")
                    }
                    file.toCourseSet()
                }
                else -> throw VocabularyException(
                    if (formatVersion > CURRENT) VocabularyException.Reason.TOO_NEW else VocabularyException.Reason.NOT_A_VOCABULARY,
                    "formatVersion $formatVersion",
                )
            }
        } catch (e: SerializationException) {
            throw VocabularyException(VocabularyException.Reason.NOT_A_VOCABULARY, e.message, e)
        } catch (e: IllegalArgumentException) {
            throw VocabularyException(VocabularyException.Reason.NOT_A_VOCABULARY, e.message, e)
        }
    }

    /** Writes [set] in the current format. */
    fun encode(set: CourseSet): String = writer.encodeToString(
        FileV2.serializer(),
        FileV2(
            format = FORMAT,
            formatVersion = CURRENT,
            pair = set.pair,
            version = set.version,
            languages = Languages(
                from = Language(set.baseLanguage, set.baseLanguageName),
                to = Language(set.targetLanguage, set.targetLanguageName),
            ),
            license = set.license,
            attribution = set.attribution,
            levels = set.levels,
            courses = set.courses,
        ),
    )

    private fun FileV2.toCourseSet() = CourseSet(
        formatVersion = formatVersion,
        pair = pair,
        baseLanguage = languages.from.code,
        targetLanguage = languages.to.code,
        baseLanguageName = languages.from.name,
        targetLanguageName = languages.to.name,
        attribution = attribution,
        version = version,
        license = license,
        levels = levels,
        courses = courses,
    )

    private fun FileV1.toCourseSet() = CourseSet(
        formatVersion = formatVersion,
        pair = pair,
        baseLanguage = baseLanguage,
        targetLanguage = targetLanguage,
        baseLanguageName = baseLanguageName,
        targetLanguageName = targetLanguageName,
        attribution = attribution,
        version = 0,
        levels = levels,
        courses = courses,
    )
}
