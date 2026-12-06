// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import androidx.test.core.app.ApplicationProvider
import de.minils.v8y.data.CourseRepository
import de.minils.v8y.data.CourseSet
import de.minils.v8y.data.VocabularyDatabase
import org.junit.rules.ExternalResource
import java.io.File

/** The German–Russian vocabulary of this repository (tests run in the app module directory). */
val DE_RU_FILE = File("../data/de-ru.json")

val deRu: CourseSet by lazy { CourseRepository.read(DE_RU_FILE.readText()) }

/**
 * Stores the German–Russian vocabulary in the app's database, as if the user had loaded it.
 * Call it before the app's [AppGraph] is created, i.e. before the activity or service starts.
 */
fun installTestVocabulary(): V8yApp {
    val app = ApplicationProvider.getApplicationContext<V8yApp>()
    VocabularyDatabase(app).use { db ->
        if (db.list().none { it.pair == deRu.pair }) db.install(deRu, DE_RU_FILE.name, 0L)
    }
    return app
}

/** [installTestVocabulary] as a rule; use it as the outermost rule (order 0). */
class VocabularyRule : ExternalResource() {
    override fun before() {
        installTestVocabulary()
    }
}
