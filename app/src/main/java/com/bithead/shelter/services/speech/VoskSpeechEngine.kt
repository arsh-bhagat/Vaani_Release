package com.bithead.shelter.services.speech

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

/** Serialize native model and decoder access. Release the microphone before handing off to evidence capture. */
internal class VoskSpeechEngine(private val app: Context, private val pack: VoicePack) : SpeechEngine {
    companion object {
        private const val RATE = 16000
        private val worker = Executors.newSingleThreadScheduledExecutor()
        private var cached: Model? = null
        private var language: VoicePack? = null
        private var generation = 0L

        private fun load(app: Context, pack: VoicePack): Model {
            val ticket = ++generation
            worker.schedule({
                if (ticket == generation) {
                    cached?.close()
                    cached = null
                }
            }, 2, TimeUnit.MINUTES)
            if (language != pack) {
                cached?.close()
                cached = null
            }
            language = pack
            return cached ?: Model(SpeechModelManager.prepare(app, pack).path).also { cached = it }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var listener: RecognitionListener? = null
    @Volatile private var epoch = 0L
    private var input: AudioRecord? = null

    override fun setRecognitionListener(callback: RecognitionListener) { listener = callback }

    fun prepare(done: (Boolean) -> Unit) {
        worker.execute {
            if (listener == null) return@execute
            val ready = runCatching { load(app, pack) }.isSuccess
            main.post { if (listener != null) done(ready) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun microphone(): AudioRecord {
        val channel = AudioFormat.CHANNEL_IN_MONO
        val pcm = AudioFormat.ENCODING_PCM_16BIT
        val minimum = AudioRecord.getMinBufferSize(RATE, channel, pcm)
        check(minimum > 0)
        return AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, channel, pcm, maxOf(minimum, 16000))
    }

    override fun startListening(intent: Intent) {
        cancel()
        val token = epoch
        worker.execute {
            try {
                if (epoch != token) return@execute
                Recognizer(load(app, pack), RATE.toFloat()).use { decoder ->
                    if (epoch != token) return@execute
                    val audio = microphone()
                    try {
                        synchronized(this) {
                            if (epoch != token) {
                                audio.release()
                                return@execute
                            }
                            input = audio
                            audio.startRecording()
                            check(audio.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                        }
                        main.post { if (epoch == token) listener?.onReadyForSpeech(Bundle()) }
                        val frames = ShortArray(1600)
                        var lastSample = SystemClock.elapsedRealtime()
                        while (epoch == token) {
                            val n = synchronized(this) {
                                if (input !== audio) return@execute
                                audio.read(frames, 0, frames.size, AudioRecord.READ_NON_BLOCKING)
                            }
                            check(n >= 0)
                            if (n == 0) {
                                check(SystemClock.elapsedRealtime() - lastSample < 2000)
                                // The input buffer holds at least 500 ms. Avoid polling every 20 ms.
                                Thread.sleep(60)
                                continue
                            }
                            lastSample = SystemClock.elapsedRealtime()
                            if (!decoder.acceptWaveForm(frames, n)) continue
                            val text = JSONObject(decoder.result).optString("text")
                            if (text.isBlank()) continue
                            val data = Bundle().apply {
                                putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
                            }
                            synchronized(this) { if (input === audio) releaseMic() }
                            main.post { if (epoch == token) listener?.onResults(data) }
                            break
                        }
                    } finally {
                        synchronized(this) { if (input === audio) releaseMic() }
                    }
                }
            } catch (failure: Throwable) {
                if (failure !is Exception && failure !is LinkageError) throw failure
                main.post { if (epoch == token) listener?.onError(SpeechRecognizer.ERROR_AUDIO) }
            }
        }
    }

    private fun releaseMic() {
        val audio = input ?: return
        input = null
        runCatching { audio.stop() }
        audio.release()
    }

    @Synchronized override fun cancel() {
        epoch++
        releaseMic()
    }

    override fun destroy() {
        cancel()
        listener = null
    }
}
