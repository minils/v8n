package app.v8n.lesson

import app.v8n.data.Course
import app.v8n.data.Lesson
import app.v8n.data.Settings
import app.v8n.data.Word
import app.v8n.quiz.QuizEngine
import app.v8n.tts.Speaker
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
    baseLocale: Locale,
    private val settings: () -> Settings,
    private val onAnswer: (Word, Boolean) -> Unit,
    private val onQuizFinished: (LessonSession, QuizState) -> Unit,
) {
    enum class Kind { LESSON, REVIEW }

    val player: ListenPlayer? =
        if (kind == Kind.LESSON) ListenPlayer(words, scope, speaker, targetLocale, baseLocale, settings) else null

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

    fun close() {
        player?.pause()
        _quiz.value?.stopSpeech()
        speaker.stop()
        scope.cancel()
    }
}
