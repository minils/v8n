package app.v8n

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.v8n.data.CourseRepository
import app.v8n.data.CourseSet
import app.v8n.data.Progress
import app.v8n.data.ProgressStore
import app.v8n.data.Settings
import app.v8n.data.SettingsStore
import app.v8n.data.Word
import app.v8n.lesson.LessonSession
import app.v8n.tts.Speaker
import app.v8n.tts.VoiceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

sealed interface Screen {
    data object Home : Screen
    data class Course(val courseId: String) : Screen
    data class Lesson(val lessonId: String) : Screen
    data object Review : Screen
    data object Settings : Screen
}

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = CourseRepository(app.assets)
    private val settingsStore = SettingsStore(app)
    val settings: StateFlow<Settings> = settingsStore.settings

    val speaker = Speaker(app)

    val availablePairs: List<String> = repository.availablePairs()

    private val _courseSet = MutableStateFlow(loadPair(settings.value.pair))
    val courseSet: StateFlow<CourseSet> = _courseSet.asStateFlow()

    private var progressStore = ProgressStore(app.filesDir, courseSet.value.pair, viewModelScope)
    private val _progress = MutableStateFlow(progressStore.progress.value)
    val progress: StateFlow<Progress> = _progress.asStateFlow()
    private var progressJob: Job? = null

    private val _stack = MutableStateFlow<List<Screen>>(listOf(Screen.Home))
    val stack: StateFlow<List<Screen>> = _stack.asStateFlow()

    private val _session = MutableStateFlow<LessonSession?>(null)
    val session: StateFlow<LessonSession?> = _session.asStateFlow()

    /** Chosen text-to-speech engine and whether it can speak the target language; null while unknown. */
    val voiceStatus: StateFlow<VoiceStatus?> = speaker.status

    private var voiceJob: Job? = null

    val targetLocale: Locale get() = Locale.forLanguageTag(courseSet.value.targetLanguage)
    val baseLocale: Locale get() = Locale.forLanguageTag(courseSet.value.baseLanguage)

    init {
        observeProgress()
        checkVoices()
    }

    private fun loadPair(pair: String): CourseSet {
        val chosen = if (pair in availablePairs) pair else availablePairs.firstOrNull() ?: pair
        return repository.load(chosen)
    }

    private fun observeProgress() {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            progressStore.progress.collect { _progress.value = it }
        }
    }

    /** (Re)selects the speech engine; call after voices or engines may have changed. */
    fun checkVoices() {
        if (voiceJob?.isActive == true) return
        voiceJob = viewModelScope.launch {
            val status = speaker.prepare(targetLocale, settings.value.ttsEngine)
            if (!status.targetAvailable) {
                // Some engines report their voices only a moment after start-up.
                kotlinx.coroutines.delay(VOICE_RECHECK_DELAY_MS)
                speaker.prepare(targetLocale, settings.value.ttsEngine)
            }
        }
    }

    // --- navigation ---------------------------------------------------------------

    fun open(screen: Screen) {
        _stack.value = _stack.value + screen
    }

    /** Returns false if there is nothing to go back to. */
    fun back(): Boolean {
        val stack = _stack.value
        if (stack.size <= 1) return false
        val top = stack.last()
        if (top is Screen.Lesson || top is Screen.Review) closeSession()
        _stack.value = stack.dropLast(1)
        return true
    }

    private fun replaceTop(screen: Screen) {
        _stack.value = _stack.value.dropLast(1) + screen
    }

    // --- lessons and reviews ------------------------------------------------------

    fun openLesson(lessonId: String) {
        val set = courseSet.value
        val lesson = set.lesson(lessonId) ?: return
        val course = set.courseOfLesson(lessonId)
        closeSession()
        _session.value = LessonSession(
            kind = LessonSession.Kind.LESSON,
            title = lesson.title,
            course = course,
            lesson = lesson,
            words = lesson.words,
            distractorPool = course?.lessons?.flatMap { it.words }.orEmpty().ifEmpty { set.allWords },
            scope = newSessionScope(),
            speaker = speaker,
            targetLocale = targetLocale,
            baseLocale = baseLocale,
            settings = { settings.value },
            onAnswer = ::recordAnswer,
            onQuizFinished = { session, state ->
                session.lesson?.let { l ->
                    progressStore.update {
                        it.withLessonResult(l.id, state.correctCount, state.total, System.currentTimeMillis())
                    }
                }
            },
        )
        val screen = Screen.Lesson(lessonId)
        if (_stack.value.last() is Screen.Lesson || _stack.value.last() is Screen.Review) replaceTop(screen) else open(screen)
    }

    /** Starts a short exercise with the words that were answered wrongly. */
    fun openReview() {
        val set = courseSet.value
        val wordsById = set.allWords.associateBy { it.id }
        val words = progress.value.mistakeIdsByPriority().mapNotNull { wordsById[it] }.take(REVIEW_SIZE)
        if (words.isEmpty()) return
        closeSession()
        _session.value = LessonSession(
            kind = LessonSession.Kind.REVIEW,
            title = "",
            course = null,
            lesson = null,
            words = words,
            distractorPool = set.allWords,
            scope = newSessionScope(),
            speaker = speaker,
            targetLocale = targetLocale,
            baseLocale = baseLocale,
            settings = { settings.value },
            onAnswer = ::recordAnswer,
            onQuizFinished = { _, _ -> },
        )
        if (_stack.value.last() is Screen.Lesson || _stack.value.last() is Screen.Review) replaceTop(Screen.Review) else open(Screen.Review)
    }

    fun mistakeWords(): List<Word> {
        val wordsById = courseSet.value.allWords.associateBy { it.id }
        return progress.value.mistakeIdsByPriority().mapNotNull { wordsById[it] }
    }

    fun nextLessonId(lessonId: String): String? {
        val lessons = courseSet.value.courseOfLesson(lessonId)?.lessons ?: return null
        val idx = lessons.indexOfFirst { it.id == lessonId }
        return lessons.getOrNull(idx + 1)?.id
    }

    private fun recordAnswer(word: Word, correct: Boolean) {
        progressStore.update { it.withAnswer(word.id, correct, System.currentTimeMillis()) }
    }

    private fun newSessionScope() = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job]))

    private fun closeSession() {
        _session.value?.close()
        _session.value = null
    }

    // --- settings -----------------------------------------------------------------

    fun updateSettings(transform: (Settings) -> Settings) {
        val oldPair = settings.value.pair
        val oldEngine = settings.value.ttsEngine
        settingsStore.update(transform)
        if (settings.value.ttsEngine != oldEngine) {
            voiceJob?.cancel()
            checkVoices()
        }
        val newPair = settings.value.pair
        if (newPair != oldPair && newPair in availablePairs) {
            _courseSet.value = loadPair(newPair)
            progressStore = ProgressStore(getApplication<Application>().filesDir, newPair, viewModelScope)
            observeProgress()
            checkVoices()
        }
    }

    fun resetProgress() {
        progressStore.update { Progress() }
    }

    fun previewSpeech() {
        viewModelScope.launch {
            val word = courseSet.value.allWords.firstOrNull() ?: return@launch
            speaker.speak(word.target, targetLocale, settings.value.speechRate)
        }
    }

    override fun onCleared() {
        closeSession()
        speaker.shutdown()
    }

    companion object {
        const val REVIEW_SIZE = 10
        const val VOICE_RECHECK_DELAY_MS = 1500L
    }
}
