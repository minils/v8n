// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.lesson

import de.minils.v8y.data.Course
import de.minils.v8y.data.Lesson
import de.minils.v8y.data.Settings
import de.minils.v8y.data.Word
import de.minils.v8y.quiz.QuizEngine
import de.minils.v8y.tts.Speaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class Phase { LISTEN, QUIZ, RESULT }

/**
 * State of one open lesson or review exercise.
 *
 * A lesson starts with the listening part ([player]) and continues with the quiz.
 * A review ("short exercise" for mistakes) has no listening part and starts with the quiz.
 */
class LessonSession(
    val kind: Kind,
    val title: String,
    val course: Course?,
    val lesson: Lesson?,
    private val words: List<Word>,
    private val distractorPool: List<Word>,
    private val scope: CoroutineScope,
    private val speaker: Speaker,
    private val targetLocale: Locale,
    private val settings: () -> Settings,
    /** Listening part of a lesson; null for reviews. Shared with the app-wide lesson audio. */
    val player: ListenPlayer?,
    /** Pauses whatever lesson audio is playing, so it does not talk over the quiz. */
    private val pauseAudio: () -> Unit,
    private val onAnswer: (Word, Boolean) -> Unit,
    private val onQuizFinished: (LessonSession, QuizState) -> Unit,
) {
    enum class Kind { LESSON, REVIEW }

    private val _phase = MutableStateFlow(if (kind == Kind.LESSON) Phase.LISTEN else Phase.QUIZ)
    val phase: StateFlow<Phase> = _phase.asStateFlow()

    private val _quiz = MutableStateFlow<QuizSession?>(null)
    val quiz: StateFlow<QuizSession?> = _quiz.asStateFlow()

    private val _result = MutableStateFlow<QuizState?>(null)
    val result: StateFlow<QuizState?> = _result.asStateFlow()

    init {
        if (kind == Kind.REVIEW) startQuiz()
    }

    fun startQuiz() {
        pauseAudio()
        player?.pause()
        _quiz.value?.stopSpeech()
        val neighbours = if (kind == Kind.LESSON) words else emptyList()
        val questions = QuizEngine.buildQuestions(words, neighbours, distractorPool)
        val session = QuizSession(
            questions = questions,
            scope = scope,
            speaker = speaker,
            targetLocale = targetLocale,
            settings = settings,
            onAnswer = onAnswer,
            onFinished = { state ->
                _result.value = state
                _phase.value = Phase.RESULT
                onQuizFinished(this, state)
            },
        )
        _quiz.value = session
        _result.value = null
        _phase.value = Phase.QUIZ
        session.start()
    }

    fun backToListening() {
        if (player == null) return
        _quiz.value?.stopSpeech()
        _phase.value = Phase.LISTEN
    }

    /**
     * Ends the session. A playing lesson keeps playing in the background (notification,
     * mini player); only the quiz is silenced.
     */
    fun close() {
        _quiz.value?.stopSpeech()
        scope.cancel()
    }
}
