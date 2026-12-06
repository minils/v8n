// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.data

import android.content.res.AssetManager
import kotlinx.serialization.json.Json

/** Loads course sets from `assets/courses/<pair>.json`. */
class CourseRepository(private val assets: AssetManager) {

    private val cache = mutableMapOf<String, CourseSet>()

    /** Language pairs bundled with the app, e.g. ["de-ru"]. */
    fun availablePairs(): List<String> =
        assets.list(DIR).orEmpty()
            .filter { it.endsWith(".json") }
            .map { it.removeSuffix(".json") }
            .sorted()

    @Synchronized
    fun load(pair: String): CourseSet = cache.getOrPut(pair) {
        val text = assets.open("$DIR/$pair.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        parse(text)
    }

    companion object {
        private const val DIR = "courses"

        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): CourseSet = json.decodeFromString(CourseSet.serializer(), text)
    }
}
