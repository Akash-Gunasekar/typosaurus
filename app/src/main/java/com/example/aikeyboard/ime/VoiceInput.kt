package com.example.aikeyboard.ime

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.example.aikeyboard.core.dictation.PersonalDictionary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Voice typing through the phone's speech recognition service (usually Google's). Must be used from the
 * main thread. Audio goes to that service, not to the AI provider; nothing is recorded by this app.
 *
 * Android's recogniser ends a session at the first pause, so this class keeps listening: each time a session
 * ends it keeps the words and starts the next one. Nothing is typed until [stop] (everything said is delivered
 * at once) and [cancel] throws it all away.
 */
class VoiceInput(private val context: Context, private val onText: (String) -> Unit) {

    sealed interface State {
        data object Idle : State
        data class Listening(val partial: String = "", val level: Float = 0f) : State
        data class Error(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var active = false
    private var userStopped = false
    private var failures = 0
    private var generation = 0
    private val said = StringBuilder()
    /** Latest partial of the current session, not yet confirmed by a final result. */
    private var pending = ""
    private var language: String? = null
    private var terms: List<String> = emptyList()

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** [language] is an ISO code such as "en" or "ta" (null = the phone's language); [terms] bias recognition toward the user's own words. */
    fun start(language: String? = null, terms: List<String> = emptyList()) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _state.value = State.Error("No speech recognition service on this phone")
            return
        }
        this.language = language
        this.terms = terms
        said.clear()
        pending = ""
        active = true
        userStopped = false
        failures = 0
        _state.value = State.Listening()
        listen()
    }

    /** Finish: everything said so far is typed. */
    fun stop() {
        if (!active) return
        userStopped = true
        handler.removeCallbacks(restart)
        recognizer?.stopListening()
        // The final result normally follows; if it does not (between two sessions, or a stuck service), deliver anyway.
        handler.postDelayed({ if (active) finish() }, 1_500)
    }

    /** Abandon the session without typing anything. */
    fun cancel() {
        teardown()
        _state.value = State.Idle
    }

    fun dismissError() { if (_state.value is State.Error) _state.value = State.Idle }

    fun destroy() = cancel()

    // ---- sessions ---------------------------------------------------------------------------------

    /** [fresh] replaces the recogniser (after an error); otherwise the same one is reused, which restarts faster. */
    private fun listen(fresh: Boolean = true) {
        if (fresh || recognizer == null) {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply { setRecognitionListener(Listener(++generation)) }
        }
        recognizer?.apply {
            startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false) // the online model is the accurate one
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                    // Hints only; many services ignore them, which is why sessions are restarted below.
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 8_000L)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 8_000L)
                    .apply {
                        language?.let { putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
                        if (terms.isNotEmpty() && Build.VERSION.SDK_INT >= 33) {
                            putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(terms.take(100)))
                        }
                    },
            )
        }
    }

    private var restartFresh = true
    private val restart = Runnable { if (active && !userStopped) listen(restartFresh) }

    private fun restartSoon(delayMs: Long = 40, fresh: Boolean) {
        handler.removeCallbacks(restart)
        restartFresh = fresh
        handler.postDelayed(restart, delayMs)
    }

    private fun append(words: String) {
        if (said.isNotEmpty()) said.append(' ')
        said.append(words.trim())
    }

    /** The service ended without a final result: keep the last partial instead of losing it. */
    private fun keepPending() {
        if (pending.isNotBlank()) append(pending)
        pending = ""
    }

    private fun teardown() {
        active = false
        userStopped = false
        handler.removeCallbacksAndMessages(null)
        generation++
        recognizer?.destroy()
        recognizer = null
        said.clear()
        pending = ""
    }

    private fun finish() {
        keepPending()
        val text = said.toString().trim()
        teardown()
        if (text.isEmpty()) {
            _state.value = State.Error("Didn't catch that — tap the mic to try again")
        } else {
            _state.value = State.Idle
            onText(text)
        }
    }

    private fun fail(message: String) {
        teardown()
        _state.value = State.Error(message)
    }

    /** Callbacks from a recogniser that has since been replaced or destroyed are ignored. */
    private inner class Listener(private val gen: Int) : RecognitionListener {
        private val current get() = active && gen == generation

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onRmsChanged(rmsdB: Float) {
            if (!current) return
            val s = _state.value as? State.Listening ?: return
            _state.value = s.copy(level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (!current) return
            val s = _state.value as? State.Listening ?: return
            val now = partialResults.guesses().firstOrNull()?.takeIf { it.isNotBlank() } ?: return
            pending = now.trim()
            _state.value = s.copy(partial = (said.toString() + " " + pending).trim())
        }

        override fun onResults(results: Bundle?) {
            if (!current) return
            failures = 0
            val best = PersonalDictionary.pickBest(results.guesses(), terms)?.takeIf { it.isNotBlank() }
            if (best != null) append(best) else keepPending()
            pending = ""
            (_state.value as? State.Listening)?.let { _state.value = it.copy(partial = said.toString()) }
            if (userStopped) finish() else restartSoon(fresh = false)
        }

        override fun onError(error: Int) {
            if (!current) return
            // Words heard before the error still count.
            keepPending()
            if (userStopped) { finish(); return }
            when (error) {
                // A pause with nothing said: not an error, keep listening until the user says otherwise.
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> restartSoon(fresh = false)
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> fail("Allow the microphone in Settings › Keyboard")
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                    fail("The phone's voice typing doesn't support this language — add a Groq key in Settings › Voice")
                // Busy, network, server or a hiccup in the service: try again with a fresh recogniser. Only the
                // user ends listening, unless nothing at all has been heard after many attempts.
                else -> {
                    failures++
                    if (said.isEmpty() && failures > MAX_FAILURES_WITHOUT_TEXT) {
                        fail(
                            if (error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT)
                                "Network problem — voice typing needs a connection" else "Voice typing failed — try again",
                        )
                    } else {
                        restartSoon(delayMs = minOf(250L * failures, 2_000L), fresh = true)
                    }
                }
            }
        }

        private fun Bundle?.guesses(): List<String> =
            this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
    }

    private companion object {
        const val MAX_FAILURES_WITHOUT_TEXT = 8
    }
}
