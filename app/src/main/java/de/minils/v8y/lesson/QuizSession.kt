// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.lesson

import de.minils.v8y.data.Settings
import de.minils.v8y.data.Word
import de.minils.v8y.quiz.Question
import de.minils.v8y.tts.Speaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

data class QuizState(
    val questions: List<Question>,
    val index: Int = 0,
    /** Option the user picked for the current question, null while unanswered. */
    val selected: Int? = null,
    val correctCount: Int = 0,
    val wrongWords: List<Word> = emptyList(),
    val finished: Boolean = false,
) {
    val current: Question? get() = questions.getOrNull(index)
    val answered: Boolean get() = selected != null
    val total: Int get() = questions.size
}

/** Runs a multiple-choice quiz: target word in, one of four base translations out. */
class QuizSession(
    questions: List<Question>,
    private val scope: CoroutineScope,
    private val speaker: Speaker,
    private val targetLocale: Locale,
    private val settings: () -> Settings,
    private val onAnswer: (word: Word, correct: Boolean) -> Unit,
    private val onFinished: (QuizState) -> Unit,
) {
    private val _state = MutableStateFlow(QuizState(questions))
    val state: StateFlow<QuizState> = _state.asStateFlow()

    private var speechJob: Job? = null

    fun start() {
        if (settings().autoSpeakQuestion) speakWord()
    }

    fun select(option: Int) {
        val s = _state.value
        val question = s.current ?: return
        if (s.answered) return
        val correct = option == question.correctIndex
        _state.value = s.copy(
            selected = option,
            correctCount = s.correctCount + if (correct) 1 else 0,
            wrongWords = if (correct) s.wrongWords else s.wrongWords + question.word,
        )
        onAnswer(question.word, correct)
        if (settings().autoSpeakExample) speakExample()
    }

    fun next() {
        val s = _state.value
        if (!s.answered) return
        stopSpeech()
        if (s.index + 1 >= s.questions.size) {
            _state.update { it.copy(finished = true) }
            onFinished(_state.value)
        } else {
            _state.update { it.copy(index = it.index + 1, selected = null) }
            if (settings().autoSpeakQuestion) speakWord()
        }
    }

    fun speakWord() {
        val word = _state.value.current?.word ?: return
        say(word.target)
    }

    fun speakExample() {
        val word = _state.value.current?.word ?: return
        say(word.exampleTarget)
    }

    fun stopSpeech() {
        speechJob?.cancel()
        speechJob = null
    }

    private fun say(text: String) {
        stopSpeech()
        speechJob = scope.launch {
            speaker.speak(TtsText.clean(text), targetLocale, settings().speechRate)
        }
    }
}
