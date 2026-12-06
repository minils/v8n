// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.minils.v8y.data.BackupException
import de.minils.v8y.data.CourseRepository
import de.minils.v8y.data.CourseSet
import de.minils.v8y.data.InstalledVocabulary
import de.minils.v8y.data.PairImport
import de.minils.v8y.data.Progress
import de.minils.v8y.data.Settings
import de.minils.v8y.data.VocabularyDownloader
import de.minils.v8y.data.VocabularyException
import de.minils.v8y.data.Word
import de.minils.v8y.data.readAtMost
import de.minils.v8y.lesson.LessonSession
import de.minils.v8y.lesson.ListenPlayer
import de.minils.v8y.playback.Playlists
import de.minils.v8y.tts.Speaker
import de.minils.v8y.tts.VoiceStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** State of exporting or importing the learning progress, shown on the settings screen. */
sealed interface BackupState {
    data object Exported : BackupState
    /** A backup was read and checked; the user still has to confirm the import. */
    data class ReadyToImport(val imports: List<PairImport>) : BackupState {
        val lessons: Int get() = imports.sumOf { it.progress.lessons.size }
        val mistakes: Int get() = imports.sumOf { it.progress.mistakes.size }
        val skipped: Int get() = imports.sumOf { it.skipped }
    }
    data object Imported : BackupState
    data class Failed(val reason: BackupException.Reason, val export: Boolean) : BackupState
}

/** State of loading or deleting a vocabulary, shown on the home and settings screens. */
sealed interface VocabularyState {
    data object Loading : VocabularyState
    /** Stored; [previousVersion] is the content version it replaced, null if it is new. */
    data class Installed(val vocabulary: InstalledVocabulary, val previousVersion: Int?) : VocabularyState

    /** An update found no newer version. */
    data class UpToDate(val vocabulary: InstalledVocabulary) : VocabularyState
    data class Deleted(val title: String) : VocabularyState
    data class Failed(val reason: VocabularyException.Reason) : VocabularyState
}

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
    val installed: StateFlow<List<InstalledVocabulary>> = graph.installed
    val courseSet: StateFlow<CourseSet?> = graph.courseSet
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
        val set = courseSet.value ?: return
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
        val set = courseSet.value ?: return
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
        val wordsById = courseSet.value?.allWords.orEmpty().associateBy { it.id }
        return progress.value.mistakeIdsByPriority().mapNotNull { wordsById[it] }
    }

    fun nextLessonId(lessonId: String): String? {
        val lessons = courseSet.value?.courseOfLesson(lessonId)?.lessons ?: return null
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

    private val _backup = MutableStateFlow<BackupState?>(null)
    val backup: StateFlow<BackupState?> = _backup.asStateFlow()

    /** Writes the progress of all language pairs as JSON to [uri] (chosen with the system file picker). */
    fun exportProgress(uri: Uri) {
        val text = graph.exportProgress()
        viewModelScope.launch {
            _backup.value = try {
                withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    val out = resolver.openOutputStream(uri, "wt") ?: throw IOException("no output stream for $uri")
                    out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                }
                BackupState.Exported
            } catch (e: Exception) {
                Log.w(TAG, "Export failed", e)
                BackupState.Failed(BackupException.Reason.IO, export = true)
            }
        }
    }

    /** Reads and checks a backup from [uri]; the import itself waits for [confirmImport]. */
    fun readImport(uri: Uri) {
        viewModelScope.launch {
            _backup.value = try {
                val text = withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    val input = resolver.openInputStream(uri) ?: throw IOException("no input stream for $uri")
                    val bytes = input.use { readAtMost(it, MAX_BACKUP_BYTES) }
                        ?: throw BackupException(BackupException.Reason.INVALID)
                    bytes.toString(Charsets.UTF_8)
                }
                BackupState.ReadyToImport(graph.prepareImport(text))
            } catch (e: BackupException) {
                BackupState.Failed(e.reason, export = false)
            } catch (e: Exception) {
                Log.w(TAG, "Import failed", e)
                BackupState.Failed(BackupException.Reason.IO, export = false)
            }
        }
    }

    fun confirmImport() {
        val ready = _backup.value as? BackupState.ReadyToImport ?: return
        graph.applyImport(ready.imports)
        _backup.value = BackupState.Imported
    }

    fun dismissBackup() {
        _backup.value = null
    }

    // --- vocabularies ---------------------------------------------------------------

    private val _vocabulary = MutableStateFlow<VocabularyState?>(null)
    val vocabulary: StateFlow<VocabularyState?> = _vocabulary.asStateFlow()

    /** Loads a vocabulary file chosen with the system file picker into the database. */
    fun installFromFile(uri: Uri) = install {
        withContext(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            val text = try {
                val input = resolver.openInputStream(uri) ?: throw IOException("no input stream for $uri")
                input.use(CourseRepository::readText)
            } catch (e: IOException) {
                throw VocabularyException(VocabularyException.Reason.READ, cause = e)
            }
            text to displayName(uri)
        }
    }

    /** Downloads the vocabulary file at [url] (as typed by the user) into the database. */
    fun installFromUrl(url: String) = install {
        val parsed = VocabularyDownloader.parseUrl(url)
        withContext(Dispatchers.IO) { VocabularyDownloader.download(parsed) } to parsed.toString()
    }

    /**
     * Downloads the vocabulary [pair] again from the address it was loaded from and installs
     * it if the content version there is newer.
     */
    fun updateVocabulary(pair: String) {
        val source = installed.value.firstOrNull { it.pair == pair }?.source ?: return
        install(updateOf = pair) {
            val url = VocabularyDownloader.parseUrl(source)
            withContext(Dispatchers.IO) { VocabularyDownloader.download(url) } to url.toString()
        }
    }

    private fun install(updateOf: String? = null, read: suspend () -> Pair<String, String>) {
        if (_vocabulary.value == VocabularyState.Loading) return
        _vocabulary.value = VocabularyState.Loading
        viewModelScope.launch {
            _vocabulary.value = try {
                val (text, source) = read()
                val result = graph.installVocabulary(text, source, updateOf)
                if (result.installed) VocabularyState.Installed(result.vocabulary, result.previousVersion)
                else VocabularyState.UpToDate(result.vocabulary)
            } catch (e: VocabularyException) {
                Log.w(TAG, "Vocabulary not installed", e)
                VocabularyState.Failed(e.reason)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Vocabulary not installed", e)
                VocabularyState.Failed(VocabularyException.Reason.READ)
            }
        }
    }

    /** Removes the vocabulary [pair] from the database. */
    fun deleteVocabulary(pair: String) {
        val title = installed.value.firstOrNull { it.pair == pair }?.title ?: return
        viewModelScope.launch {
            _vocabulary.value = try {
                graph.deleteVocabulary(pair)
                VocabularyState.Deleted(title)
            } catch (e: Exception) {
                Log.w(TAG, "Vocabulary not deleted", e)
                VocabularyState.Failed(VocabularyException.Reason.READ)
            }
        }
    }

    fun dismissVocabulary() {
        if (_vocabulary.value != VocabularyState.Loading) _vocabulary.value = null
    }

    /** The file name of a picked document, for the list of vocabularies. */
    private fun displayName(uri: Uri): String {
        val resolver = getApplication<Application>().contentResolver
        val name = try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
        return name ?: uri.lastPathSegment ?: uri.toString()
    }

    fun resetProgress() {
        graph.updateProgress { Progress() }
    }

    fun previewSpeech() {
        viewModelScope.launch {
            val word = courseSet.value?.allWords?.firstOrNull() ?: return@launch
            speaker.speak(word.target, graph.targetLocale, settings.value.speechRate)
        }
    }

    override fun onCleared() {
        closeSession()
    }

    companion object {
        const val REVIEW_SIZE = 10
        private const val TAG = "AppViewModel"
        /** Real backups are a few kilobytes; anything much larger is not one. */
        private const val MAX_BACKUP_BYTES = 5 * 1024 * 1024
    }
}
