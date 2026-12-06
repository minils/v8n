// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y

import android.app.Application
import android.content.Context
import de.minils.v8y.data.BackupException
import de.minils.v8y.data.CourseRepository
import de.minils.v8y.data.CourseSet
import de.minils.v8y.data.InstalledVocabulary
import de.minils.v8y.data.PairImport
import de.minils.v8y.data.importablePart
import de.minils.v8y.data.Progress
import de.minils.v8y.data.ProgressBackup
import de.minils.v8y.data.ProgressStore
import de.minils.v8y.data.Settings
import de.minils.v8y.data.SettingsStore
import de.minils.v8y.data.VocabularyDatabase
import de.minils.v8y.data.VocabularyException
import de.minils.v8y.playback.EmojiArtwork
import de.minils.v8y.playback.LessonAudio
import de.minils.v8y.playback.LibraryStrings
import de.minils.v8y.playback.MediaTree
import de.minils.v8y.playback.PlaybackGuard
import de.minils.v8y.playback.Playlist
import de.minils.v8y.playback.Playlists
import de.minils.v8y.tts.Speaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** The app's [AppGraph]. */
val Context.graph: AppGraph get() = (applicationContext as V8yApp).graph

class V8yApp : Application() {
    val graph: AppGraph by lazy { AppGraph(this) }
}

/**
 * Objects that live as long as the app process: data, speech output and the lesson audio.
 *
 * Lesson audio must keep playing when the activity is gone (screen off, Android Auto), so it
 * cannot live in a view model. Everything here is used on the main thread.
 */
class AppGraph(private val app: Application) {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val repository = CourseRepository(VocabularyDatabase(app))
    private val settingsStore = SettingsStore(app)
    val settings: StateFlow<Settings> = settingsStore.settings

    val speaker = Speaker(app)

    private val _installed = MutableStateFlow(repository.installed())

    /** The vocabularies in the database (settings list). */
    val installed: StateFlow<List<InstalledVocabulary>> = _installed.asStateFlow()

    private val _courseSet = MutableStateFlow(loadPair(settings.value.pair))

    /** The selected vocabulary; null while none is installed. */
    val courseSet: StateFlow<CourseSet?> = _courseSet.asStateFlow()

    private var progressStore: ProgressStore? = courseSet.value?.let { ProgressStore(app.filesDir, it.pair, scope) }
    private val _progress = MutableStateFlow(progressStore?.progress?.value ?: Progress())
    val progress: StateFlow<Progress> = _progress.asStateFlow()
    private var progressJob: Job? = null

    val targetLocale: Locale get() = Locale.forLanguageTag(courseSet.value?.targetLanguage.orEmpty())
    val baseLocale: Locale get() = Locale.forLanguageTag(courseSet.value?.baseLanguage.orEmpty())

    val audio = LessonAudio(
        scope = scope,
        speaker = speaker,
        locales = { targetLocale to baseLocale },
        settings = { settings.value },
        nextPlaylist = { playlist -> courseSet.value?.let { Playlists.next(it, playlist) } },
        prefs = app.getSharedPreferences("playback", Context.MODE_PRIVATE),
    )

    private val guard = PlaybackGuard(app, onPause = { audio.pause() }, onResume = { audio.current.value?.play() })

    private val artwork = EmojiArtwork()

    private var voiceJob: Job? = null

    init {
        observeProgress()
        checkVoices()
        scope.launch { audio.playing.collect(guard::onPlayingChanged) }
    }

    /** The vocabulary [pair] if it is installed, otherwise the first installed one. */
    private fun loadPair(pair: String): CourseSet? {
        val pairs = _installed.value.map { it.pair }
        val chosen = if (pair in pairs) pair else pairs.firstOrNull() ?: return null
        return repository.load(chosen)
    }

    /** Makes [set] the selected vocabulary, with its progress. */
    private fun select(set: CourseSet?) {
        // An updated vocabulary keeps its progress store, which may still be writing.
        val samePair = set != null && set.pair == _courseSet.value?.pair
        audio.clear()
        _courseSet.value = set
        if (!samePair) {
            progressStore = set?.let { ProgressStore(app.filesDir, it.pair, scope) }
            observeProgress()
        }
        if (set != null && settings.value.pair != set.pair) settingsStore.update { it.copy(pair = set.pair) }
        voiceJob?.cancel()
        checkVoices()
    }

    private fun observeProgress() {
        progressJob?.cancel()
        val store = progressStore
        if (store == null) {
            _progress.value = Progress()
            return
        }
        progressJob = scope.launch {
            store.progress.collect { _progress.value = it }
        }
    }

    /** Changes the progress of the selected vocabulary; does nothing while none is installed. */
    fun updateProgress(transform: (Progress) -> Progress) {
        progressStore?.update(transform)
    }

    // --- vocabularies --------------------------------------------------------------

    /**
     * Checks the vocabulary file [text], stores it in the database (replacing one with the same
     * pair) and selects it. [source] is the file name or URL it came from. Throws
     * [VocabularyException] if the file cannot be used.
     *
     * With [updateOf], the file is an update of that installed vocabulary: it must have the
     * same pair, and it is only installed if its content version is newer.
     */
    suspend fun installVocabulary(text: String, source: String, updateOf: String? = null): InstallResult {
        val set = withContext(Dispatchers.IO) { CourseRepository.read(text) }
        val previous = _installed.value.firstOrNull { it.pair == set.pair }
        if (updateOf != null) {
            if (set.pair != updateOf) throw VocabularyException(VocabularyException.Reason.OTHER_VOCABULARY, set.pair)
            if (previous != null && set.version <= previous.version) return InstallResult(previous, previous.version, installed = false)
        }
        val (installed, loaded) = withContext(Dispatchers.IO) {
            repository.install(set, source)
            repository.installed() to repository.load(set.pair)
        }
        _installed.value = installed
        select(loaded)
        return InstallResult(installed.first { it.pair == set.pair }, previous?.version, installed = true)
    }

    /** Removes the vocabulary [pair]. Its progress stays, for when it is installed again. */
    suspend fun deleteVocabulary(pair: String) {
        withContext(Dispatchers.IO) { repository.delete(pair) }
        _installed.value = withContext(Dispatchers.IO) { repository.installed() }
        if (courseSet.value?.pair == pair) select(loadPair(""))
    }

    // --- export and import ---------------------------------------------------------

    /** The progress of all installed vocabularies as backup JSON. */
    fun exportProgress(now: Long = System.currentTimeMillis()): String {
        val current = courseSet.value?.pair
        val pairs = _installed.value.map { it.pair }.associateWith { pair ->
            if (pair == current) progress.value else ProgressStore.read(app.filesDir, pair)
        }
        return ProgressBackup.encode(ProgressBackup.create(BuildConfig.VERSION_NAME, now, pairs))
    }

    /**
     * Checks a backup and returns what would be imported, per installed vocabulary.
     * Throws [BackupException] if the file cannot be used.
     */
    fun prepareImport(text: String): List<PairImport> {
        val backup = ProgressBackup.decode(text)
        val imports = backup.pairs.mapNotNull { (pair, progress) ->
            repository.load(pair)?.let { importablePart(pair, progress, it) }
        }
        if (imports.isEmpty()) throw BackupException(BackupException.Reason.EMPTY)
        return imports
    }

    /** Replaces the progress of the imported language pairs. */
    fun applyImport(imports: List<PairImport>) {
        val current = courseSet.value?.pair
        for (import in imports) {
            val store = progressStore
            if (import.pair == current && store != null) {
                store.update { import.progress }
            } else {
                ProgressStore(app.filesDir, import.pair, scope).update { import.progress }
            }
        }
    }

    /** (Re)selects the speech engine; call after voices or engines may have changed. */
    fun checkVoices() {
        if (voiceJob?.isActive == true) return
        if (courseSet.value == null) return
        voiceJob = scope.launch {
            val status = speaker.prepare(targetLocale, settings.value.ttsEngine)
            if (!status.targetAvailable) {
                // Some engines report their voices only a moment after start-up.
                delay(VOICE_RECHECK_DELAY_MS)
                speaker.prepare(targetLocale, settings.value.ttsEngine)
            }
        }
    }

    fun updateSettings(transform: (Settings) -> Settings) {
        val oldPair = settings.value.pair
        val oldEngine = settings.value.ttsEngine
        settingsStore.update(transform)
        if (settings.value.ttsEngine != oldEngine) {
            voiceJob?.cancel()
            checkVoices()
        }
        val newPair = settings.value.pair
        if (newPair != oldPair && newPair != courseSet.value?.pair) {
            repository.load(newPair)?.let(::select)
        }
    }

    // --- media library (notification, Android Auto) ----------------------------------

    fun libraryStrings() = LibraryStrings(
        courses = app.getString(R.string.courses),
        practice = app.getString(R.string.auto_practice),
        review = app.getString(R.string.auto_review),
        words = { n -> app.resources.getQuantityString(R.plurals.word_count, n, n) },
    )

    fun mediaTree() =
        MediaTree(courseSet.value ?: CourseSet.EMPTY, progress.value, libraryStrings(), artwork::png, audio.lastPosition()?.first)

    fun resolvePlaylist(id: String): Playlist? =
        courseSet.value?.let { Playlists.resolve(id, it, progress.value, libraryStrings()) }

    /** Loads the playlist that was played last, if it still exists. */
    fun restoreLastPlaylist() {
        if (audio.current.value != null) return
        val (id, index) = audio.lastPosition() ?: return
        val playlist = resolvePlaylist(id) ?: return
        audio.load(playlist, index)
    }

    private companion object {
        const val VOICE_RECHECK_DELAY_MS = 1500L
    }
}

/**
 * Outcome of [AppGraph.installVocabulary]: the vocabulary as it is installed now, the content
 * version installed before (null if it is new), and whether anything was stored (false: an
 * update found no newer version).
 */
data class InstallResult(val vocabulary: InstalledVocabulary, val previousVersion: Int?, val installed: Boolean)
