package com.bithead.shelter.services

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.bithead.shelter.MainActivity
import com.bithead.shelter.core.security.Crypto
import com.bithead.shelter.data.repositories.*
import com.bithead.shelter.domain.usecases.PowerPolicy
import com.bithead.shelter.ui.localization.tr
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.withLock
import java.io.File

internal data class RecordingState(
    val id: Long? = null,
    val sealing: Boolean = false,
    val started: Boolean = false,
    val seconds: Int = 0,
    val label: String = "",
    val score: Int = 0,
    val fix: CachedLocation? = null,
    val result: String? = null
)

internal object Recording {
    val state = MutableStateFlow(RecordingState())
    val interrupted = MutableStateFlow<List<InterruptedItem>>(emptyList())
}

/** The user starts recording or arms a single screen-off session while visible. */
class EmergencyRecordingService : Service() {
    companion object {
        private const val CHANNEL = "emergency_audio"
        private const val NOTIFICATION = 702
        private const val STOP = "com.bithead.shelter.STOP_AUDIO"
        private const val ID = "incident"
        private const val NO_SPACE = "Not enough space for audio. Free up storage before recording."
        private const val EARLY = "Low storage. Audio stopped early and was saved in the vault."
        private const val FAILURE = "Recording unavailable. Check the vault for interrupted files."
        private val state = Recording.state

        internal fun start(context: Context, id: Long, policy: PowerPolicy, fix: CachedLocation?) {
            if (state.value.id != null || policy.smsOnly) return
            state.value = RecordingState(id, seconds = policy.recordingSeconds, fix = fix)
            try {
                ContextCompat.startForegroundService(context,
                    Intent(context, EmergencyRecordingService::class.java).putExtra(ID, id))
            } catch (_: Exception) {
                state.value = RecordingState(result = FAILURE)
            }
        }

        private fun stopIntent(context: Context, id: Long) =
            Intent(context, EmergencyRecordingService::class.java).setAction(STOP)
                .setData(Uri.parse("vaani://stop/$id")).putExtra(ID, id)

        internal fun stop(context: Context) {
            val id = state.value.id ?: return
            context.startService(stopIntent(context, id))
        }
    }

    private val session = RecorderSession<MediaRecorder>({ it.stop() }, { it.release() })
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.Main.immediate)
    private var timer: Job? = null
    private var storageWatch: Job? = null
    private var raw: File? = null
    private var owner: Long? = null

    private var monitor: ScreenOffMonitor? = null

    private fun disarm(reason: String? = null) {
        monitor?.close()
        monitor = null
        ScreenOffSession.error.value = reason
        if (owner == null && state.value.id == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun arm() {
        if (monitor != null || owner != null || state.value.id != null) return
        try {
            monitor = ScreenOffMonitor(this, NOTIFICATION, ::disarm) { id, policy, fix ->
                state.value = RecordingState(id, seconds = policy.recordingSeconds, fix = fix)
                beginRecording(id)
            }
            monitor?.start()
        } catch (_: Exception) {
            disarm(ScreenOffSession.FAILED)
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ScreenOffSession.ARM -> { arm(); return START_NOT_STICKY }
            ScreenOffSession.DISARM -> { disarm(); return START_NOT_STICKY }
        }
        val id = intent?.getLongExtra(ID, -1L) ?: -1L
        if (id != state.value.id || id <= 0) {
            if (owner == null && monitor == null) stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent?.action == STOP) {
            if (owner == id) finish()
            else {
                state.value = RecordingState(result = FAILURE)
                stopSelf(startId)
            }
            return START_NOT_STICKY
        }
        if (owner != null) return START_NOT_STICKY
        beginRecording(id)
        return START_NOT_STICKY
    }

    private fun beginRecording(id: Long) {
        owner = id
        monitor?.close()
        monitor = null
        try {
            val seconds = state.value.seconds
            ServiceCompat.startForeground(this, NOTIFICATION, notification(id, false),
                if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
            val limit = AudioStorage.limit(AudioStorage.available(filesDir))
            if (limit == 0L) {
                finish(lowSpace = true)
                return
            }
            val dir = File(filesDir, "pending")
            check(dir.isDirectory || dir.mkdirs())
            val file = File(dir, "evidence_$id.raw.m4a")
            check(!File(dir, file.name + ".hold").exists() && file.createNewFile())
            raw = file
            @Suppress("DEPRECATION")
            val recorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
            session.start(recorder) {
                setOnErrorListener { source, _, _ -> if (session.owns(source)) finish(true) }
                setOnInfoListener { source, what, _ ->
                    if (session.owns(source)) when (what) {
                        MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED -> finish(nativeStop = true)
                        MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_APPROACHING -> finish(lowSpace = true)
                        MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED -> finish(nativeStop = true, lowSpace = true)
                    }
                }
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(file.absolutePath)
                setMaxFileSize(limit)
                setMaxDuration(seconds * 1000 + 2000) // Native backstop if the main loop stalls.
                prepare()
                start()
            }
            state.update { it.copy(started = true, label = "Audio evidence") }
            // Another app can use the space after the native file limit was set.
            storageWatch = scope.launch {
                while (isActive) {
                    delay(5_000L)
                    val low = withContext(Dispatchers.IO) {
                        AudioStorage.shouldSeal(AudioStorage.available(dir), file.length())
                    }
                    if (low && session.owns(recorder)) {
                        finish(lowSpace = true)
                        break
                    }
                }
            }
            timer = scope.launch { delay(seconds * 1000L); finish() }
        } catch (_: Exception) {
            finish(true)
        }
    }

    private fun notification(id: Long, sealing: Boolean): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, tr("Emergency audio"), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(tr(if (sealing) "Sealing evidence" else "VAANI is recording audio"))
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        if (!sealing) builder.addAction(android.R.drawable.ic_media_pause, tr("Stop and seal"),
            PendingIntent.getService(this, 0, stopIntent(this, id), PendingIntent.FLAG_IMMUTABLE))
        return builder.build()
    }

    private fun finish(error: Boolean = false, nativeStop: Boolean = false, lowSpace: Boolean = false) {
        val id = owner ?: return
        val active = state.value
        if (active.id != id || active.sealing) return
        state.value = active.copy(sealing = true)
        timer?.cancel()
        storageWatch?.cancel()
        val stopped = session.finish()
        val file = raw
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification(id, true)) }
        scope.launch {
            val result = runCatching { withContext(Dispatchers.IO) {
                if (file == null) return@withContext if (lowSpace) NO_SPACE else FAILURE
                val saved = !error && file.length() > 0 && runCatching {
                    check(stopped || nativeStop)
                    check(hasReadableMedia(file, file.name))
                    EvidenceSealer(applicationContext).sealEvidence(file, active.label, active.score, incidentId = id.toString(), fix = active.fix)
                }.isSuccess
                if (file.exists()) sealMutex.withLock {
                    val repo = InterruptedEvidence(filesDir, { _, _ -> false }) { input, output ->
                        Crypto.encrypt(input, output, Crypto.getOrCreateKeystoreKey())
                    }
                    repo.protect(file.name)?.let { entry ->
                        Recording.interrupted.update { list -> list.filterNot { it.name == entry.name } + entry }
                    }
                }
                when {
                    !saved || file.exists() -> FAILURE
                    lowSpace -> EARLY
                    else -> "Evidence sealed and added to the vault ✓"
                }
            } }.getOrDefault(FAILURE)
            owner = null
            raw = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            state.value = RecordingState(result = result)
        }
    }

    override fun onDestroy() {
        monitor?.close()
        // Let a bounded in-flight seal finish even if Android destroys the service.
        finish()
        job.complete()
        super.onDestroy()
    }
}
