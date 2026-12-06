// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.data

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.File

/** Persists [Progress] for one language pair as a small JSON file in the app's files dir. */
class ProgressStore(dir: File, pair: String, private val scope: CoroutineScope) {

    private val file = fileFor(dir, pair)
    private val writeLock = Mutex()
    private val _progress = MutableStateFlow(read())
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    fun update(transform: (Progress) -> Progress) {
        _progress.update(transform)
        val snapshot = _progress.value
        scope.launch(Dispatchers.IO) {
            writeLock.withLock { write(snapshot) }
        }
    }

    private fun read(): Progress = read(file)

    private fun write(progress: Progress) {
        try {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(Progress.serializer(), progress))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Could not save progress", e)
        }
    }

    companion object {
        private const val TAG = "ProgressStore"
        private val json = Json { ignoreUnknownKeys = true }

        private fun fileFor(dir: File, pair: String) = File(dir, "progress-$pair.json")

        /** Reads the stored progress of [pair] without keeping a store open. */
        fun read(dir: File, pair: String): Progress = read(fileFor(dir, pair))

        private fun read(file: File): Progress = try {
            if (file.exists()) json.decodeFromString(Progress.serializer(), file.readText()) else Progress()
        } catch (e: Exception) {
            Log.w(TAG, "Could not read progress, starting fresh", e)
            Progress()
        }
    }
}
