// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Settings(
    /** Text-to-speech rate, 1.0 is normal speed. */
    val speechRate: Float = 0.9f,
    /** Pause between the spoken parts of a lesson, in milliseconds. */
    val pauseMs: Int = 700,
    /** Read the target word aloud when a quiz question appears. */
    val autoSpeakQuestion: Boolean = true,
    /** Read the example sentence aloud after a quiz answer. */
    val autoSpeakExample: Boolean = true,
    /** Pair of the selected vocabulary, e.g. "de-ru"; empty = the first installed one. */
    val pair: String = "",
    /** Package of the text-to-speech engine; empty = choose automatically. */
    val ttsEngine: String = "",
    /** In the background (notification, Android Auto) continue with the next lesson at the end. */
    val continuePlayback: Boolean = true,
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    fun update(transform: (Settings) -> Settings) {
        val new = transform(_settings.value)
        _settings.value = new
        prefs.edit()
            .putFloat(KEY_RATE, new.speechRate)
            .putInt(KEY_PAUSE, new.pauseMs)
            .putBoolean(KEY_AUTO_QUESTION, new.autoSpeakQuestion)
            .putBoolean(KEY_AUTO_EXAMPLE, new.autoSpeakExample)
            .putString(KEY_PAIR, new.pair)
            .putString(KEY_ENGINE, new.ttsEngine)
            .putBoolean(KEY_CONTINUE, new.continuePlayback)
            .apply()
    }

    private fun read(): Settings {
        val d = Settings()
        return Settings(
            speechRate = prefs.getFloat(KEY_RATE, d.speechRate),
            pauseMs = prefs.getInt(KEY_PAUSE, d.pauseMs),
            autoSpeakQuestion = prefs.getBoolean(KEY_AUTO_QUESTION, d.autoSpeakQuestion),
            autoSpeakExample = prefs.getBoolean(KEY_AUTO_EXAMPLE, d.autoSpeakExample),
            pair = prefs.getString(KEY_PAIR, d.pair) ?: d.pair,
            ttsEngine = prefs.getString(KEY_ENGINE, d.ttsEngine) ?: d.ttsEngine,
            continuePlayback = prefs.getBoolean(KEY_CONTINUE, d.continuePlayback),
        )
    }

    private companion object {
        const val KEY_RATE = "speech_rate"
        const val KEY_PAUSE = "pause_ms"
        const val KEY_AUTO_QUESTION = "auto_speak_question"
        const val KEY_AUTO_EXAMPLE = "auto_speak_example"
        const val KEY_PAIR = "pair"
        const val KEY_ENGINE = "tts_engine"
        const val KEY_CONTINUE = "continue_playback"
    }
}
