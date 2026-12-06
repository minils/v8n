package de.minils.v8y

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.minils.v8y.data.CourseSet
import de.minils.v8y.data.Progress
import de.minils.v8y.data.Settings
import de.minils.v8y.data.Word
import de.minils.v8y.lesson.LessonSession
import de.minils.v8y.lesson.ListenPlayer
import de.minils.v8y.playback.Playlists
import de.minils.v8y.tts.Speaker
import de.minils.v8y.tts.VoiceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Home : Screen
    data class Course(val courseId: String) : Screen
    data class Lesson(val lessonId: String) : Screen
    data object Review : Screen
    data object Settings : Screen
}

/** Navigation and the open lesson; data and audio live in the app-wide [AppGraph]. */
class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val graph = app.graph

    val settings: StateFlow<Settings> = graph.settings
    val speaker: Speaker = graph.speaker
    val availablePairs: List<String> = graph.availablePairs
    val courseSet: StateFlow<CourseSet> = graph.courseSet
    val progress: StateFlow<Progress> = graph.progress

    /** Chosen text-to-speech engine and whether it can speak the target language; null while unknown. */
    val voiceStatus: StateFlow<VoiceStatus?> = speaker.status

    /** Lesson audio that is loaded app-wide (also shown in the notification). */
    val nowPlaying: StateFlow<ListenPlayer?> = graph.audio.current

    private val _stack = MutableStateFlow<List<Screen>>(listOf(Screen.Home))
    val stack: StateFlow<List<Screen>> = _stack.asStateFlow()

    private val _session = MutableStateFlow<LessonSession?>(null)
    val session: StateFlow<LessonSession?> = _session.asStateFlow()

    private var appVisible = false

    fun checkVoices() = graph.checkVoices()

    /** Called by the activity when it becomes visible or hidden. */
    fun setAppVisible(visible: Boolean) {
        appVisible = visible
        updateVisiblePlaylist()
    }

    private fun updateVisiblePlaylist() {
        val top = _stack.value.last()
        graph.audio.visiblePlaylistId =
            if (appVisible && top is Screen.Lesson) Playlists.lessonPlaylistId(top.lessonId) else null
    }

    // --- navigation ---------------------------------------------------------------

    private fun setStack(stack: List<Screen>) {
        _stack.value = stack
        updateVisiblePlaylist()
    }

    fun open(screen: Screen) = setStack(_stack.value + screen)

    /** Returns false if there is nothing to go back to. */
    fun back(): Boolean {
        val stack = _stack.value
        if (stack.size <= 1) return false
        val top = stack.last()
        if (top is Screen.Lesson || top is Screen.Review) closeSession()
        setStack(stack.dropLast(1))
        return true
    }

    private fun replaceTop(screen: Screen) = setStack(_stack.value.dropLast(1) + screen)

    /** Opens the lesson that is playing in the background (from the notification or mini player). */
    fun showPlaying() {
        val lessonId = nowPlaying.value?.playlist?.lessonId ?: return
        val top = _stack.value.last()
        if (top is Screen.Lesson && top.lessonId == lessonId) return
        openLesson(lessonId)
    }

    // --- lessons and reviews ------------------------------------------------------

    fun openLesson(lessonId: String) {
        val set = courseSet.value
        val lesson = set.lesson(lessonId) ?: return
        val course = set.courseOfLesson(lessonId)
        val playlist = Playlists.forLesson(set, lessonId) ?: return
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
            targetLocale = graph.targetLocale,
            settings = { settings.value },
            player = graph.audio.playerFor(playlist),
            pauseAudio = graph.audio::pause,
            onAnswer = ::recordAnswer,
            onQuizFinished = { session, state ->
                session.lesson?.let { l ->
                    graph.updateProgress {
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
        val words = mistakeWords().take(REVIEW_SIZE)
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
            targetLocale = graph.targetLocale,
            settings = { settings.value },
            player = null,
            pauseAudio = graph.audio::pause,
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
        graph.updateProgress { it.withAnswer(word.id, correct, System.currentTimeMillis()) }
    }

    private fun newSessionScope() = CoroutineScope(viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext[Job]))

    private fun closeSession() {
        _session.value?.close()
        _session.value = null
    }

    // --- background audio ---------------------------------------------------------

    fun toggleNowPlaying() {
        nowPlaying.value?.togglePlay()
    }

    fun stopNowPlaying() = graph.audio.clear()

    /** Plays what a voice search asked for ("play fruit and vegetables") and shows it. */
    fun playFromSearch(query: String) {
        val playlist = graph.mediaTree().searchPlaylist(query) ?: return
        graph.audio.load(playlist, 0).play()
        showPlaying()
    }

    // --- settings -----------------------------------------------------------------

    fun updateSettings(transform: (Settings) -> Settings) = graph.updateSettings(transform)

    fun resetProgress() {
        graph.updateProgress { Progress() }
    }

    fun previewSpeech() {
        viewModelScope.launch {
            val word = courseSet.value.allWords.firstOrNull() ?: return@launch
            speaker.speak(word.target, graph.targetLocale, settings.value.speechRate)
        }
    }

    override fun onCleared() {
        closeSession()
    }

    companion object {
        const val REVIEW_SIZE = 10
    }
}
