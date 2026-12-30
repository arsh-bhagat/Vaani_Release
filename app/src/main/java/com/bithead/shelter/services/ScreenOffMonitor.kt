package com.bithead.shelter.services

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.*
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.bithead.shelter.services.speech.SpeechEngine
import com.bithead.shelter.services.speech.SpeechRecognitionManager
import com.bithead.shelter.ai.LanguageCatalog
import com.bithead.shelter.ai.SafewordMatcher
import com.bithead.shelter.ai.SpeechPreferences
import com.bithead.shelter.data.preferences.TrustedContacts
import com.bithead.shelter.domain.usecases.CriticalGestureGate
import com.bithead.shelter.domain.usecases.PowerPolicy
import com.bithead.shelter.domain.usecases.SendEmergencyAlert
import com.bithead.shelter.sensors.MotionThreatDetector
import com.bithead.shelter.ui.localization.tr
import kotlinx.coroutines.flow.MutableStateFlow

internal object ScreenOffSession {
    const val ARM = "com.bithead.shelter.ARM_MOTION"
    const val DISARM = "com.bithead.shelter.DISARM_MOTION"
    const val CHANNEL = "screen_off_motion"
    const val FAILED = "Screen-off monitoring stopped. Check sensors, notifications and offline speech."
    val active = MutableStateFlow(false)
    var practicing = false
    val error = MutableStateFlow<String?>(null)
    val gate = CriticalGestureGate()

    fun unavailable(context: Context): String? {
        val sensors = context.getSystemService(SensorManager::class.java)
        val notifications = context.getSystemService(NotificationManager::class.java)
        return when {
            Build.VERSION.SDK_INT < 31 || !SpeechRecognitionManager.offlineAvailable(context) ->
                "Requires Android 12 or newer with on-device speech."
            sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER, true) == null ||
                sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE, true) == null ->
                "Wake-up motion sensors unavailable. Gestures work only while the app is open."
            !notifications.areNotificationsEnabled() ||
                notifications.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE ||
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                "Allow microphone and notification access to arm."
            else -> null
        }
    }

    fun request(context: Context, arm: Boolean) {
        error.value = null
        val command = Intent(context, EmergencyRecordingService::class.java).setAction(if (arm) ARM else DISARM)
        try {
            if (arm) ContextCompat.startForegroundService(context, command) else context.startService(command)
        } catch (_: Exception) {
            error.value = FAILED
        }
    }
}

/** Main-thread session owned by the already foreground recording service. */
internal class ScreenOffMonitor(
    private val service: Service,
    private val notificationId: Int,
    private val end: (String?) -> Unit,
    private val record: (Long, PowerPolicy, CachedLocation?) -> Unit
) {
    private val prefs = service.getSharedPreferences("shelter_prefs", Context.MODE_PRIVATE)
    private val power = service.getSystemService(PowerManager::class.java)
    private val keyguard = service.getSystemService(android.app.KeyguardManager::class.java)
    private val locked get() = !power.isInteractive || keyguard.isKeyguardLocked
    private var wasLocked = false
    private val manager = service.getSystemService(NotificationManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VAANI:Safeword")
    private var policy = service.readPowerPolicy()
    private var recognizer: SpeechEngine? = null
    private var registered = false
    private var closed = false
    private val detector = MotionThreatDetector(service, wakeUp = true, canDetect = {
        !closed && wasLocked && recognizer == null && Recording.state.value.id == null
    }) { motion() }
    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (locked != wasLocked ||
                policy != service.readPowerPolicy()) refresh()
        }
    }

    private fun notification(message: String) = NotificationCompat.Builder(service, ScreenOffSession.CHANNEL)
        .setContentTitle(tr("VAANI screen-off protection"))
        .setContentText(tr(message)).setSmallIcon(android.R.drawable.ic_lock_idle_lock)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setOnlyAlertOnce(true).setOngoing(true)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .addAction(android.R.drawable.ic_delete, tr("Stop monitoring"), PendingIntent.getService(service, 0,
            Intent(service, EmergencyRecordingService::class.java).setAction(ScreenOffSession.DISARM),
            PendingIntent.FLAG_IMMUTABLE)).build()

    fun start() {
        manager.createNotificationChannel(NotificationChannel(ScreenOffSession.CHANNEL,
            tr("VAANI screen-off protection"), NotificationManager.IMPORTANCE_LOW))
        check(!ScreenOffSession.practicing && ScreenOffSession.unavailable(service) == null)
        val special = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(service, notificationId, notification("Armed for screen off"),
            special or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        ContextCompat.registerReceiver(service, changes, IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        registered = true
        ScreenOffSession.active.value = true
        refresh()
    }

    private fun allowed() = prefs.getBoolean("gesture_wake_mode", false) &&
        policy.motionAllowed(prefs.getBoolean("critical_gestures", false), prefs.getBoolean("pause_at_five", true))

    private fun refresh() {
        if (closed) return
        cancelVoice()
        detector.stop()
        ScreenOffSession.gate.reset()
        policy = service.readPowerPolicy()
        wasLocked = locked
        val message = when {
            !allowed() -> "Motion paused • manual SOS available"
            !locked -> "Armed for screen off"
            !runCatching { detector.start() }.getOrDefault(false) -> return end(ScreenOffSession.FAILED)
            policy.smsOnly -> "Two motion events 5–15 seconds apart send SOS without voice"
            else -> "Monitoring motion"
        }
        manager.notify(notificationId, notification(message))
    }

    private fun motion() {
        if (closed || !locked || Recording.state.value.id != null) return
        if (policy != service.readPowerPolicy() || !allowed()) return refresh()
        if (policy.smsOnly) {
            when (ScreenOffSession.gate.candidate(SystemClock.elapsedRealtime(), allowed())) {
                CriticalGestureGate.Result.SEND -> activate()
                CriticalGestureGate.Result.WAIT -> manager.notify(notificationId,
                    notification("Repeat motion in 5–15 seconds to send SOS"))
                else -> Unit
            }
        } else runCatching { listen() }.onFailure { end(ScreenOffSession.FAILED) }
    }

    private fun listen() {
        check(Build.VERSION.SDK_INT >= 31)
        detector.stop()
        val duration = policy.listeningSeconds * 1000L
        val deadline = SystemClock.elapsedRealtime() + duration
        lock.acquire(duration + 2000)
        val speech = SpeechRecognitionManager.open(service, offline = true)
        recognizer = speech
        handler.postDelayed({ if (recognizer === speech) refresh() }, duration)
        speech.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                if (recognizer !== speech) return
                val phrase = prefs.getString("user_safeword", "HELP").orEmpty()
                if (SystemClock.elapsedRealtime() >= deadline || !locked) return refresh()
                if (phrase.isNotBlank() && SafewordMatcher.matches(
                        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION), phrase)) activate()
                else refresh()
            }
            override fun onReadyForSpeech(params: Bundle?) {
                if (recognizer === speech) manager.notify(notificationId, notification("Microphone listening"))
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onError(error: Int) {
                if (recognizer !== speech) return
                if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                    refresh() else end(ScreenOffSession.FAILED)
            }
            override fun onBeginningOfSpeech() {}
            override fun onEndOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        speech.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, LanguageCatalog.get(SpeechPreferences.language.value).speechLocale)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        })
    }

    private fun activate() {
        if (closed || !locked || !allowed() || Recording.state.value.id != null) return refresh()
        val current = service.readPowerPolicy()
        if (policy.smsOnly && (!current.smsOnly || !current.motionAllowed(
                prefs.getBoolean("critical_gestures", false), prefs.getBoolean("pause_at_five", true)))) return refresh()
        cancelVoice()
        val id = System.currentTimeMillis()
        val permitted = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            .any { service.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        var fix: CachedLocation? = null
        val sent = runCatching {
            SendEmergencyAlert(dispatch = { _, location ->
                fix = location
                EmergencySms.send(service.applicationContext, TrustedContacts.load(service), location, id.toString())
            })(id, LocationCache.trackingEnabled.value, permitted, LocationCache.latest.value)
        }
        if (current.smsOnly) end(if (sent.isFailure) ScreenOffSession.FAILED else null)
        else record(id, current, fix)
    }

    private fun cancelVoice() {
        handler.removeCallbacksAndMessages(null)
        val old = recognizer
        recognizer = null
        runCatching { old?.cancel() }
        runCatching { old?.destroy() }
        if (lock.isHeld) runCatching { lock.release() }
    }

    fun close() {
        if (closed) return
        closed = true
        if (registered) service.unregisterReceiver(changes)
        cancelVoice()
        detector.close()
        ScreenOffSession.active.value = false
        ScreenOffSession.gate.reset()
    }
}
