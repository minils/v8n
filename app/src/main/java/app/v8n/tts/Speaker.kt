package app.v8n.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Thin coroutine wrapper around Android's [TextToSpeech].
 *
 * [speak] suspends until the utterance has finished, which makes it easy to play a
 * lesson as a sequence of words and sentences in different languages.
 */
class Speaker(context: Context) {

    enum class State { INITIALIZING, READY, FAILED }

    private val _state = MutableStateFlow(State.INITIALIZING)
    val state: StateFlow<State> = _state.asStateFlow()

    private val pending = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    @Volatile
    private var currentUtterance: String? = null

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        _state.value = if (status == TextToSpeech.SUCCESS) State.READY else State.FAILED
    }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) = Unit

            override fun onDone(utteranceId: String) {
                pending.remove(utteranceId)?.complete(true)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) {
                pending.remove(utteranceId)?.complete(false)
            }

            override fun onError(utteranceId: String, errorCode: Int) {
                pending.remove(utteranceId)?.complete(false)
            }

            override fun onStop(utteranceId: String, interrupted: Boolean) {
                pending.remove(utteranceId)?.complete(false)
            }
        })
    }

    private suspend fun awaitInit(): Boolean =
        state.first { it != State.INITIALIZING } == State.READY

    /** True if the engine has a voice for [locale] (possibly after downloading data). */
    suspend fun isLanguageAvailable(locale: Locale): Boolean {
        if (!awaitInit()) return false
        val result = tts.isLanguageAvailable(locale)
        return result >= TextToSpeech.LANG_AVAILABLE
    }

    /**
     * Speaks [text] in [locale] and suspends until it has been spoken.
     * Returns false if speaking failed or was interrupted.
     */
    suspend fun speak(text: String, locale: Locale, rate: Float): Boolean {
        if (!awaitInit()) return false
        val id = UUID.randomUUID().toString()
        val done = CompletableDeferred<Boolean>()
        pending[id] = done
        val queued = synchronized(tts) {
            val langResult = tts.setLanguage(locale)
            if (langResult < TextToSpeech.LANG_AVAILABLE) {
                Log.w(TAG, "Language $locale not available ($langResult)")
            }
            tts.setSpeechRate(rate)
            currentUtterance = id
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS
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
            if (currentUtterance == id) tts.stop()
            throw e
        }
    }

    fun stop() {
        if (_state.value == State.READY) tts.stop()
    }

    fun shutdown() {
        pending.values.forEach { it.complete(false) }
        pending.clear()
        tts.shutdown()
    }

    private companion object {
        const val TAG = "Speaker"
    }
}
