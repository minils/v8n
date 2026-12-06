// SPDX-FileCopyrightText: 2026 minils
// SPDX-License-Identifier: Apache-2.0

package de.minils.v8y.tts

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** An installed text-to-speech engine. */
data class TtsEngine(val packageName: String, val label: String)

/** Result of choosing an engine for a language. */
data class VoiceStatus(
    /** Engine that is used for speaking, null if no engine could be started. */
    val engine: TtsEngine?,
    /** True if [engine] has a voice for the target language. */
    val targetAvailable: Boolean,
    /** All engines installed on the device. */
    val engines: List<TtsEngine>,
)

/**
 * Coroutine wrapper around Android's [TextToSpeech].
 *
 * Devices often ship several engines (e.g. Samsung and Google). The system default engine
 * does not necessarily have a voice for the language being learned, so [prepare] picks an
 * engine that supports it, unless the user chose one explicitly.
 *
 * [speak] suspends until the utterance has finished, which makes it easy to play a lesson
 * as a sequence of words and sentences in different languages.
 */
class Speaker(context: Context) {

    private val appContext = context.applicationContext
    private val pending = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val engineLock = Mutex()

    @Volatile
    private var tts: TextToSpeech? = null

    @Volatile
    private var currentUtterance: String? = null

    private val _status = MutableStateFlow<VoiceStatus?>(null)
    val status: StateFlow<VoiceStatus?> = _status.asStateFlow()

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String) = Unit

        override fun onDone(utteranceId: String) {
            pending.remove(utteranceId)?.complete(true)
        }

        @Suppress("OVERRIDE_DEPRECATION")
        override fun onError(utteranceId: String) {
            pending.remove(utteranceId)?.complete(false)
        }

        override fun onError(utteranceId: String, errorCode: Int) {
            pending.remove(utteranceId)?.complete(false)
        }

        override fun onStop(utteranceId: String, interrupted: Boolean) {
            pending.remove(utteranceId)?.complete(false)
        }
    }

    /**
     * Chooses the engine for [target]. With [preferredEngine] set, that engine is used.
     * Otherwise the current or system default engine is kept if it supports [target]; if
     * not, the first installed engine that does is used.
     */
    suspend fun prepare(target: Locale, preferredEngine: String?): VoiceStatus = engineLock.withLock {
        val preferred = preferredEngine?.takeIf { it.isNotEmpty() }
        val started = mutableMapOf<String, TextToSpeech>()
        val current = tts
        val currentPkg = currentPackage
        var defaultPkg: String? = null
        if (current != null && currentPkg != null) {
            started[currentPkg] = current
        } else {
            start(null)?.let { instance ->
                // Some systems report no default engine; keep the instance under a placeholder key.
                defaultPkg = instance.defaultEngine ?: ""
                started[defaultPkg!!] = instance
            }
        }
        val probe = started.values.firstOrNull()
        val engines = probe?.engines.orEmpty().map { TtsEngine(it.name, it.label) }
        if (defaultPkg == null) defaultPkg = probe?.defaultEngine
        val order = (listOfNotNull(preferred, currentPkg, defaultPkg) + engines.map { it.packageName }).distinct()

        var chosenPkg: String? = null
        var available = false
        for (pkg in order) {
            val instance = started[pkg] ?: (if (pkg.isEmpty()) null else start(pkg)?.also { started[pkg] = it }) ?: continue
            val ok = supports(instance, target)
            if (chosenPkg == null || ok) {
                chosenPkg = pkg
                available = ok
            }
            if (ok) break
            // An explicit choice is kept even without a voice, so the user sees the warning.
            if (pkg == preferred) break
        }

        val chosen = chosenPkg?.let { started[it] }
        started.values.filter { it !== chosen }.forEach { runCatching { it.shutdown() } }
        tts = chosen
        currentPackage = chosenPkg

        val info = chosenPkg?.let { pkg -> engines.firstOrNull { it.packageName == pkg } ?: TtsEngine(pkg, pkg.ifEmpty { "System" }) }
        Log.i(TAG, "Engine ${chosenPkg ?: "none"} for $target: available=$available")
        VoiceStatus(info, available, engines).also { _status.value = it }
    }

    @Volatile
    private var currentPackage: String? = null

    /** Starts an engine (null = system default) and waits for its initialisation. */
    private suspend fun start(enginePackage: String?): TextToSpeech? {
        val ready = CompletableDeferred<Boolean>()
        val instance = try {
            if (enginePackage == null) {
                TextToSpeech(appContext) { ready.complete(it == TextToSpeech.SUCCESS) }
            } else {
                TextToSpeech(appContext, { ready.complete(it == TextToSpeech.SUCCESS) }, enginePackage)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not create engine $enginePackage", e)
            return null
        }
        val ok = withTimeoutOrNull(INIT_TIMEOUT_MS) { ready.await() } ?: false
        if (!ok) {
            runCatching { instance.shutdown() }
            return null
        }
        instance.setOnUtteranceProgressListener(listener)
        // Lessons are media playback: route them like music (car, Bluetooth, media volume).
        instance.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        return instance
    }

    /**
     * Speaks [text] in [locale] and suspends until it has been spoken.
     * Returns false if speaking failed or was interrupted.
     */
    suspend fun speak(text: String, locale: Locale, rate: Float): Boolean {
        val engine = tts ?: engineLock.withLock { tts } ?: return false
        val id = UUID.randomUUID().toString()
        val done = CompletableDeferred<Boolean>()
        pending[id] = done
        val queued = synchronized(this) {
            val langResult = engine.setLanguage(locale)
            if (langResult < TextToSpeech.LANG_AVAILABLE) {
                Log.w(TAG, "Language $locale not available ($langResult)")
            }
            engine.setSpeechRate(rate)
            currentUtterance = id
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS
        }
        if (!queued) {
            pending.remove(id)
            return false
        }
        return try {
            done.await()
        } catch (e: CancellationException) {
            pending.remove(id)
            // Only silence the engine if no newer utterance has replaced this one.
            if (currentUtterance == id) engine.stop()
            throw e
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        pending.values.forEach { it.complete(false) }
        pending.clear()
        runCatching { tts?.shutdown() }
        tts = null
    }

    companion object {
        private const val TAG = "Speaker"
        private const val INIT_TIMEOUT_MS = 5000L

        /**
         * True if [engine] can speak [locale]. Some engines answer the language query
         * conservatively, so installed voices are checked as well.
         */
        fun supports(engine: TextToSpeech, locale: Locale): Boolean {
            val code = runCatching { engine.isLanguageAvailable(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (code >= TextToSpeech.LANG_AVAILABLE) return true
            val iso3 = runCatching { locale.isO3Language }.getOrDefault("")
            val voices = runCatching { engine.voices }.getOrNull().orEmpty()
            return voices.any { voice ->
                val lang = voice.locale.language
                val sameLanguage = lang == locale.language || (iso3.isNotEmpty() && lang == iso3)
                sameLanguage && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features.orEmpty()
            }
        }
    }
}
