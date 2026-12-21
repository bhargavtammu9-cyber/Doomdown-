package com.spacejump.app.service

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Says SpaceJump's answers and short progress notes out loud with the phone's own text to speech.
 * While it speaks, [onSpeaking] tells the listener to ignore what the microphone hears, so
 * SpaceJump doesn't take its own voice for the user's.
 */
class Speaker(
    context: Context,
    private val language: String,
    /** What is being said now, or null once it has finished. */
    private val onSpeaking: (String?) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private var pending: String? = null
    private var count = 0
    private var active = 0
    private var current = ""

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        main.post {
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                val locale = language.takeIf { it.isNotBlank() }?.let { Locale.forLanguageTag(it) } ?: Locale.getDefault()
                if (tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE) tts.language = locale
                tts.setSpeechRate(1.1f)
                pending?.let { say(it) }
            }
            pending = null
        }
    }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                main.post {
                    active++
                    onSpeaking(current)
                }
            }

            override fun onDone(utteranceId: String?) = finished()

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finished()

            override fun onStop(utteranceId: String?, interrupted: Boolean) = finished()
        })
    }

    private fun finished() {
        main.post {
            if (active > 0 && --active == 0) {
                // The microphone can still catch the end of the sound for a moment.
                main.postDelayed({ if (active == 0) onSpeaking(null) }, ECHO_TAIL_MS)
            }
        }
    }

    /** Speaks [text], replacing anything still being said. */
    fun say(text: String) {
        val clean = com.spacejump.app.agent.Spoken.inLanguage(text.trim(), language)
        if (clean.isEmpty()) return
        if (!ready) {
            pending = clean
            return
        }
        current = clean
        tts.speak(clean, TextToSpeech.QUEUE_FLUSH, Bundle(), "sj-${count++}")
    }

    fun quiet() {
        if (ready) tts.stop()
    }

    fun shutdown() {
        main.removeCallbacksAndMessages(null)
        tts.stop()
        tts.shutdown()
        onSpeaking(null)
    }

    private companion object {
        const val ECHO_TAIL_MS = 350L
    }
}
