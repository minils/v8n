// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.lesson

import de.minils.v8y.data.Settings
import de.minils.v8y.data.Word
import de.minils.v8y.playback.Playlist
import de.minils.v8y.tts.Speaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/** The four parts that are read aloud for every word of a lesson. */
enum class Segment { WORD_TARGET, WORD_BASE, EXAMPLE_TARGET, EXAMPLE_BASE }

data class ListenState(
    val index: Int = 0,
    val segment: Segment? = null,
    val playing: Boolean = false,
    /** True once the whole lesson has been played through at least once. */
    val finished: Boolean = false,
    /** True right after playback reached the end; the next play starts from the beginning. */
    val atEnd: Boolean = false,
)

/**
 * Plays the audio part of a lesson with text-to-speech: for every word the target word,
 * its translation, the target example sentence and its translation.
 *
 * [onPlay] is called whenever playback starts, [onFinished] after the last word.
 */
class ListenPlayer(
    val playlist: Playlist,
    private val scope: CoroutineScope,
    private val speaker: Speaker,
    private val targetLocale: Locale,
    private val baseLocale: Locale,
    private val settings: () -> Settings,
    private val onPlay: (ListenPlayer) -> Unit = {},
    private val onFinished: (ListenPlayer) -> Unit = {},
) {
    val words: List<Word> get() = playlist.words

    private val _state = MutableStateFlow(ListenState())
    val state: StateFlow<ListenState> = _state.asStateFlow()

    private var job: Job? = null
    private var generation = 0

    fun togglePlay() {
        if (_state.value.playing) pause() else play()
    }

    fun play() {
        if (job?.isActive == true) return
        onPlay(this)
        val startIndex = if (_state.value.atEnd) 0 else _state.value.index
        val gen = ++generation
        job = scope.launch {
            _state.update { it.copy(playing = true, index = startIndex, atEnd = false) }
            try {
                var i = startIndex
                while (i < words.size) {
                    _state.update { it.copy(index = i) }
                    playWord(words[i])
                    i++
                }
                _state.update { it.copy(finished = true, atEnd = true, index = words.lastIndex) }
                onFinished(this@ListenPlayer)
            } finally {
                // A cancelled run must not overwrite the state of a newer run.
                if (gen == generation) _state.update { it.copy(playing = false, segment = null) }
            }
        }
    }

    fun pause() {
        job?.cancel()
        job = null
        generation++
        speaker.stop()
        _state.update { it.copy(playing = false, segment = null) }
    }

    fun jumpTo(index: Int) {
        val wasPlaying = _state.value.playing
        pause()
        _state.update { it.copy(index = index.coerceIn(0, words.lastIndex), atEnd = false) }
        if (wasPlaying) play()
    }

    fun next() = jumpTo(_state.value.index + 1)

    fun previous() = jumpTo(_state.value.index - 1)

    private suspend fun playWord(word: Word) {
        val s = settings()
        speakSegment(Segment.WORD_TARGET, word.target, targetLocale, s)
        speakSegment(Segment.WORD_BASE, word.base, baseLocale, s)
        speakSegment(Segment.EXAMPLE_TARGET, word.exampleTarget, targetLocale, s)
        speakSegment(Segment.EXAMPLE_BASE, word.exampleBase, baseLocale, s)
    }

    private suspend fun speakSegment(segment: Segment, text: String, locale: Locale, s: Settings) {
        _state.update { it.copy(segment = segment) }
        val ok = speaker.speak(TtsText.clean(text), locale, s.speechRate)
        // Keep the rhythm even when no voice is installed, so the text can still be read.
        delay(if (ok) s.pauseMs.toLong() else FALLBACK_SEGMENT_MS)
    }

    private companion object {
        const val FALLBACK_SEGMENT_MS = 1500L
    }
}

/** Prepares display text for speech output. */
object TtsText {
    /**
     * Removes stress marks and turns separators such as "/" or "," between alternative
     * translations into short pauses.
     */
    fun clean(text: String): String =
        text.replace("́", "")
            .replace(" / ", ", ")
            .trim()
}
