package com.spacejump.app.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.spacejump.app.agent.ListenMode

/**
 * Listens continuously with Android's own speech recognizer. Each sentence arrives as a stream
 * of partial transcripts, then one final transcript; listening then starts again by itself.
 * While SpaceJump itself is speaking ([speaking]), words that are only its own voice are
 * ignored; anything else means the user is talking over it, and [onBargeIn] stops the voice.
 * Must be created and used on the main thread.
 */
class SpeechListener(
    private val context: Context,
    private val language: String,
    private val onPartial: (String) -> Unit,
    /** A finished sentence, and the recognizer's other guesses for it. */
    private val onFinal: (String, List<String>) -> Unit,
    private val onProblem: (String) -> Unit,
    /** The microphone heard a voice start, before any words are known. */
    private val onVoice: () -> Unit = {},
    /** A recognizer error worth writing to the session log, to tell why something wasn't heard. */
    private val onNote: (String) -> Unit = {},
    /** Picks the best of the recognizer's guesses for a finished sentence. */
    private val choose: (List<String>) -> String = { it.firstOrNull().orEmpty() },
    /** The user started talking while SpaceJump was speaking. */
    private val onBargeIn: () -> Unit = {},
    /**
     * Hands-free mode: use the phone's on-device recognizer whenever it can hear this language,
     * so audio heard while waiting for the wake phrase stays on the phone.
     */
    private val preferOffline: Boolean = false,
) {
    /** App names and command words the recognizer is asked to expect (Android 13 and newer). */
    var bias: List<String> = emptyList()

    private companion object {
        const val VOICE_EVERY_MS = 700L
        const val RESTART_MS = 50L
    }

    /** What SpaceJump is saying right now, or null when it is quiet. */
    var speaking: String? = null

    /** Ignores SpaceJump's own voice. Other words while it speaks stop the voice, and are heard. */
    private fun ownVoice(text: String): Boolean {
        val now = speaking ?: return false
        if (com.spacejump.app.agent.Echo.isEcho(text, now)) return true
        speaking = null
        onBargeIn()
        return false
    }

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var running = false
    private var heardInSentence = false
    private var lastVoiceAt = 0L
    private var mode = ListenMode.Mode.ONLINE
    private var offlineSince = 0L
    /** False once the offline recognizer turned out to lack the language. */
    private var offlineUsable = true

    private fun offlineAvailable(): Boolean =
        offlineUsable && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    private fun switchTo(next: ListenMode.Mode) {
        if (next == mode) return
        mode = next
        if (next == ListenMode.Mode.OFFLINE) {
            offlineSince = android.os.SystemClock.elapsedRealtime()
            onNote("No internet, so I'm listening with the phone's offline recognizer")
        } else {
            onNote("Listening online again")
        }
    }

    fun start() {
        if (running) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onProblem("No speech recognizer is available on this phone")
            return
        }
        running = true
        if (preferOffline && offlineAvailable()) {
            mode = ListenMode.Mode.OFFLINE
            offlineSince = android.os.SystemClock.elapsedRealtime()
        }
        create()
        listen()
    }

    fun stop() {
        running = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
    }

    private fun create() {
        recognizer?.destroy()
        val offline = mode == ListenMode.Mode.OFFLINE && offlineAvailable() &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
        recognizer = (if (offline) SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context))
            .also { it.setRecognitionListener(listener) }
    }

    private fun listen() {
        if (!running) return
        if (!(preferOffline && offlineUsable) && ListenMode.retryOnline(mode, offlineSince, android.os.SystemClock.elapsedRealtime())) {
            switchTo(ListenMode.Mode.ONLINE)
            create()
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            if (bias.isNotEmpty() && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(bias))
            }
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1000L)
            if (language.isNotBlank()) putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        }
        heardInSentence = false
        try {
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            restart(600, recreate = true)
        }
    }

    private fun restart(delayMs: Long, recreate: Boolean) {
        if (!running) return
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({
            if (!running) return@postDelayed
            if (recreate) create()
            listen()
        }, delayMs)
    }

    private fun voice() {
        if (speaking != null) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastVoiceAt < VOICE_EVERY_MS) return
        lastVoiceAt = now
        onVoice()
    }

    private fun firstResult(bundle: Bundle?): String =
        bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = voice()

        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            val text = firstResult(partialResults)
            if (text.isNotBlank() && !ownVoice(text)) {
                heardInSentence = true
                onPartial(text)
            }
        }

        override fun onResults(results: Bundle?) {
            val guesses = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val text = if (guesses.size > 1) choose(guesses) else firstResult(results)
            val echo = text.isNotBlank() && ownVoice(text)
            if (!echo && guesses.isNotEmpty() && text != guesses[0].trim()) onNote("Heard \u201C${guesses[0]}\u201D, took it as \u201C$text\u201D")
            if (echo) {
                if (text.isNotBlank()) onNote("Ignored while speaking: $text")
            } else if (text.isNotBlank() || heardInSentence) {
                onFinal(text, guesses.map { it.trim() }.filter { it.isNotEmpty() && it != text }.take(3))
            }
            heardInSentence = false
            restart(RESTART_MS, recreate = false)
        }

        override fun onError(error: Int) {
            if (heardInSentence && speaking == null) onFinal("", emptyList())
            heardInSentence = false
            if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                onNote("Speech recognizer error $error, listening again")
            }
            if (ListenMode.packMissing(error) && mode == ListenMode.Mode.OFFLINE) {
                offlineUsable = false
                onNote("The phone has no offline speech pack for this language. Without internet I can't hear you")
            }
            ListenMode.afterError(mode, error, offlineAvailable())?.let { next ->
                switchTo(next)
                restart(RESTART_MS, recreate = true)
                return
            }
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> restart(RESTART_MS, recreate = false)
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> restart(400, recreate = true)
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    onProblem("Microphone permission is missing")
                    stop()
                }
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> {
                    onProblem("Speech recognition needs the network right now")
                    restart(1500, recreate = true)
                }
                else -> restart(500, recreate = true)
            }
        }
    }
}
