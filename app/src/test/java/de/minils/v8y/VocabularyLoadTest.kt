// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import de.minils.v8y.data.CourseRepository
import de.minils.v8y.data.CourseSet
import de.minils.v8y.data.VocabularyDownloader
import de.minils.v8y.data.VocabularyException
import de.minils.v8y.data.VocabularyException.Reason
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

/** Checking vocabulary files and downloading them. */
class VocabularyLoadTest {

    private val text = DE_RU_FILE.readText()

    private val server = TestHttpServer { path ->
        when (path) {
            "/de-ru.json" -> TestHttpServer.Response(200, text.toByteArray())
            "/moved" -> TestHttpServer.Response(302, headers = mapOf("Location" to "/de-ru.json"))
            else -> TestHttpServer.Response(404)
        }
    }

    @After
    fun stop() = server.close()

    private fun reason(block: () -> Unit): Reason {
        try {
            block()
        } catch (e: VocabularyException) {
            return e.reason
        }
        fail("no VocabularyException")
        error("unreachable")
    }

    private fun encode(set: CourseSet) = Json.encodeToString(CourseSet.serializer(), set)

    @Test
    fun acceptsTheVocabularyOfThisRepository() {
        assertEquals(deRu, CourseRepository.read(text))
        // A byte order mark, as some editors write it, does not matter.
        assertEquals(deRu, CourseRepository.read(CourseRepository.readText(ByteArrayInputStream(("﻿" + text).toByteArray()))))
    }

    @Test
    fun rejectsFilesThatAreNoVocabulary() {
        assertEquals(Reason.INVALID_JSON, reason { CourseRepository.read("hello") })
        assertEquals(Reason.NOT_A_VOCABULARY, reason { CourseRepository.read("""{"hello": "world"}""") })
        assertEquals(Reason.NOT_A_VOCABULARY, reason { CourseRepository.read("[1, 2]") })
        assertEquals(Reason.NOT_A_VOCABULARY, reason { CourseRepository.read("""{"format": "v8y-progress", "formatVersion": 1, "pairs": {}}""") })
        assertEquals(Reason.EMPTY, reason { CourseRepository.read(encode(deRu.copy(courses = emptyList()))) })
    }

    @Test
    fun rejectsNewerFormats() {
        assertEquals(Reason.TOO_NEW, reason { CourseRepository.read(encode(deRu.copy(formatVersion = 2))) })
        assertEquals(Reason.TOO_NEW, reason { CourseRepository.read("""{"formatVersion": 7, "entries": []}""") })
    }

    @Test
    fun rejectsUnsafePairsAndDuplicateIds() {
        // The pair becomes part of a file name.
        assertEquals(Reason.NOT_A_VOCABULARY, reason { CourseRepository.read(encode(deRu.copy(pair = "../evil"))) })
        assertEquals(Reason.NOT_A_VOCABULARY, reason { CourseRepository.read(encode(deRu.copy(pair = ""))) })

        val first = deRu.courses[0]
        val lesson = first.lessons[0]
        val duplicate = lesson.copy(words = lesson.words + lesson.words[0])
        val broken = deRu.copy(courses = listOf(first.copy(lessons = listOf(duplicate) + first.lessons.drop(1))) + deRu.courses.drop(1))
        assertEquals(Reason.NOT_A_VOCABULARY, reason { CourseRepository.read(encode(broken)) })
    }

    @Test
    fun rejectsHugeFiles() {
        val endless = object : InputStream() {
            override fun read(): Int = ' '.code
        }
        assertEquals(Reason.TOO_LARGE, reason { CourseRepository.readText(endless) })
    }

    @Test
    fun parsesWhatTheUserTyped() {
        assertEquals("https://example.org/v/de-ru.json", VocabularyDownloader.parseUrl(" example.org/v/de-ru.json ").toString())
        assertEquals("http://example.org/a.json", VocabularyDownloader.parseUrl("http://example.org/a.json").toString())
        assertEquals(Reason.BAD_URL, reason { VocabularyDownloader.parseUrl("") })
        assertEquals(Reason.BAD_URL, reason { VocabularyDownloader.parseUrl("ftp://example.org/a.json") })
        assertEquals(Reason.BAD_URL, reason { VocabularyDownloader.parseUrl("https://") })
        assertEquals(Reason.BAD_URL, reason { VocabularyDownloader.parseUrl("file:///sdcard/a.json") })
    }

    @Test
    fun downloadsAndFollowsRedirects() {
        assertEquals(text, VocabularyDownloader.download(VocabularyDownloader.parseUrl(server.url("/de-ru.json"))))
        assertEquals(text, VocabularyDownloader.download(VocabularyDownloader.parseUrl(server.url("/moved"))))
    }

    @Test
    fun reportsFailedDownloads() {
        assertEquals(Reason.DOWNLOAD, reason { VocabularyDownloader.download(VocabularyDownloader.parseUrl(server.url("/missing"))) })
        val closed = server.url("/de-ru.json")
        server.close()
        assertEquals(Reason.DOWNLOAD, reason { VocabularyDownloader.download(VocabularyDownloader.parseUrl(closed)) })
    }
}
