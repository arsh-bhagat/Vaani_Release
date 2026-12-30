package com.bithead.shelter.services.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bithead.shelter.ai.SafewordMatcher
import com.bithead.shelter.ai.SpeechPreferences

/** Isolated, one-shot listener. The only output is a message for the practice dialog. */
internal class SafewordPractice {
    var message by mutableStateOf<String?>(null)
        private set
    val visible get() = message != null
    var listening by mutableStateOf(false)
        private set
    private var engine: SpeechEngine? = null
    private val handler = Handler(Looper.getMainLooper())

    fun open() { message = "Press Start and wait for the microphone before speaking." }

    fun start(context: Context, intent: Intent, phrase: String, seconds: Int) {
        if (!visible || listening || seconds <= 0) return
        listening = true
        message = "Opening microphone…"
        val timeout = seconds * 1000L
        val deadline = SystemClock.elapsedRealtime() + timeout
        try {
            val speech = SpeechRecognitionManager.open(context, SpeechPreferences.offlineSpeechOnly.value)
            engine = speech
            handler.postDelayed({ if (engine === speech) finish(MISSED) }, timeout)
            speech.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (engine === speech) message = "Microphone listening"
                }

                override fun onResults(results: Bundle?) {
                    if (engine !== speech) return
                    val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val match = SystemClock.elapsedRealtime() < deadline && SafewordMatcher.matches(heard, phrase)
                    finish(if (match) "Safeword recognized. No alert sent." else MISSED)
                }

                override fun onError(error: Int) {
                    if (engine !== speech) return
                    finish(when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> MISSED
                        else -> UNAVAILABLE
                    })
                }

                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onEndOfSpeech() {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            speech.startListening(intent)
        } catch (_: Exception) {
            finish(UNAVAILABLE)
        }
    }

    fun finish(result: String? = null) {
        handler.removeCallbacksAndMessages(null)
        val current = engine
        engine = null
        runCatching { current?.cancel() }
        runCatching { current?.destroy() }
        listening = false
        message = result
    }

    companion object {
        const val MISSED = "Safeword not recognized. Try again after the microphone opens."
        const val UNAVAILABLE = "Check microphone access, other audio apps and speech language availability."
    }
}
