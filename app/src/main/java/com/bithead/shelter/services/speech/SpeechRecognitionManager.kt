package com.bithead.shelter.services.speech

import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import com.bithead.shelter.ai.SpeechPreferences

internal interface SpeechEngine {
    val android: SpeechRecognizer? get() = null
    fun setRecognitionListener(callback: RecognitionListener)
    fun startListening(intent: Intent)
    fun cancel()
    fun destroy()
}

private class AndroidSpeechEngine(override val android: SpeechRecognizer) : SpeechEngine {
    override fun setRecognitionListener(callback: RecognitionListener) = android.setRecognitionListener(callback)
    override fun startListening(intent: Intent) = android.startListening(intent)
    override fun cancel() = android.cancel()
    override fun destroy() = android.destroy()
}

internal object SpeechRecognitionManager {
    fun pack(context: Context) = SpeechModelManager.selected(context, SpeechPreferences.language.value)

    fun offlineAvailable(context: Context) = pack(context) != null ||
        (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))

    // Screen-off sessions always pass offline=true, even when the foreground user allows network speech.
    fun open(context: Context, offline: Boolean): SpeechEngine {
        if (offline) {
            pack(context)?.let { return VoskSpeechEngine(context.applicationContext, it) }
            check(Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context))
            return AndroidSpeechEngine(SpeechRecognizer.createOnDeviceSpeechRecognizer(context))
        }
        return AndroidSpeechEngine(SpeechRecognizer.createSpeechRecognizer(context))
    }
}
