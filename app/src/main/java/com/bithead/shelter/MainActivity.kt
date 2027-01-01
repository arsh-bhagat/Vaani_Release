package com.bithead.shelter

import androidx.activity.viewModels
import com.bithead.shelter.domain.usecases.SendEmergencyAlert
import com.bithead.shelter.feature.emergency.EmergencyViewModel
import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.OpenableColumns
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import com.bithead.shelter.ai.SpeechPreferences
import com.bithead.shelter.ai.ListeningPolicy
import com.bithead.shelter.ai.LanguageCatalog
import com.bithead.shelter.ai.SafewordMatcher
import kotlinx.coroutines.flow.combine
import com.bithead.shelter.services.EmergencyRecordingService
import com.bithead.shelter.services.Recording
import com.bithead.shelter.services.readPowerPolicy
import com.bithead.shelter.domain.usecases.PowerPolicy
import com.bithead.shelter.domain.usecases.CriticalGestureGate
import com.bithead.shelter.data.repositories.EvidenceSealer
import com.bithead.shelter.data.repositories.sealMutex
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import com.bithead.shelter.data.repositories.InterruptedEvidence
import com.bithead.shelter.data.repositories.InterruptedItem
import com.bithead.shelter.data.repositories.hasReadableMedia
import com.bithead.shelter.ai.IncidentSummary
import com.bithead.shelter.data.database.AppDatabase
import com.bithead.shelter.data.preferences.WalkthroughPreferences
import com.bithead.shelter.data.database.Evidence
import com.bithead.shelter.data.preferences.TrustedContact
import com.bithead.shelter.data.preferences.TrustedContacts
import com.bithead.shelter.services.EmergencySms
import com.bithead.shelter.services.ScreenOffSession
import com.bithead.shelter.services.speech.SpeechEngine
import com.bithead.shelter.services.speech.SpeechRecognitionManager
import com.bithead.shelter.services.speech.SpeechModelManager
import com.bithead.shelter.services.speech.VoskSpeechEngine
import com.bithead.shelter.services.LocationCache
import com.bithead.shelter.services.LocationTrackingService
import com.bithead.shelter.core.security.Crypto
import com.bithead.shelter.core.permissions.FeatureAccess
import com.bithead.shelter.data.preferences.SetupProgress
import com.bithead.shelter.feature.setup.SetupScreen
import com.bithead.shelter.core.permissions.AccessDisclosure
import com.bithead.shelter.sensors.MotionThreatDetector
import com.bithead.shelter.ui.VaaniApp
import com.bithead.shelter.ui.components.EvidencePlaybackState
import com.bithead.shelter.ui.components.EvidenceMediaPreviewState
import com.bithead.shelter.ui.components.SafewordDialog
import com.bithead.shelter.ui.theme.ShelterTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.Locale
import javax.crypto.SecretKey
import kotlin.coroutines.resume

class MainActivity : FragmentActivity() {

    private enum class CaptureState { IDLE, RECORDING, SEALING }


    private data class RecoveryResult(val recovered: Int, val failure: String? = null)

    private data class LocationFix(
        val latitude: Double,
        val longitude: Double,
        val accuracyMeters: Float?,
        val timestampMillis: Long
    )

    companion object {
        // Shared across Activity recreation so a new startup recovery cannot
        // race an in-flight seal owned by the previous Activity instance.
        private val interrupted = Recording.interrupted
        private val fileScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        @Volatile
        private var startupRecoveryComplete = false

        private val walkthroughSessionId = java.util.UUID.randomUUID().toString()
        private val criticalGate = ScreenOffSession.gate
        private const val GESTURE_READY_TIMEOUT_MS = 3_000L
    }

    private val recovery by lazy {
        InterruptedEvidence(filesDir, matches = { held, raw ->
            inspectHeld(held) { Crypto.sha256(it) == Crypto.sha256(raw) }
        }) { input, output -> Crypto.encrypt(input, output, key) }
    }

    private lateinit var db: AppDatabase
    private val emergencyModel by viewModels<EmergencyViewModel>()
    private val activeIncidentId get() = Recording.state.value.id?.toString()
    private var mediaSealsPending by mutableIntStateOf(0)
    private var trustedContacts by mutableStateOf<List<TrustedContact>>(emptyList())
    private var pendingTrackingEnable = false
    private lateinit var key: SecretKey
    private var mediaPlayer: MediaPlayer? = null
    private var playbackTempFile: File? = null
    private var playbackLoadJob: Job? = null
    private var playbackPositionJob: Job? = null
    private var playbackRequestId = 0L
    private var mediaPreviewTempFile: File? = null
    private var mediaPreviewJob: Job? = null
    private var mediaPreviewRequestId = 0L
    private var speechRecognizer: SpeechEngine? = null
    private var speechEpoch = 0
    private var speechReady by mutableStateOf(false)
    private var speechStatus by mutableStateOf("Checking voice recognition")
    private lateinit var gestureDetector: MotionThreatDetector
    private val snackbarHostState = SnackbarHostState()

    // ---- UI state, observed by Compose -----------------------------------
    private var startupBusy by mutableStateOf(false)
    private val captureState get() = when {
        startupBusy || Recording.state.value.sealing -> CaptureState.SEALING
        Recording.state.value.id != null -> CaptureState.RECORDING
        else -> CaptureState.IDLE
    }
    private var safewordState by mutableStateOf("HELP")
    private var communityLat by mutableStateOf<Double?>(null)
    private var communityLng by mutableStateOf<Double?>(null)
    private var communityAccuracy by mutableStateOf<Float?>(null)
    private var communityLocationTime by mutableLongStateOf(0L)
    private var showSafewordDialog by mutableStateOf(false)
    private var vaultUnlocked by mutableStateOf(false)
    private var biometricAvailable by mutableStateOf(true)
    private var power by mutableStateOf(PowerPolicy.NORMAL)
    private var criticalGestures by mutableStateOf(false)
    private var pauseAtFive by mutableStateOf(true)
    private var windowSeconds = 15
    private val motionAllowed get() = Recording.state.value.id == null && power.motionAllowed(criticalGestures, pauseAtFive)
    private val batteryReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refreshPower()
    }

    private fun refreshPower() {
        val next = readPowerPolicy()
        if (power == next) return
        power = next
        if (practice.visible) practice.finish(if (power.smsOnly) "Practice requires more than 10% battery."
            else "Press Start and wait for the microphone before speaking.")
        criticalGate.reset()
        cancelSafewordSession()
        if (!foreground || recognitionSuppressed) return
        if (!motionAllowed) gestureDetector.stop() else if (gestureWakeMode && motionAllowed) gestureDetector.start()
    }

    private fun setBatteryOptions(direct: Boolean, pause: Boolean) {
        if (!vaultUnlocked) return
        criticalGestures = direct
        pauseAtFive = pause
        getSharedPreferences("shelter_prefs", MODE_PRIVATE).edit()
            .putBoolean("critical_gestures", direct).putBoolean("pause_at_five", pause).apply()
        criticalGate.reset()
        if (gestureWakeMode && foreground && !recognitionSuppressed) {
            if (motionAllowed) gestureDetector.start() else gestureDetector.stop()
        }
    }
    private var gestureWakeMode by mutableStateOf(false)
    private var safewordListeningActive by mutableStateOf(false)
    private var gestureWindowOpening by mutableStateOf(false)
    private var gestureWindowPending = false
    private var gestureWindowDeadlineMs = 0L
    private var gestureWindowSecondsRemaining by mutableIntStateOf(0)
    private var speechRequestInFlight = false
    private var safewordActivationPending = false
    private var pendingGestureEnable = false
    private var disclosure by mutableStateOf<FeatureAccess?>(null)
    private var playbackState by mutableStateOf(EvidencePlaybackState())
    private var mediaPreviewState by mutableStateOf(EvidenceMediaPreviewState())
    private var foreground by mutableStateOf(false)
    private lateinit var walkthroughPreferences: WalkthroughPreferences
    private lateinit var setup: SetupProgress
    private var settingUp by mutableStateOf(false)
    private var setupBypassed = false
    private var mapBusy by mutableStateOf(false)
    private var mapFailed by mutableStateOf(false)
    private var walkthroughPending by mutableStateOf(true)
    private var walkthroughActive = false
    private var permissionsPending by mutableStateOf(false)

    private val practice = com.bithead.shelter.services.speech.SafewordPractice()
    private val recognitionSuppressed: Boolean get() = settingUp || walkthroughActive || practice.visible
    private var safewordWindowJob: Job? = null
    private var gestureRecognitionRestartJob: Job? = null
    private var safewordActivationJob: Job? = null
    private var communityLocationJob: Job? = null

    private fun contactFeedback(message: String) {
        lifecycleScope.launch {
            snackbarHostState.showSnackbar(com.bithead.shelter.ui.localization.tr(message))
        }
    }

    private fun pickTrustedContact() {
        if (!vaultUnlocked) return
        runCatching {
            contactPicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
        }.onFailure { contactFeedback("Cannot open contacts. Enter the number manually.") }
    }

    private val contactPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != android.app.Activity.RESULT_OK) return@registerForActivityResult
        val picked = runCatching {
            val uri = checkNotNull(result.data?.data)
            require(uri.scheme == "content")
            contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { cursor ->
                check(cursor.moveToFirst())
                cursor.getString(0).orEmpty() to cursor.getString(1).orEmpty()
            }
        }.getOrNull()
        if (picked == null) contactFeedback("Invalid contact")
        else addTrustedContact(picked.first, picked.second)
    }

    private val mediaPicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) importMedia(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.bithead.shelter.ui.localization.UiLanguage.initialize(applicationContext)
        SpeechPreferences.initialize(applicationContext)
        walkthroughPreferences = WalkthroughPreferences(this)
        setup = SetupProgress(this, walkthroughPreferences.shouldOffer)
        setupBypassed = savedInstanceState?.getBoolean("setup_bypassed") == true
        settingUp = !setupBypassed && setup.stage < SetupProgress.DONE && Recording.state.value.id == null
        walkthroughPending = !settingUp && !setupBypassed && walkthroughPreferences.shouldOffer
        walkthroughActive = savedInstanceState?.getString("walkthrough_session") == walkthroughSessionId &&
            savedInstanceState?.getBoolean("walkthrough_active") == true
        enableEdgeToEdge()
        db = AppDatabase.get(this)
        key = loadOrCreateMasterKey()
        trustedContacts = TrustedContacts.load(this)
        EmergencySms.restore(this)
        LocationCache.clearLegacyStorage(this)
        lifecycleScope.launch(Dispatchers.IO) {
            cacheDir.listFiles { file -> file.name.startsWith("temp_play_") || file.name.startsWith("temp_preview_") }
                ?.forEach(File::delete)
        }
        val needsStartupRecovery = !startupRecoveryComplete
        val needsPipelineBarrier = needsStartupRecovery
        startupBusy = needsPipelineBarrier
        safewordState = loadSafeword()
        val preferences = getSharedPreferences("shelter_prefs", MODE_PRIVATE)
        if (preferences.contains("listening")) preferences.edit().remove("listening").apply()
        criticalGestures = preferences.getBoolean("critical_gestures", false)
        pauseAtFive = preferences.getBoolean("pause_at_five", true)
        power = readPowerPolicy()
        gestureWakeMode = getSharedPreferences("shelter_prefs", MODE_PRIVATE).getBoolean("gesture_wake_mode", false)
        gestureDetector = MotionThreatDetector(this, canDetect = {
            !recognitionSuppressed && gestureWakeMode && foreground &&
                captureState == CaptureState.IDLE && !gestureWindowPending && !safewordActivationPending
        }) {
            if (!recognitionSuppressed && gestureWakeMode && foreground) startSafewordWindow()
        }
        checkBiometricAvailability()
        lifecycleScope.launch {
            combine(SpeechPreferences.language, SpeechPreferences.offlineSpeechOnly) { language, offline -> language to offline }
                .collect {
                    cancelSafewordSession()
                    initSpeechRecognizer()
                }
        }

        lifecycleScope.launch {
            Recording.state.collectLatest { status ->
                if (status.id != null) gestureDetector.stop()
                else if (foreground && !recognitionSuppressed && gestureWakeMode && motionAllowed) gestureDetector.start()
            }
        }
        // Keep recording feedback pending while the phone is locked or VAANI is hidden.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                Recording.state.collectLatest { status ->
                    if (status.id == null && status.result != null) {
                        snackbarHostState.showSnackbar(com.bithead.shelter.ui.localization.tr(status.result))
                        Recording.state.compareAndSet(status, com.bithead.shelter.services.RecordingState())
                    }
                }
            }
        }
        setContent {
            com.bithead.shelter.ui.localization.ProvideUiLanguage { ShelterTheme {
                val evidenceList by db.evidenceDao().observeAll().collectAsStateWithLifecycle(initialValue = emptyList())
                val smsAttempt by EmergencySms.latest.collectAsStateWithLifecycle()
                val smsStatuses = smsAttempt.recipients
                val cachedLocation by LocationCache.latest.collectAsStateWithLifecycle()
                val locationTracking by LocationCache.trackingEnabled.collectAsStateWithLifecycle()
                val recording by Recording.state.collectAsStateWithLifecycle()
                val pending by interrupted.collectAsStateWithLifecycle()
                val stopIncident = recording.id?.takeUnless { recording.sealing }
                if (settingUp && recording.id == null) SetupScreen(
                    activity = this@MainActivity, progress = setup, snackbar = snackbarHostState,
                    request = { disclosure = it }, unlocked = vaultUnlocked, unlock = ::unlockVault,
                    contacts = trustedContacts.size, pickContact = ::pickTrustedContact, add = ::addTrustedContact,
                    edit = { if (vaultUnlocked) showSafewordDialog = true }, practice = ::openPractice,
                    customPhrase = getSharedPreferences("shelter_prefs", MODE_PRIVATE).contains("user_safeword"),
                    motion = gestureWakeMode, changeMotion = ::updateGestureWakeMode, smsOnly = power.smsOnly,
                    finish = { completed ->
                        vaultUnlocked = false
                        setupBypassed = !completed
                        if (completed) {
                            walkthroughPreferences.offerAgain()
                            setup.stage = SetupProgress.DONE
                        }
                        settingUp = false
                        walkthroughPending = completed
                        setWalkthroughActive(completed)
                    }
                ) else VaaniApp(
                    setupName = setup.name.trim(),
                    replaySetup = {
                        if (ScreenOffSession.active.value) {
                            lifecycleScope.launch { snackbarHostState.showSnackbar(com.bithead.shelter.ui.localization.tr("Stop monitoring before setup.")) }
                        } else if (recording.id == null && !startupBusy) {
                            stopEvidencePlayback()
                            closeMediaPreview()
                            vaultUnlocked = false
                            setupBypassed = false
                            if (setup.stage == SetupProgress.DONE) setup.stage = 0
                            settingUp = true
                            setWalkthroughActive(false)
                        }
                    },
                    mapBusy = mapBusy, mapFailed = mapFailed,
                    power = power, criticalGestures = criticalGestures, pauseAtFive = pauseAtFive,
                    onBatteryOptions = ::setBatteryOptions,
                    recordingSeconds = recording.seconds, recordingStarted = recording.started,
                    interruptedItems = pending,
                    onInterruptedAction = ::resolveInterrupted,
                    onInterruptedCapture = ::queueInterrupted,
                    speechStatus = speechStatus,
                    onUseSuggestedSafeword = { saveSafeword(it) },
                    onRefreshSpeech = { initSpeechRecognizer(checkModel = true) },
                    onDownloadSpeech = { downloadSpeechModel() },
                    onPractice = ::openPractice,
                    walkthroughSessionId = walkthroughSessionId,
                    walkthroughPending = walkthroughPending,
                    walkthroughEligible = foreground && !permissionsPending && !showSafewordDialog,
                    onWalkthroughActive = { setWalkthroughActive(it) },
                    onWalkthroughHandled = { completed ->
                        walkthroughPreferences.handle(completed)
                        walkthroughPending = false
                        setWalkthroughActive(false)
                    },
                    alertMessage = emergencyModel.message(smsAttempt.id),
                    isEmergency = recording.id != null && !recording.sealing,
                    isSealing = startupBusy || recording.sealing,
                    mediaBusy = mediaSealsPending > 0,
                    safeword = safewordState,
                    mapLat = communityLat,
                    mapLng = communityLng,
                    mapAccuracyMeters = communityAccuracy,
                    mapLocationTimestamp = communityLocationTime.takeIf { it > 0L },
                    evidence = evidenceList,
                    vaultUnlocked = vaultUnlocked,
                    biometricAvailable = biometricAvailable,
                    snackbarHostState = snackbarHostState,
                    onTrigger = {
                        if (stopIncident == null) activateEmergency()
                        else if (stopIncident == Recording.state.value.id) EmergencyRecordingService.stop(this)
                    },
                    onEditSafeword = { if (vaultUnlocked) showSafewordDialog = true },
                    playbackState = playbackState,
                    onPlaybackToggle = { toggleEvidencePlayback(it) },
                    onPlaybackStop = { stopEvidencePlayback() },
                    onPlaybackSeek = { evidence, position -> seekEvidencePlayback(evidence, position) },
                    onExport = { exportChainOfCustody(it) },
                    mediaPreviewState = mediaPreviewState,
                    onOpenMedia = { openMediaPreview(it) },
                    onCloseMedia = { closeMediaPreview() },
                    onDeleteEvidence = { deleteEvidence(it) },
                    trustedContacts = trustedContacts,
                    smsStatuses = smsStatuses,
                    smsBatch = smsAttempt.id, smsTime = smsAttempt.startedAt,
                    locationTracking = locationTracking,
                    cachedLocation = cachedLocation,
                    onAddContact = { name, number -> addTrustedContact(name, number) },
                    onRemoveContact = { number -> trustedContacts = TrustedContacts.remove(this, number) },
                    onPickContact = ::pickTrustedContact,
                    onLocationTrackingChange = { if (it) disclosure = FeatureAccess.TRACK else updateLocationTracking(false) },
                    onRequestSmsPermission = { disclosure = FeatureAccess.SMS },
                    onAudioAccess = { disclosure = FeatureAccess.AUDIO },
                    onNotificationAccess = { disclosure = FeatureAccess.NOTIFY },
                    onLockVault = { showSafewordDialog = false; stopEvidencePlayback(); closeMediaPreview(); vaultUnlocked = false },
                    onVaultHidden = { stopEvidencePlayback(); closeMediaPreview() },
                    onQuickExit = { moveTaskToBack(true) },
                    onImportMedia = { mediaPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                    pendingEvidenceDir = File(filesDir, "pending"),
                    activeIncidentId = activeIncidentId,
                    onMediaCaptured = { sealMedia(it) },
                    onVerifyChain = { verifyEvidenceChain() },
                    onUnlockVault = { unlockVault() },
                    listeningActive = safewordListeningActive,
                    gestureWakeMode = gestureWakeMode,
                    gestureWindowOpening = gestureWindowOpening,
                    gestureWindowSecondsRemaining = gestureWindowSecondsRemaining,
                    onGestureWakeModeChange = { updateGestureWakeMode(it) },
                    onRefreshMapLocation = {
                        val access = FeatureAccess.MAP
                        val blocked = !granted(access) &&
                            getSharedPreferences("vaani_setup", MODE_PRIVATE).getBoolean("location_requested", false) &&
                            access.permissions.none { shouldShowRequestPermissionRationale(it) }
                        if (blocked) startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:$packageName")))
                        else disclosure = access
                    }
                )
                disclosure?.let { access ->
                    AccessDisclosure(access, ::dismissAccess) {
                        disclosure = null
                        if (granted(access)) completeAccess(access, true)
                        else {
                            if (access == FeatureAccess.MAP || access == FeatureAccess.SETUP_LOCATION) {
                                getSharedPreferences("vaani_setup", MODE_PRIVATE).edit().putBoolean("location_requested", true).apply()
                            }
                            permissionsPending = true
                            ActivityCompat.requestPermissions(this, access.permissions.toList().toTypedArray(), access.code)
                        }
                    }
                }
                if (vaultUnlocked) practice.message?.let { message ->
                    com.bithead.shelter.ui.components.SafewordPracticeDialog(
                        message, safewordState, practice.listening || power.smsOnly, SpeechPreferences.offlineSpeechOnly.value,
                        ::startPractice, ::closePractice
                    )
                }
                if (vaultUnlocked && showSafewordDialog) {
                    SafewordDialog(
                        current = safewordState,
                        onDismiss = { showSafewordDialog = false },
                        onSave = { saveSafeword(it); showSafewordDialog = false }
                    )
                }
            } }
        }
        if (needsPipelineBarrier) {
            lifecycleScope.launch {
                try {
                    if (needsStartupRecovery) recoverOrphanedEvidence()
                } finally {
                    startupBusy = false
                }
            }
        }
    }

    // ---- Keys & prefs -------------------------------------------------------

    private fun loadOrCreateMasterKey(): SecretKey {
        // Key now lives in the Android Keystore (hardware-backed where available)
        // instead of being persisted as raw base64 bytes in SharedPreferences.
        return Crypto.getOrCreateKeystoreKey()
    }

    private fun loadSafeword(): String {
        val prefs = getSharedPreferences("shelter_prefs", MODE_PRIVATE)
        return prefs.getString("user_safeword", "HELP") ?: "HELP"
    }

    private fun saveSafeword(newWord: String) {
        if (!vaultUnlocked) return
        if (!SafewordMatcher.valid(newWord)) return
        cancelSafewordSession()
        safewordState = newWord.trim()
        getSharedPreferences("shelter_prefs", MODE_PRIVATE).edit().putString("user_safeword", safewordState).apply()
        initSpeechRecognizer()
    }

    private fun dismissAccess() {
        disclosure = null
        pendingGestureEnable = false
    }

    private fun granted(access: FeatureAccess) = !access.supported || access.permissions.any {
        checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    private fun completeAccess(access: FeatureAccess, allowed: Boolean) {
        val gesture = pendingGestureEnable
        dismissAccess()
        if (!allowed) {
            lifecycleScope.launch { snackbarHostState.showSnackbar("Permission declined. You can change access in Android settings.") }
            return
        }
        when (access) {
            FeatureAccess.AUDIO -> {
                initSpeechRecognizer()
                if (gesture) updateGestureWakeMode(true)
            }
            FeatureAccess.TRACK -> if (foreground) updateLocationTracking(true) else pendingTrackingEnable = true
            FeatureAccess.MAP -> refreshCommunityLocation()
            FeatureAccess.SMS -> lifecycleScope.launch { snackbarHostState.showSnackbar("SMS alerts are ready") }
            FeatureAccess.NOTIFY, FeatureAccess.SETUP_LOCATION, FeatureAccess.CAMERA -> Unit
        }
    }

    private fun hasLocationPermission(): Boolean {
        val hasFine = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return hasFine || hasCoarse
    }

    /**
     * Requests a fresh GPS/network fix instead of relying on a possibly stale
     * or null getLastKnownLocation() reading. Falls back to the last-known
     * fix only if a live update can't be obtained within the timeout.
     */
    private suspend fun getLocation(): LocationFix? {
        val hasFine = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ActivityCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            snackbarHostState.showSnackbar("Location permission denied — location features are unavailable")
            return null
        }

        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val lastKnownProviders = buildList {
            add(LocationManager.NETWORK_PROVIDER)
            if (hasFine) add(LocationManager.GPS_PROVIDER)
        }
        val bestLastKnown = lastKnownProviders
            .mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
            .maxWithOrNull(compareBy<Location>({ it.time }, { if (it.hasAccuracy()) -it.accuracy else Float.NEGATIVE_INFINITY }))

        val liveProviders = buildList {
            if (runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
            if (hasFine && runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                add(LocationManager.GPS_PROVIDER)
            }
        }
        if (liveProviders.isEmpty()) {
            snackbarHostState.showSnackbar("Location services are off — using the most recent saved fix")
            return bestLastKnown?.toLocationFix()
        }

        // Request network and GPS together. Indoors, the network provider can
        // win immediately; otherwise the 3-second cap falls back to the best
        // last-known reading instead of waiting indefinitely for satellites.
        val liveLocation = withTimeoutOrNull(3_000L) {
            suspendCancellableCoroutine<Location?> { cont ->
                var completed = false
                val listener = object : android.location.LocationListener {
                    override fun onLocationChanged(location: Location) {
                        if (!completed && cont.isActive) {
                            completed = true
                            runCatching { lm.removeUpdates(this) }
                            cont.resume(location)
                        }
                    }
                }
                var registered = false
                liveProviders.forEach { provider ->
                    try {
                        lm.requestLocationUpdates(provider, 0L, 0f, listener, mainLooper)
                        registered = true
                    } catch (_: SecurityException) {
                        // Try any remaining provider. The permission state may
                        // have changed between the initial check and request.
                    } catch (_: IllegalArgumentException) {
                        // Provider disappeared or is unsupported on this device.
                    }
                }
                if (!registered && !completed) {
                    completed = true
                    cont.resume(null)
                }
                cont.invokeOnCancellation {
                    completed = true
                    runCatching { lm.removeUpdates(listener) }
                }
            }
        }
        return (liveLocation ?: bestLastKnown)?.toLocationFix()
    }

    private fun Location.toLocationFix() = LocationFix(
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = if (hasAccuracy() && accuracy.isFinite() && accuracy > 0f) accuracy else null,
        timestampMillis = time.takeIf { it > 0L } ?: System.currentTimeMillis()
    )

    private fun refreshCommunityLocation() {
        communityLocationJob?.cancel()
        mapBusy = true
        mapFailed = false
        communityLocationJob = lifecycleScope.launch {
            try {
                val fix = getLocation()
                if (fix == null) {
                    mapFailed = true
                    return@launch
                }
                communityLat = fix.latitude
                communityLng = fix.longitude
                communityAccuracy = fix.accuracyMeters
                communityLocationTime = fix.timestampMillis
            } finally {
                if (kotlinx.coroutines.currentCoroutineContext()[Job]?.isActive == true) mapBusy = false
            }
        }
    }

    private fun addTrustedContact(name: String, number: String) {
        runCatching { TrustedContacts.add(this, name, number) }
            .onSuccess {
                trustedContacts = it
                contactFeedback("Trusted contact saved")
            }
            .onFailure { contactFeedback("Invalid contact") }
    }

    private fun updateLocationTracking(enabled: Boolean) {
        if (!enabled) {
            LocationCache.setEnabled(false)
            stopService(Intent(this, LocationTrackingService::class.java))
            return
        }
        if (!hasLocationPermission()) return
        LocationCache.setEnabled(true)
        startLocationProtection()
    }

    private fun startLocationProtection() {
        try {
            ContextCompat.startForegroundService(this,
                Intent(this, LocationTrackingService::class.java).setAction(LocationTrackingService.ACTION_START))
        } catch (error: Exception) {
            LocationCache.setEnabled(false)
            lifecycleScope.launch { snackbarHostState.showSnackbar("Location protection could not start: ${error.message}") }
        }
    }

    private fun importMedia(uri: Uri) {
        if (captureState == CaptureState.SEALING || mediaSealsPending > 0) {
            lifecycleScope.launch { snackbarHostState.showSnackbar("Wait for the current evidence to finish sealing") }
            return
        }
        val mime = contentResolver.getType(uri).orEmpty()
        val type = when {
            mime.startsWith("image/") -> "image"
            mime.startsWith("video/") -> "video"
            else -> {
                lifecycleScope.launch { snackbarHostState.showSnackbar("Choose an image or video") }
                return
            }
        }
        val extension = when (mime) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/heic", "image/heif" -> "heic"
            else -> if (type == "video") "mp4" else "jpg"
        }
        val size = contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) it.getLong(0) else 0L
        } ?: 0L
        if (size > 250L * 1024 * 1024) {
            lifecycleScope.launch { snackbarHostState.showSnackbar("Choose a file under 250 MB") }
            return
        }
        val session = activeIncidentId ?: System.currentTimeMillis().toString()
        lifecycleScope.launch {
            var pendingImport: File? = null
            try {
                val raw = withContext(Dispatchers.IO) {
                    val directory = File(filesDir, "pending").apply { mkdirs() }
                    val timestamp = System.currentTimeMillis()
                    val target = File(directory, "evidence_${timestamp}_${type}_${session}.raw.$extension")
                    check(!File(directory, target.name + ".hold").exists() && target.createNewFile())
                    pendingImport = target
                    contentResolver.openInputStream(uri).use { source ->
                        requireNotNull(source) { "Cannot open the selected media" }
                        target.outputStream().use { output -> source.copyTo(output) }
                    }
                    target
                }
                sealMedia(raw)
            } catch (error: Exception) {
                pendingImport?.let(::queueInterrupted)
                snackbarHostState.showSnackbar("Media import failed: ${error.message}")
            }
        }
    }

    // ---- Safeword voice trigger ----------------------------------------------

    private fun releaseLiveSpeech() {
        speechEpoch++
        cancelSafewordSession()
        speechRecognizer?.destroy()
        speechRecognizer = null
        speechReady = false
    }

    private fun openPractice() {
        if (!vaultUnlocked) return
        refreshPower()
        if (!foreground || walkthroughActive || practice.visible || power.smsOnly || ScreenOffSession.active.value ||
            captureState != CaptureState.IDLE || safewordActivationPending || gestureWindowPending) return
        ScreenOffSession.practicing = true
        practice.open()
        criticalGate.reset()
        gestureDetector.stop()
        stopEvidencePlayback()
        releaseLiveSpeech()
    }

    private fun startPractice() {
        refreshPower()
        if (!practice.visible || !foreground || power.smsOnly || ScreenOffSession.active.value ||
            captureState != CaptureState.IDLE || walkthroughActive) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            practice.finish(com.bithead.shelter.services.speech.SafewordPractice.UNAVAILABLE)
            return
        }
        practice.start(this, speechIntent(), safewordState, power.listeningSeconds)
    }

    private fun closePractice() {
        practice.finish()
        ScreenOffSession.practicing = false
        if (!foreground || recognitionSuppressed) return
        if (gestureWakeMode && motionAllowed) gestureDetector.start()
        if (!power.smsOnly) initSpeechRecognizer()
    }

    private fun initSpeechRecognizer(forMotionWindow: Boolean = false, checkModel: Boolean = false) {
        if (practice.visible) return
        cancelSafewordSession()
        val epoch = ++speechEpoch
        if (forMotionWindow) {
            gestureWindowPending = true
            gestureWindowOpening = true
        }
        speechReady = false
        speechRecognizer?.destroy()
        speechRecognizer = null
        val offline = SpeechPreferences.offlineSpeechOnly.value
        val onDevice = SpeechRecognitionManager.offlineAvailable(this)
        if (offline && !onDevice) {
            speechStatus = "On-device speech is unavailable on this device. Manual recording remains available. You can explicitly allow the device speech service below."
            return
        }
        if (!offline && !SpeechRecognizer.isRecognitionAvailable(this)) {
            speechStatus = "No device speech recognition service is available. Manual recording remains available."
            return
        }
        val recognizer = try {
            SpeechRecognitionManager.open(this, offline)
        } catch (_: Exception) {
            speechStatus = "The selected speech service could not be opened. Manual recording remains available."
            return
        }
        speechRecognizer = recognizer.apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (epoch != speechEpoch || !speechRequestInFlight) return
                    speechRequestInFlight = false
                    if (recognitionSuppressed || !foreground ||
                        !ListeningPolicy.mayListen(gestureWakeMode, gestureWindowPending) || captureState != CaptureState.IDLE) {
                        speechRecognizer?.cancel()
                        return
                    }
                    safewordListeningActive = true
                    if (gestureWakeMode && gestureWindowPending) {
                        gestureWindowOpening = false
                        if (gestureWindowDeadlineMs == 0L) {
                            gestureWindowDeadlineMs = SystemClock.elapsedRealtime() + windowSeconds * 1_000L
                            getSystemService(Vibrator::class.java)?.takeIf { it.hasVibrator() }?.vibrate(
                                VibrationEffect.createOneShot(30L, VibrationEffect.DEFAULT_AMPLITUDE)
                            )
                            startGestureWindowCountdown()
                        }
                    }
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    if (epoch != speechEpoch || (!speechRequestInFlight && !safewordListeningActive)) return
                    if (Build.VERSION.SDK_INT >= 31 && (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)) {
                        speechReady = false
                        speechStatus = "The selected speech language is unavailable. Download its speech model or choose another language."
                    }
                    val wasGestureWindow = gestureWakeMode && gestureWindowPending
                    speechRequestInFlight = false
                    safewordListeningActive = false
                    if (wasGestureWindow) {
                        val retryable = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                        if (!retryable || !restartGestureRecognitionIfTimeRemains()) {
                            finishGestureWindow(cancelRecognizer = false)
                            lifecycleScope.launch {
                                snackbarHostState.showSnackbar(speechErrorMessage(error))
                            }
                        }
                    }
                }
                override fun onResults(results: Bundle?) {
                    if (epoch != speechEpoch || !safewordListeningActive) return
                    val wasGestureWindow = gestureWakeMode && gestureWindowPending
                    val matched = checkSafewordMatches(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
                    speechRequestInFlight = false
                    safewordListeningActive = false
                    if (wasGestureWindow && !matched && !restartGestureRecognitionIfTimeRemains()) {
                        finishGestureWindow(cancelRecognizer = false)
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        if (recognizer is VoskSpeechEngine) {
            if (!forMotionWindow && !checkModel && (!gestureWakeMode || power.smsOnly)) {
                speechStatus = "Offline model selected. Check voice support to load it."
                speechReady = true
                return
            }
            speechStatus = "Preparing offline voice recognition…"
            recognizer.prepare { ready ->
                if (epoch == speechEpoch) {
                    speechReady = ready
                    speechStatus = if (ready) "Vosk offline recognition ready. Check your saved phrase before use."
                        else "Offline model unavailable. Check storage or choose another speech language."
                    if (ready) resumeRequestedListening()
                    else if (gestureWindowPending) finishGestureWindow(cancelRecognizer = false)
                }
            }
        } else checkSpeechSupport(epoch)
    }

    private fun speechIntent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, LanguageCatalog.get(SpeechPreferences.language.value).speechLocale)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, SpeechPreferences.offlineSpeechOnly.value)
    }

    private fun checkSpeechSupport(epoch: Int) {
        val locale = LanguageCatalog.get(SpeechPreferences.language.value).speechLocale
        if (!SpeechPreferences.offlineSpeechOnly.value) {
            speechReady = true
            speechStatus = "Device speech service selected for $locale. It may use the network."
            resumeRequestedListening()
        } else if (Build.VERSION.SDK_INT >= 33) {
            try { speechRecognizer?.android?.checkRecognitionSupport(speechIntent(), mainExecutor, object : RecognitionSupportCallback {
                override fun onSupportResult(support: RecognitionSupport) {
                    if (epoch != speechEpoch) return
                    speechReady = support.installedOnDeviceLanguages.any {
                        it.equals(locale, true) || it.equals(locale.substringBefore('-'), true)
                    }
                    speechStatus = if (speechReady) "On-device speech model installed for $locale. Test your saved phrase before relying on recognition."
                        else "An on-device speech model for $locale is not installed. Download it and check voice support again."
                    if (speechReady) resumeRequestedListening()
                }
                override fun onError(error: Int) {
                    if (epoch != speechEpoch) return
                    speechReady = false
                    speechStatus = "The speech service could not verify $locale (error $error). Manual recording remains available."
                }
            }) } catch (_: Exception) {
                speechStatus = "This speech service cannot verify the selected language. Manual recording remains available."
            }
        } else {
            speechReady = true
            speechStatus = "On-device speech service selected for $locale. This Android version cannot check installed language models; test your phrase on this device."
            resumeRequestedListening()
        }
    }

    private var hindiDownload: Job? = null

    private fun downloadSpeechModel() {
        if (SpeechPreferences.offlineSpeechOnly.value && SpeechPreferences.language.value == "hi") {
            if (hindiDownload?.isActive == true) return
            hindiDownload = lifecycleScope.launch {
                speechStatus = "Downloading Hindi voice model…"
                try {
                    SpeechModelManager.downloadHindi(applicationContext)
                    if (SpeechPreferences.language.value == "hi") initSpeechRecognizer()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    if (SpeechPreferences.language.value == "hi")
                        speechStatus = "Hindi download failed. Check connection and storage, then retry."
                }
            }
            return
        }
        if (speechRecognizer is VoskSpeechEngine) return
        if (Build.VERSION.SDK_INT >= 33 && speechRecognizer != null) {
            try {
                speechRecognizer?.android?.triggerModelDownload(speechIntent())
                speechStatus = "Speech model download requested. Your speech service may require network access or confirmation. Check voice support after it finishes."
            } catch (_: Exception) { speechStatus = "This speech service cannot download the selected model. Check your device speech settings." }
        } else speechStatus = "Manage offline speech languages in your device speech settings. In-app download requests require Android 13 or newer and a compatible service."
    }

    private fun speechErrorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "Safeword not heard — gesture remains armed"
        SpeechRecognizer.ERROR_AUDIO -> com.bithead.shelter.services.speech.SafewordPractice.UNAVAILABLE
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            "Speech recognizer was busy — wait a moment and jerk again"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "Microphone permission is required for the safeword window"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Speech recognition is unavailable offline on this device"
        else -> "Safeword window closed — gesture remains armed"
    }

    private fun checkSafewordMatches(matches: ArrayList<String>?): Boolean {
        if (recognitionSuppressed || captureState != CaptureState.IDLE || !foreground || safewordActivationPending) return false
        if (!ListeningPolicy.mayMatch(gestureWakeMode, gestureWindowPending,
                gestureWindowOpening, gestureWindowDeadlineMs, SystemClock.elapsedRealtime())) return false
        val matched = SafewordMatcher.matches(matches, safewordState)
        if (matched) queueEmergencyFromSafeword()
        return matched
    }

    private fun queueEmergencyFromSafeword() {
        if (recognitionSuppressed || safewordActivationPending) return
        val confirmedInWindow = gestureWakeMode && gestureWindowPending
        safewordActivationPending = true
        finishGestureWindow(cancelRecognizer = true)
        safewordActivationJob?.cancel()
        safewordActivationJob = lifecycleScope.launch {
            delay(200L)
            safewordActivationPending = false
            if (!recognitionSuppressed && foreground && captureState == CaptureState.IDLE &&
                ListeningPolicy.mayActivate(gestureWakeMode, confirmedInWindow)) activateEmergency()
        }
    }

    private fun startSafewordListening(): Boolean {
        if (power.smsOnly || recognitionSuppressed || captureState != CaptureState.IDLE || !foreground ||
            !ListeningPolicy.mayListen(gestureWakeMode, gestureWindowPending) || !speechReady || speechRecognizer == null ||
            speechRequestInFlight || safewordListeningActive ||
            ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return false
        try {
            val intent = speechIntent()
            speechRequestInFlight = true
            speechRecognizer?.startListening(intent)
            return true
        } catch (_: Exception) {
            speechRequestInFlight = false
            safewordListeningActive = false
            return false
        }
    }

    private fun startSafewordWindow() {
        if (recognitionSuppressed || !gestureWakeMode || gestureWindowPending || safewordActivationPending || captureState != CaptureState.IDLE ||
            !foreground) return
        refreshPower()
        if (power.smsOnly) {
            when (criticalGate.candidate(SystemClock.elapsedRealtime(), motionAllowed)) {
                CriticalGestureGate.Result.WAIT -> lifecycleScope.launch {
                    snackbarHostState.showSnackbar(com.bithead.shelter.ui.localization.tr("Repeat motion in 5–15 seconds to send SOS"))
                }
                CriticalGestureGate.Result.SEND -> activateEmergency(forceSmsOnly = true)
                CriticalGestureGate.Result.IGNORE -> Unit
            }
            return
        }
        windowSeconds = power.listeningSeconds
        // Recreate the recognizer so callbacks from a previous session cannot enter this window.
        initSpeechRecognizer(forMotionWindow = true)
        if (speechRecognizer == null) {
            finishGestureWindow(cancelRecognizer = true)
            lifecycleScope.launch {
                snackbarHostState.showSnackbar("Could not open the safeword window — check microphone access")
            }
            return
        }
        // A synchronous ready callback may already have installed the countdown.
        if (!gestureWindowOpening) return
        safewordWindowJob?.cancel()
        safewordWindowJob = lifecycleScope.launch {
            delay(GESTURE_READY_TIMEOUT_MS)
            if (gestureWindowPending && gestureWindowOpening) {
                finishGestureWindow(cancelRecognizer = true)
                snackbarHostState.showSnackbar("Microphone did not become ready — gesture remains armed")
            }
        }
    }

    private fun startGestureWindowCountdown() {
        safewordWindowJob?.cancel()
        gestureWindowSecondsRemaining = windowSeconds
        safewordWindowJob = lifecycleScope.launch {
            while (gestureWindowPending) {
                val remainingMs = gestureWindowDeadlineMs - SystemClock.elapsedRealtime()
                if (remainingMs <= 0L) break
                gestureWindowSecondsRemaining = ((remainingMs + 999L) / 1_000L).toInt()
                delay(remainingMs.coerceAtMost(1_000L))
            }
            if (!gestureWindowPending) return@launch
            gestureWindowSecondsRemaining = 0
            safewordListeningActive = false
            finishGestureWindow(cancelRecognizer = true)
        }
    }

    private fun restartGestureRecognitionIfTimeRemains(): Boolean {
        if (!gestureWindowPending || gestureWindowDeadlineMs <= SystemClock.elapsedRealtime()) return false
        gestureWindowOpening = true
        gestureRecognitionRestartJob?.cancel()
        gestureRecognitionRestartJob = lifecycleScope.launch {
            delay(150L)
            if (gestureWindowPending && !startSafewordListening()) {
                finishGestureWindow(cancelRecognizer = true)
                snackbarHostState.showSnackbar("Could not reopen the safeword listener — gesture remains armed")
            }
        }
        return true
    }

    private fun finishGestureWindow(cancelRecognizer: Boolean) {
        val wasPending = gestureWindowPending
        gestureWindowPending = false
        gestureWindowOpening = false
        gestureWindowDeadlineMs = 0L
        gestureWindowSecondsRemaining = 0
        speechRequestInFlight = false
        safewordListeningActive = false
        safewordWindowJob?.cancel()
        safewordWindowJob = null
        gestureRecognitionRestartJob?.cancel()
        gestureRecognitionRestartJob = null
        if (cancelRecognizer) speechRecognizer?.cancel()
        if (wasPending) {
            // Reject results arriving after the window closes.
            speechEpoch++
            speechRecognizer?.destroy()
            speechRecognizer = null
            speechReady = false
        }
    }

    private fun cancelSafewordSession() {
        safewordActivationJob?.cancel()
        safewordActivationPending = false
        finishGestureWindow(cancelRecognizer = true)
    }

    private fun resumeRequestedListening() {
        if (gestureWindowPending) {
            if (!startSafewordListening() && !speechRequestInFlight && !safewordListeningActive) {
                finishGestureWindow(cancelRecognizer = true)
            }
        }
    }

    private fun updateGestureWakeMode(enabled: Boolean) {
        if (enabled && !gestureDetector.isAvailable) {
            lifecycleScope.launch { snackbarHostState.showSnackbar(gestureDetector.unavailableReason) }
            return
        }
        if (enabled && !power.smsOnly && speechRecognizer == null) initSpeechRecognizer()
        if (enabled && !power.smsOnly && speechRecognizer == null) {
            lifecycleScope.launch { snackbarHostState.showSnackbar("No speech recognition service is available on this device") }
            return
        }
        if (enabled && !power.smsOnly && ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingGestureEnable = true
            disclosure = FeatureAccess.AUDIO
            return
        }
        if (enabled && motionAllowed && foreground && !settingUp && !gestureDetector.start()) {
            lifecycleScope.launch { snackbarHostState.showSnackbar(gestureDetector.unavailableReason) }
            return
        }
        pendingGestureEnable = false
        gestureWakeMode = enabled
        criticalGate.reset()
        if (!enabled) {
            gestureDetector.stop()
            if (ScreenOffSession.active.value) ScreenOffSession.request(this, false)
        }
        getSharedPreferences("shelter_prefs", MODE_PRIVATE).edit()
            .putBoolean("gesture_wake_mode", enabled)
            .apply()
        if (!enabled && gestureWindowPending) cancelSafewordSession()
    }

    override fun onResume() {
        super.onResume()
        EmergencySms.resume(this)
        foreground = true
        if (!hasLocationPermission()) {
            communityLocationJob?.cancel()
            communityLat = null
            communityLng = null
            communityAccuracy = null
            communityLocationTime = 0L
            mapBusy = false
            mapFailed = false
        }
        if (pendingTrackingEnable) {
            pendingTrackingEnable = false
            updateLocationTracking(true)
        }
        power = readPowerPolicy()
        ContextCompat.registerReceiver(this, batteryReceiver, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
            addAction(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        if (LocationCache.trackingEnabled.value && !hasLocationPermission()) updateLocationTracking(false)
        checkBiometricAvailability()
        if (recognitionSuppressed || walkthroughPending) return
        if (speechRecognizer == null && !power.smsOnly) initSpeechRecognizer()
        val sensorStarted = if (gestureWakeMode && motionAllowed) gestureDetector.start() else true
        if (gestureWakeMode && !sensorStarted) {
            gestureWakeMode = false
            getSharedPreferences("shelter_prefs", MODE_PRIVATE).edit()
                .putBoolean("gesture_wake_mode", false)
                .apply()
            lifecycleScope.launch { snackbarHostState.showSnackbar(gestureDetector.unavailableReason) }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        permissionsPending = false
        FeatureAccess.entries.firstOrNull { it.code == requestCode }?.let {
            completeAccess(it, granted(it))
        }
    }

    // ---- Emergency capture -----------------------------------------------------

    private fun activateEmergency(forceSmsOnly: Boolean = false) {
        if (!foreground || recognitionSuppressed || captureState == CaptureState.RECORDING) return
        refreshPower()
        val smsOnly = forceSmsOnly || power.smsOnly
        val available = captureState == CaptureState.IDLE && mediaSealsPending == 0
        criticalGate.reset()
        val microphone = ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        var incidentFix: com.bithead.shelter.services.CachedLocation? = null
        val alert = SendEmergencyAlert(dispatch = { id, location ->
            incidentFix = location
            EmergencySms.send(applicationContext, trustedContacts.toList(), location, id.toString())
        })
        emergencyModel.activate(
            canRecord = available && microphone && !smsOnly,
            send = { id -> alert(id, LocationCache.trackingEnabled.value, hasLocationPermission(), LocationCache.latest.value) },
            record = { id ->
                stopEvidencePlayback()
                cancelSafewordSession()
                EmergencyRecordingService.start(this, id, power, incidentFix)
            }
        )
        if (smsOnly || !available || !microphone) lifecycleScope.launch {
            if (ScreenOffSession.active.value) ScreenOffSession.request(this@MainActivity, false)
            val reason = if (smsOnly) "Low battery • SMS only" else if (!available) "Recorder busy" else "Microphone permission denied"
            snackbarHostState.showSnackbar(com.bithead.shelter.ui.localization.tr(reason))
        }
    }

    private fun sealMedia(raw: File) {
        val match = Regex("^evidence_(\\d+)_(image|video)_(\\d+)\\.raw\\.(jpg|png|webp|heic|mp4)$")
            .matchEntire(raw.name)
        if (isDestroyed || match == null || !raw.exists() || raw.length() == 0L) {
            if (match != null) queueInterrupted(raw)
            lifecycleScope.launch { snackbarHostState.showSnackbar("Media capture is incomplete; no vault entry was created") }
            return
        }
        val kind = match.groupValues[2]
        val session = match.groupValues[3]
        val extension = match.groupValues[4]
        val mime = when (extension) {
            "jpg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "heic" -> "image/heic"
            else -> "video/mp4"
        }
        mediaSealsPending++
        lifecycleScope.launch {
            try {
                val sealed = EvidenceSealer(applicationContext).sealEvidence(raw, if (kind == "video") "Video evidence" else "Image evidence", 0,
                    kind.uppercase(Locale.US), mime, session)
                if (!sealed.rawDeleted) queueInterrupted(raw)
                LocationCache.latest.value?.let { fix ->
                    withContext(Dispatchers.IO) {
                        db.evidenceDao().updateLocation(sealed.entryId, fix.latitude, fix.longitude)
                    }
                }
                snackbarHostState.showSnackbar(if (sealed.rawDeleted) "Media sealed in Vault" else
                    "Media sealed; private temporary file cleanup needs attention")
            } catch (error: Exception) {
                queueInterrupted(raw)
                snackbarHostState.showSnackbar("Media could not be sealed: ${error.message}. Private raw file retained for recovery")
            } finally {
                mediaSealsPending--
            }
        }
    }

    // Android 9 and 10 reject BIOMETRIC_STRONG combined with DEVICE_CREDENTIAL.
    // Use the system credential screen on older versions without accepting weaker biometrics.
    private val credentialUnlock = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val lock = getSystemService(android.app.KeyguardManager::class.java)
        vaultUnlocked = result.resultCode == android.app.Activity.RESULT_OK &&
            lock.isDeviceSecure && !lock.isDeviceLocked
    }

    @Suppress("DEPRECATION")
    private fun legacyCredentialIntent() =
        getSystemService(android.app.KeyguardManager::class.java).takeIf { it.isDeviceSecure }
            ?.createConfirmDeviceCredentialIntent(
                com.bithead.shelter.ui.localization.tr("Unlock Evidence Vault"),
                com.bithead.shelter.ui.localization.tr("Verify it's you before viewing sealed evidence")
            )

    private fun checkBiometricAvailability() {
        if (Build.VERSION.SDK_INT < 30) {
            biometricAvailable = legacyCredentialIntent() != null
            return
        }
        val manager = BiometricManager.from(this)
        val result = manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        biometricAvailable = result == BiometricManager.BIOMETRIC_SUCCESS
    }

    private fun unlockVault() {
        val warning = com.bithead.shelter.ui.localization.tr("Set up a device screen lock or biometrics to access the vault.")
        if (!biometricAvailable) {
            lifecycleScope.launch { snackbarHostState.showSnackbar(warning) }
            return
        }
        if (Build.VERSION.SDK_INT < 30) {
            vaultUnlocked = false
            runCatching { credentialUnlock.launch(checkNotNull(legacyCredentialIntent())) }
                .onFailure { lifecycleScope.launch { snackbarHostState.showSnackbar(warning) } }
            return
        }
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(com.bithead.shelter.ui.localization.tr("Unlock Evidence Vault"))
            .setSubtitle(com.bithead.shelter.ui.localization.tr("Verify it's you before viewing sealed evidence"))
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()

        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    vaultUnlocked = foreground && !getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    lifecycleScope.launch { snackbarHostState.showSnackbar("Unlock failed: $errString") }
                }
                override fun onAuthenticationFailed() {
                    lifecycleScope.launch { snackbarHostState.showSnackbar("Fingerprint/face not recognized — try again") }
                }
            }
        )
        prompt.authenticate(promptInfo)
    }

    private fun setWalkthroughActive(active: Boolean) {
        walkthroughActive = active
        if (recognitionSuppressed) {
            if (ScreenOffSession.active.value) ScreenOffSession.request(this, false)
            criticalGate.reset()
            gestureDetector.stop()
            cancelSafewordSession()
        } else if (foreground) {
            if (gestureWakeMode && motionAllowed) gestureDetector.start()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("setup_bypassed", setupBypassed)
        outState.putString("walkthrough_session", walkthroughSessionId)
        outState.putBoolean("walkthrough_active", walkthroughActive)
        super.onSaveInstanceState(outState)
    }

    override fun onPause() {
        unregisterReceiver(batteryReceiver)
        criticalGate.reset()
        foreground = false
        showSafewordDialog = false
        practice.finish()
        ScreenOffSession.practicing = false
        gestureDetector.stop()
        releaseLiveSpeech()
        vaultUnlocked = false
        closeMediaPreview()
        stopEvidencePlayback()
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        foreground = false
        gestureDetector.stop()
        cancelSafewordSession()
        communityLocationJob?.cancel()
        stopEvidencePlayback()
        closeMediaPreview()
        // Re-lock the vault whenever the app leaves the foreground, so
        // background/multitasking can't be used to skip the biometric check.
        vaultUnlocked = false
    }

    private fun verifyEvidenceChain() {
        lifecycleScope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    sealMutex.withLock {
                        val entries = db.evidenceDao().allAscending()
                        if (entries.isEmpty()) return@withLock "No evidence to verify yet"
                        var previousChain: String? = null
                        for (item in entries) {
                            val file = File(filesDir, item.encryptedFile)
                            val storedHash = item.deletedFileHash
                            val fileHash = when {
                                storedHash != null -> {
                                    if (file.exists() && Crypto.sha256(file) != storedHash) {
                                        return@withLock "⚠ Tamper detected: evidence #${item.id} does not match its deletion record"
                                    }
                                    if (item.deletedAt != null && file.exists()) {
                                        return@withLock "⚠ Deletion incomplete for evidence #${item.id}"
                                    }
                                    storedHash
                                }
                                file.exists() -> Crypto.sha256(file)
                                else -> return@withLock "⚠ Tamper detected: evidence #${item.id} is missing"
                            }
                            if (Crypto.chainHash(fileHash, previousChain) != item.sha256 || previousChain != item.previousHash) {
                                return@withLock "⚠ Tamper detected: evidence #${item.id} does not match its recorded hash chain"
                            }
                            previousChain = item.sha256
                        }
                        val deleted = entries.count { it.deletedAt != null }
                        val pending = entries.count { it.deletedFileHash != null && it.deletedAt == null }
                        when {
                            pending > 0 -> "Chain links verified; $pending evidence deletion${if (pending == 1) "" else "s"} still pending"
                            deleted > 0 -> "Chain verified ✓ — ${entries.size - deleted} evidence items intact; $deleted deletion record${if (deleted == 1) "" else "s"} retained"
                            else -> "Chain verified ✓ — all ${entries.size} evidence items intact"
                        }
                    }
                }
            } catch (e: Exception) {
                "Chain verification failed: ${e.message ?: "storage error"}"
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    private fun deleteEvidence(evidence: Evidence) {
        if (!vaultUnlocked) return
        if (playbackState.evidenceId == evidence.id) stopEvidencePlayback()
        if (mediaPreviewState.evidenceId == evidence.id) closeMediaPreview()
        lifecycleScope.launch {
            try {
                withContext(NonCancellable + Dispatchers.IO) {
                    sealMutex.withLock {
                        val dao = db.evidenceDao()
                        val current = dao.byId(evidence.id) ?: throw IOException("Evidence no longer exists")
                        if (current.deletedAt != null) return@withLock
                        val encrypted = File(filesDir, current.encryptedFile)
                        val fileHash = current.deletedFileHash ?: run {
                            if (!encrypted.exists()) throw IOException("Encrypted evidence is missing; verify the chain")
                            Crypto.sha256(encrypted)
                        }
                        if (Crypto.chainHash(fileHash, current.previousHash) != current.sha256) {
                            throw IOException("Evidence hash does not match the vault chain")
                        }
                        if (current.deletedFileHash == null && dao.requestDeletion(current.id, fileHash) != 1) {
                            throw IOException("Could not save the deletion record")
                        }
                        completePendingDeletion(current.copy(deletedFileHash = fileHash))
                    }
                }
                snackbarHostState.showSnackbar("Evidence deleted; its hash-chain deletion record remains")
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Delete incomplete: ${e.message ?: "storage error"}. Tap Delete to retry")
            }
        }
    }

    private suspend fun completePendingDeletion(entry: Evidence) {
        val hash = entry.deletedFileHash ?: throw IOException("Deletion record is missing its file hash")
        val encrypted = File(filesDir, entry.encryptedFile)
        if (encrypted.exists() && Crypto.sha256(encrypted) != hash) {
            throw IOException("Encrypted recording changed after deletion was requested")
        }
        pendingRawFor(entry.encryptedFile)?.let { raw ->
            if (raw.exists() && !raw.delete()) throw IOException("Could not remove the pending raw recording")
        }
        if (encrypted.exists() && !encrypted.delete()) throw IOException("Could not remove the encrypted recording")
        if (db.evidenceDao().finishDeletion(entry.id, System.currentTimeMillis()) != 1) {
            throw IOException("Could not finish the deletion record")
        }
    }

    private suspend fun indexRecovered(file: File) {
        val dao = db.evidenceDao()
        val fileHash = Crypto.sha256(file)
        val createdAt = evidenceTimestamp(file.name) ?: file.lastModified()
        val media = mediaMetadata(file.name)
        dao.insertChained(
            Evidence(
                createdAt = createdAt,
                encryptedFile = file.name,
                latitude = null,
                longitude = null,
                threatLabel = "Recovered evidence",
                threatScore = 0,
                sha256 = "",
                previousHash = null,
                incidentId = media?.second ?: createdAt.toString(),
                mediaType = media?.first ?: "AUDIO",
                mimeType = media?.third ?: "audio/mp4"
            ),
            fileHash
        )
    }

    private fun cleanMatchingRaw(sealed: File) {
        val raw = pendingRawFor(sealed.name) ?: return
        if (sealed.isFile && raw.isFile && runCatching {
                inspectHeld(sealed) { Crypto.sha256(it) == Crypto.sha256(raw) }
            }.getOrDefault(false)) raw.delete()
    }

    private fun inspectHeld(held: File, inspect: (File) -> Boolean): Boolean {
        val scratch = File.createTempFile("interrupted_check_", ".tmp", cacheDir)
        return try {
            Crypto.decrypt(held, scratch, key)
            inspect(scratch)
        } finally {
            check(scratch.delete() || !scratch.exists())
        }
    }

    private fun queueInterrupted(file: File) {
        fileScope.launch {
            sealMutex.withLock { protectInterrupted(file.name) }
        }
    }

    private fun protectInterrupted(name: String) {
        val item = recovery.protect(name)
        interrupted.value = interrupted.value.filterNot { it.name == name } + listOfNotNull(item)
    }

    private fun resolveInterrupted(item: InterruptedItem, delete: Boolean) {
        if (!vaultUnlocked) return
        lifecycleScope.launch {
            val success = withContext(NonCancellable + Dispatchers.IO) {
                sealMutex.withLock {
                    if (item !in interrupted.value) return@withLock true
                    try {
                        if (delete) recovery.discard(item)
                        else {
                            protectInterrupted(item.name)
                            check(db.evidenceDao().entryIdForFile(item.destination) == null)
                            recovery.recover(item, { held ->
                                inspectHeld(held) { hasReadableMedia(it, item.name) }
                            }, ::indexRecovered)
                        }
                        interrupted.value = interrupted.value.filterNot { it.name == item.name }
                        true
                    } catch (_: Exception) {
                        false
                    }
                }
            }
            if (!success && vaultUnlocked) snackbarHostState.showSnackbar(
                com.bithead.shelter.ui.localization.tr("File unreadable or storage unavailable. Check the vault and retry.")
            )
        }
    }

    private suspend fun recoverOrphanedEvidence() {
        val result = withContext(NonCancellable + Dispatchers.IO) {
            sealMutex.withLock {
                if (startupRecoveryComplete) return@withLock null
                // Snapshot before Room work. Never enroll a camera capture started during recovery.
                val pendingNames = recovery.discover()
                try {
                    val dao = db.evidenceDao()
                    val entries = dao.allAscending()
                    val knownFiles = entries.mapTo(HashSet()) { it.encryptedFile }
                    var failure: String? = null

                    // A crash can interrupt deletion after the hash-only marker
                    // commits. Finish removing those files before scanning orphans.
                    for (entry in entries.filter { it.deletedFileHash != null && it.deletedAt == null }) {
                        try {
                            completePendingDeletion(entry)
                        } catch (e: Exception) {
                            failure = "Deletion #${entry.id}: ${e.message ?: "storage error"}"
                            break
                        }
                    }

                    // A crash after the Room commit but before plaintext cleanup
                    // can leave the matching pending raw file behind. A present
                    // encrypted file plus its DB row proves that cleanup is safe.
                    entries.filter { it.deletedFileHash == null }.forEach { entry ->
                        cleanMatchingRaw(File(filesDir, entry.encryptedFile))
                    }

                    val orphanedFiles = filesDir.listFiles()
                        .orEmpty()
                        .filter { file ->
                            file.isFile && isEvidenceEncryptedFile(file.name) &&
                                file.name !in knownFiles
                        }
                        .sortedWith(compareBy<File>(
                            { evidenceTimestamp(it.name) ?: Long.MAX_VALUE },
                            { it.lastModified() },
                            { it.name }
                        ))
                    var recovered = 0

                    for (file in orphanedFiles) {
                        try {
                            val raw = pendingRawFor(file.name) ?: continue
                            if (file.length() <= 28L || !inspectHeld(file) { hasReadableMedia(it, raw.name) }) {
                                throw IOException("Unreadable sealed capture")
                            }
                            indexRecovered(file)
                            cleanMatchingRaw(file)
                            recovered++
                        } catch (e: Exception) {
                            // Preserve this and all later files. Appending a newer
                            // orphan first would reverse their capture order.
                            if (failure == null) failure = e.message ?: "storage error"
                            break
                        }
                    }
                    RecoveryResult(recovered, failure)
                } catch (e: Exception) {
                    RecoveryResult(0, e.message ?: "storage error")
                } finally {
                    startupRecoveryComplete = true
                    cacheDir.listFiles()?.filter { it.name.startsWith("interrupted_check_") }?.forEach(File::delete)
                    pendingNames.forEach { protectInterrupted(it) }
                }
            }
        } ?: return

        if (result.recovered > 0) {
            lifecycleScope.launch { snackbarHostState.showSnackbar(
                "Recovered ${result.recovered} sealed recording${if (result.recovered == 1) "" else "s"} into the vault"
            ) }
        }
        result.failure?.let {
            lifecycleScope.launch { snackbarHostState.showSnackbar("Evidence recovery needs attention: $it") }
        }
    }

    private fun evidenceTimestamp(fileName: String): Long? =
        Regex("^evidence_(\\d+)").find(fileName)?.groupValues?.get(1)?.toLongOrNull()

    private fun isEvidenceEncryptedFile(fileName: String): Boolean =
        fileName.matches(Regex("evidence_\\d+\\.enc")) ||
            mediaMetadata(fileName) != null

    private fun mediaMetadata(fileName: String): Triple<String, String, String>? {
        val match = Regex("^evidence_\\d+_(image|video)_(\\d+)\\.(jpg|png|webp|heic|mp4)\\.enc$")
            .matchEntire(fileName) ?: return null
        val mime = when (match.groupValues[3]) {
            "jpg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "heic" -> "image/heic"
            else -> "video/mp4"
        }
        return Triple(match.groupValues[1].uppercase(Locale.US), match.groupValues[2], mime)
    }

    private fun pendingRawFor(encryptedFileName: String): File? {
        val captureId = evidenceTimestamp(encryptedFileName) ?: return null
        if (mediaMetadata(encryptedFileName) != null) {
            val name = encryptedFileName.removeSuffix(".enc")
            val extension = name.substringAfterLast('.')
            return File(File(filesDir, "pending"), "${name.removeSuffix(".$extension")}.raw.$extension")
        }
        return File(File(filesDir, "pending"), "evidence_$captureId.raw.m4a")
    }

    /**
     * Writes a shareable chain-of-custody JSON for one evidence entry and
     * hands it to the Android share sheet — the "give this to a lawyer/
     * officer" wow moment that ties the crypto work to a real-world outcome.
     */
    private fun exportChainOfCustody(evidence: Evidence) {
        if (!vaultUnlocked) return
        try {
            val json = IncidentSummary.toChainOfCustodyJson(evidence)
            val exportDir = File(cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, "shelter_evidence_${evidence.id}_custody.json")
            file.writeText(json)

            val uri = androidx.core.content.FileProvider.getUriForFile(
                this, "$packageName.files", file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent,
                com.bithead.shelter.ui.localization.tr("Share chain of custody record")))
        } catch (e: Exception) {
            lifecycleScope.launch { snackbarHostState.showSnackbar("Export failed: ${e.message}") }
        }
    }

    private fun toggleEvidencePlayback(evidence: Evidence) {
        if (!vaultUnlocked) return
        val player = mediaPlayer
        if (playbackState.evidenceId == evidence.id && playbackState.isPreparing) return
        if (playbackState.evidenceId == evidence.id && player != null) {
            if (runCatching { player.isPlaying }.getOrDefault(false)) {
                runCatching { player.pause() }
                playbackPositionJob?.cancel()
                playbackState = playbackState.copy(isPlaying = false)
            } else {
                try {
                    if (playbackState.durationMs > 0L && playbackState.positionMs >= playbackState.durationMs) {
                        player.seekTo(0L, MediaPlayer.SEEK_CLOSEST)
                        playbackState = playbackState.copy(positionMs = 0L)
                    }
                    player.start()
                    playbackState = playbackState.copy(isPlaying = true)
                    startPlaybackPositionUpdates(playbackRequestId)
                } catch (e: Exception) {
                    stopEvidencePlayback()
                    lifecycleScope.launch { snackbarHostState.showSnackbar("Playback failed: ${e.message}") }
                }
            }
            return
        }
        playEvidence(evidence)
    }

    private fun playEvidence(evidence: Evidence) {
        if (!vaultUnlocked) return
        stopEvidencePlayback()
        val encryptedFile = File(filesDir, evidence.encryptedFile)
        if (!encryptedFile.exists()) {
            lifecycleScope.launch { snackbarHostState.showSnackbar("Encrypted file not found") }
            return
        }

        val requestId = ++playbackRequestId
        val tempAudio = File(cacheDir, "temp_play_${evidence.id}_$requestId.m4a")
        playbackState = EvidencePlaybackState(evidenceId = evidence.id, isPreparing = true)
        playbackLoadJob = lifecycleScope.launch {
            var playerOwnsTemp = false
            try {
                withContext(Dispatchers.IO) {
                    if (tempAudio.exists() && !tempAudio.delete()) throw IOException("Could not clear playback cache")
                    Crypto.decrypt(encryptedFile, tempAudio, key)
                }
                if (requestId != playbackRequestId || !vaultUnlocked || !foreground) return@launch

                val player = MediaPlayer()
                mediaPlayer = player
                playbackTempFile = tempAudio
                player.setOnPreparedListener { prepared ->
                    if (requestId != playbackRequestId || !vaultUnlocked || !foreground || mediaPlayer !== prepared) {
                        releasePlaybackResources(prepared, tempAudio)
                        return@setOnPreparedListener
                    }
                    try {
                        val duration = prepared.duration.toLong().coerceAtLeast(0L)
                        prepared.start()
                        playbackState = EvidencePlaybackState(
                            evidenceId = evidence.id,
                            isPlaying = true,
                            durationMs = duration
                        )
                        startPlaybackPositionUpdates(requestId)
                    } catch (e: Exception) {
                        stopEvidencePlayback()
                        lifecycleScope.launch { snackbarHostState.showSnackbar("Playback failed: ${e.message}") }
                    }
                }
                player.setOnCompletionListener { completed ->
                    if (requestId != playbackRequestId || mediaPlayer !== completed) return@setOnCompletionListener
                    playbackPositionJob?.cancel()
                    playbackState = playbackState.copy(
                        isPreparing = false,
                        isPlaying = false,
                        positionMs = playbackState.durationMs
                    )
                    releasePlaybackResources(completed, tempAudio)
                }
                player.setOnErrorListener { failed, _, _ ->
                    if (requestId == playbackRequestId && mediaPlayer === failed) {
                        releasePlaybackResources(failed, tempAudio)
                        playbackState = EvidencePlaybackState()
                        lifecycleScope.launch { snackbarHostState.showSnackbar("This evidence audio could not be played") }
                    }
                    true
                }
                player.setDataSource(tempAudio.absolutePath)
                player.prepareAsync()
                playerOwnsTemp = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                if (requestId == playbackRequestId) {
                    playbackRequestId++
                    playbackPositionJob?.cancel()
                    playbackPositionJob = null
                    mediaPlayer?.let { releasePlaybackResources(it, playbackTempFile) }
                    playbackState = EvidencePlaybackState()
                    snackbarHostState.showSnackbar("Decryption or playback failed: ${e.message}")
                }
            } finally {
                if (!playerOwnsTemp) withContext(NonCancellable + Dispatchers.IO) { tempAudio.delete() }
            }
        }
    }

    private fun startPlaybackPositionUpdates(requestId: Long) {
        playbackPositionJob?.cancel()
        playbackPositionJob = lifecycleScope.launch {
            while (requestId == playbackRequestId) {
                delay(250L)
                val player = mediaPlayer ?: return@launch
                val isPlaying = runCatching { player.isPlaying }.getOrDefault(false)
                if (!isPlaying) return@launch
                val position = runCatching { player.currentPosition.toLong() }.getOrDefault(playbackState.positionMs)
                playbackState = playbackState.copy(isPlaying = true, positionMs = position)
            }
        }
    }

    private fun seekEvidencePlayback(evidence: Evidence, positionMs: Long) {
        if (!vaultUnlocked || playbackState.evidenceId != evidence.id) return
        val player = mediaPlayer ?: return
        val bounded = positionMs.coerceIn(0L, playbackState.durationMs)
        try {
            player.seekTo(bounded, MediaPlayer.SEEK_CLOSEST)
            playbackState = playbackState.copy(positionMs = bounded)
        } catch (e: Exception) {
            lifecycleScope.launch { snackbarHostState.showSnackbar("Could not seek in this recording: ${e.message}") }
        }
    }

    private fun stopEvidencePlayback() {
        playbackRequestId++
        playbackLoadJob?.cancel()
        playbackLoadJob = null
        playbackPositionJob?.cancel()
        playbackPositionJob = null
        mediaPlayer?.let { releasePlaybackResources(it, playbackTempFile) }
        mediaPlayer = null
        playbackTempFile?.delete()
        playbackTempFile = null
        playbackState = EvidencePlaybackState()
    }

    private fun openMediaPreview(evidence: Evidence) {
        if (!vaultUnlocked || evidence.mediaType.equals("AUDIO", ignoreCase = true)) return
        closeMediaPreview()
        val encryptedFile = File(filesDir, evidence.encryptedFile)
        if (!encryptedFile.exists()) {
            lifecycleScope.launch { snackbarHostState.showSnackbar("Encrypted media file not found") }
            return
        }
        val requestId = ++mediaPreviewRequestId
        val extension = when {
            evidence.mimeType.contains("png", true) -> "png"
            evidence.mimeType.contains("webp", true) -> "webp"
            evidence.mimeType.contains("heic", true) -> "heic"
            evidence.mediaType.equals("VIDEO", true) -> "mp4"
            else -> "jpg"
        }
        val temporary = File(cacheDir, "temp_preview_${evidence.id}_$requestId.$extension")
        mediaPreviewState = EvidenceMediaPreviewState(
            evidenceId = evidence.id,
            mediaType = evidence.mediaType,
            mimeType = evidence.mimeType,
            isPreparing = true
        )
        mediaPreviewJob = lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (temporary.exists() && !temporary.delete()) throw IOException("Could not clear preview cache")
                    Crypto.decrypt(encryptedFile, temporary, key)
                }
                if (requestId != mediaPreviewRequestId || !vaultUnlocked || !foreground) {
                    temporary.delete()
                    return@launch
                }
                mediaPreviewTempFile = temporary
                mediaPreviewState = EvidenceMediaPreviewState(
                    evidenceId = evidence.id,
                    mediaType = evidence.mediaType,
                    mimeType = evidence.mimeType,
                    filePath = temporary.absolutePath
                )
            } catch (cancelled: CancellationException) {
                temporary.delete()
                throw cancelled
            } catch (error: Exception) {
                temporary.delete()
                if (requestId == mediaPreviewRequestId) {
                    mediaPreviewState = EvidenceMediaPreviewState()
                    snackbarHostState.showSnackbar("Media preview failed: ${error.message}")
                }
            }
        }
    }

    private fun closeMediaPreview() {
        mediaPreviewRequestId++
        mediaPreviewJob?.cancel()
        mediaPreviewJob = null
        mediaPreviewTempFile?.delete()
        mediaPreviewTempFile = null
        mediaPreviewState = EvidenceMediaPreviewState()
    }

    private fun releasePlaybackResources(player: MediaPlayer, tempAudio: File?) {
        if (mediaPlayer === player) mediaPlayer = null
        runCatching { player.release() }
        tempAudio?.delete()
        if (playbackTempFile == tempAudio) playbackTempFile = null
    }

    override fun onDestroy() {
        super.onDestroy()
        gestureDetector.close()
        speechEpoch++
        speechRecognizer?.destroy()
        stopEvidencePlayback()
    }
}
