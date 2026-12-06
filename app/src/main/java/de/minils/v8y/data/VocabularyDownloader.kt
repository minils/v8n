// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.URI
import java.net.URISyntaxException
import java.net.URL

/** Downloads vocabulary files. Blocking: call it on a background thread. */
object VocabularyDownloader {

    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val MAX_REDIRECTS = 5

    /**
     * Turns what the user typed into an http(s) URL; an address without a scheme gets https.
     * Throws [VocabularyException] with [VocabularyException.Reason.BAD_URL] otherwise.
     */
    fun parseUrl(input: String): URL {
        val text = input.trim()
        val withScheme = if (Regex("^[A-Za-z][A-Za-z0-9+.-]*://").containsMatchIn(text)) text else "https://$text"
        val uri = try {
            URI(withScheme)
        } catch (e: URISyntaxException) {
            throw VocabularyException(VocabularyException.Reason.BAD_URL, cause = e)
        }
        if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.host.isNullOrEmpty()) {
            throw VocabularyException(VocabularyException.Reason.BAD_URL, "unsupported address: $text")
        }
        return try {
            uri.toURL()
        } catch (e: MalformedURLException) {
            throw VocabularyException(VocabularyException.Reason.BAD_URL, cause = e)
        }
    }

    /** Downloads the vocabulary file at [url] as text (at most [CourseRepository.MAX_BYTES]). */
    fun download(url: URL): String {
        var current = url
        repeat(MAX_REDIRECTS + 1) {
            val connection = try {
                current.openConnection() as HttpURLConnection
            } catch (e: IOException) {
                throw VocabularyException(VocabularyException.Reason.DOWNLOAD, cause = e)
            }
            try {
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                // Redirects between http and https are followed below, not by HttpURLConnection.
                connection.instanceFollowRedirects = false
                connection.setRequestProperty("Accept", "application/json, text/plain, */*")
                val code = connection.responseCode
                when (code) {
                    HttpURLConnection.HTTP_OK -> {
                        if (connection.contentLengthLong > CourseRepository.MAX_BYTES) {
                            throw VocabularyException(VocabularyException.Reason.TOO_LARGE)
                        }
                        return connection.inputStream.use(CourseRepository::readText)
                    }
                    HttpURLConnection.HTTP_MOVED_PERM, HttpURLConnection.HTTP_MOVED_TEMP,
                    HttpURLConnection.HTTP_SEE_OTHER, 307, 308 -> {
                        val location = connection.getHeaderField("Location")
                            ?: throw VocabularyException(VocabularyException.Reason.DOWNLOAD, "redirect without location")
                        current = parseUrl(URL(current, location).toString())
                    }
                    else -> throw VocabularyException(VocabularyException.Reason.DOWNLOAD, "HTTP $code")
                }
            } catch (e: IOException) {
                throw VocabularyException(VocabularyException.Reason.DOWNLOAD, e.message, e)
            } finally {
                connection.disconnect()
            }
        }
        throw VocabularyException(VocabularyException.Reason.DOWNLOAD, "too many redirects")
    }
}
