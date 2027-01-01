package com.bithead.shelter.feature.emergency

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.Intent
import android.provider.Settings
import android.content.pm.PackageManager
import com.bithead.shelter.services.EmergencySms
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bithead.shelter.domain.usecases.PowerPolicy
import com.bithead.shelter.services.ContactAlertStatus
import com.bithead.shelter.services.ScreenOffSession
import com.bithead.shelter.ui.components.*
import com.bithead.shelter.ui.localization.uiText
import com.bithead.shelter.ui.screens.*
import com.bithead.shelter.ui.theme.*
import com.bithead.shelter.ui.walkthrough.*
import kotlinx.coroutines.delay

@Composable
internal fun EmergencyScreen(
    power: PowerPolicy, criticalGestures: Boolean, pauseAtFive: Boolean,
    recordingSeconds: Int, recordingStarted: Boolean, emergency: Boolean,
    isSealing: Boolean, mediaBusy: Boolean, phraseSet: Boolean, alertMessage: String?,
    listeningActive: Boolean, gestureWindowOpening: Boolean, gestureWindowSecondsRemaining: Int,
    onTrigger: () -> Unit, contacts: () -> Unit, settings: () -> Unit, allowMic: () -> Unit, decoyDelay: Int, scheduleDecoy: (Int) -> Unit,
    trustedContactCount: Int, openCamera: () -> Unit, activeIncidentId: String?,
    locationTracking: Boolean, statuses: List<ContactAlertStatus>, smsTime: Long, vaultAvailable: Boolean
) {
    val context = LocalContext.current
    val armed by ScreenOffSession.active.collectAsStateWithLifecycle()
    fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) ==
        PackageManager.PERMISSION_GRANTED
    var audio by remember { mutableStateOf(false) }
    var sms by remember { mutableStateOf(false) }
    var sim by remember { mutableStateOf(false) }
    fun airplaneMode() = Settings.Global.getInt(context.contentResolver,
        Settings.Global.AIRPLANE_MODE_ON, 0) != 0
    var airplane by remember { mutableStateOf(airplaneMode()) }
    LifecycleResumeEffect(context) {
        airplane = airplaneMode()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { airplane = airplaneMode() }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_AIRPLANE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        audio = granted(Manifest.permission.RECORD_AUDIO)
        sms = granted(Manifest.permission.SEND_SMS)
        sim = EmergencySms.hasDefaultSim()
        onPauseOrDispose { context.unregisterReceiver(receiver) }
    }
    val canText = trustedContactCount > 0 && sms && sim
    val canRecord = audio && !power.smsOnly && !isSealing && !mediaBusy
    val recording = emergency && recordingStarted
    val title = when {
        recording -> "Recording active"
        emergency -> "Starting recorder"
        isSealing -> "Sealing evidence"
        !canText -> "Setup incomplete"
        !canRecord -> "SMS only"
        else -> "SOS configured"
    }
    val action = when {
        canText && canRecord -> "Hold 2s for SOS"
        canText -> "Hold 2s for SMS only"
        canRecord -> "Hold 2s to record"
        else -> "SOS unavailable"
    }
    val smsState = when {
        trustedContactCount == 0 -> "No trusted contacts"
        !sms -> "SMS permission missing"
        !sim -> "No default SMS SIM"
        else -> "Contacts: $trustedContactCount"
    }
    LazyColumn(
        state = LocalWalkthrough.current?.lists?.get(0) ?: rememberLazyListState(),
        contentPadding = PaddingValues(SafetySpacing.page),
        verticalArrangement = Arrangement.spacedBy(SafetySpacing.section)
    ) {
        item(key = "alert") {
            Column(verticalArrangement = Arrangement.spacedBy(SafetySpacing.gap)) {
                Text(uiText(title), Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (recording) CrimsonText else TextBone)
                Surface(shape = MaterialTheme.shapes.medium,
                    color = if (recording) CrimsonContainer else SurfacePanel) {
                    Column(Modifier.fillMaxWidth().padding(SafetySpacing.page),
                        verticalArrangement = Arrangement.spacedBy(SafetySpacing.gap)) {
                        if (emergency) {
                            if (recording) RecordingTimer(activeIncidentId)
                            BrutalButton(onTrigger, Modifier.fillMaxWidth(), tone = BrutalButtonTone.Emergency) {
                                Text(uiText(if (recording) "Stop & seal audio" else "Stop recording"))
                            }
                            if (recording) {
                                Caption("Audio continues when locked. Stop from VAANI or the notification.")
                                Caption(if (recordingSeconds == 120) "Auto-seals after 2 minutes" else "Auto-seals after 5 minutes")
                            }
                        } else {
                            TactileHoldButton(onTrigger, action, Modifier.featureTarget(FeatureHelp.ALERT),
                                enabled = canText || canRecord)
                            Caption(when {
                                !canText -> "No text will be sent. Check emergency SMS setup."
                                canRecord -> "VAANI will try to text your contacts and record audio."
                                power.smsOnly -> "Low battery • SMS only"
                                !audio -> "Microphone permission denied"
                                else -> "Recorder busy"
                            })
                            if (canRecord && !vaultAvailable) {
                                Text(uiText("Set up a device screen lock or biometrics to access the vault."), color = CrimsonText)
                            }
                            if (canText && airplane) {
                                Text(uiText("Airplane mode is on. SMS may fail."), color = CrimsonText)
                            } else if (canText) Caption("Delivery depends on your SIM and signal.")
                            if (!canText) {
                                TextButton(onClick = contacts) { Text(uiText("Trusted contacts")) }
                            }
                            if (!audio && !power.smsOnly) {
                                TextButton(onClick = allowMic) { Text(uiText("Allow microphone")) }
                            }
                            if (!canText && !canRecord) {
                                val dial = Intent(Intent.ACTION_DIAL)
                                if (dial.resolveActivity(context.packageManager) != null) {
                                    OutlinedButton(onClick = { context.startActivity(dial) }) { Text(uiText("Open dialer")) }
                                }
                            }
                        }
                    }
                }
                if (smsTime > 0 || alertMessage != null || statuses.isNotEmpty()) {
                    val summary = summarizeAlerts(statuses)
                    val result = alertMessage ?: summary.message
                    val warning = result != summary.message || summary == AlertSummary.FAILED ||
                        summary == AlertSummary.PARTIAL || summary == AlertSummary.UNKNOWN || summary == AlertSummary.UNAVAILABLE
                    Text(uiText("Latest SMS attempt") + " · " + uiText(result),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (warning) CrimsonText else ShelterBlueSoft)
                    if (smsTime > 0 && alertMessage == null) {
                        val locale = java.util.Locale.forLanguageTag(com.bithead.shelter.ui.localization.LocalUiLanguage.current)
                        val time = remember(smsTime, locale) {
                            java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,
                                java.text.DateFormat.SHORT, locale).format(java.util.Date(smsTime))
                        }
                        Caption(time)
                    }
                    if (statuses.isNotEmpty() && alertMessage == null) DeliveryCounts(statuses)
                    if (warning || summary == AlertSummary.SENT) {
                        Caption("If you need help now, try another way to reach someone.")
                    }
                }
            }
        }
        item(key = "safeword") {
            Column {
                Text(uiText("Protection"), color = GoldPrimary, style = MaterialTheme.typography.labelLarge)
                StatusRow("Emergency SMS", smsState)
                StatusRow("Microphone", when {
                    recording -> "Recording active"
                    power.smsOnly -> "Paused"
                    !audio -> "Permission needed"
                    listeningActive -> "Listening"
                    gestureWindowOpening -> "Starting"
                    else -> "Allowed"
                })
                StatusRow("SOS location", if (locationTracking) "Enabled" else "Off")
                StatusRow("Screen-off motion", when {
                    !armed -> "Off"
                    emergency || !power.motionAllowed(criticalGestures, pauseAtFive) -> "Paused"
                    power.smsOnly -> "Two-motion SOS"
                    else -> "Armed"
                })
                StatusRow("Safeword", if (phraseSet) "Set • Hidden" else "Missing",
                    Modifier.featureTarget(FeatureHelp.SAFEWORD))
                if (gestureWindowSecondsRemaining > 0) Caption("Listening window: ${gestureWindowSecondsRemaining}s remaining")
                TextButton(onClick = settings) { Text(uiText("Protection preferences")) }
            }
        }
        item { Action("Private camera", Icons.Outlined.PhotoCamera, openCamera, primary = false) }
        item(key = "decoy") {
            Panel {
                Heading("Fake incoming call")
                FeatureHelpLink(FeatureHelp.DECOY)
                Caption(if (decoyDelay > 0) "Scheduled in ${decoyDelay}s" else "Local incoming-call simulation")
                Row(Modifier.fillMaxWidth().featureTarget(FeatureHelp.DECOY),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 15, 30).forEach { seconds ->
                        BrutalButton({ scheduleDecoy(seconds) }, Modifier.weight(1f), tone = BrutalButtonTone.Neutral) {
                            Text(uiText(if (seconds == 0) "Now" else "+${seconds}s"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(uiText(label), Modifier.weight(1f))
        Text(uiText(value), Modifier.weight(1f), textAlign = TextAlign.End, color = ShelterBlueSoft)
    }
    HorizontalDivider(color = BorderSubtle)
}

@Composable
private fun DeliveryCounts(statuses: List<ContactAlertStatus>) {
    val counts = statuses.groupingBy { summarizeAlerts(listOf(it)) }.eachCount()
    val parts = mutableListOf<String>()
    for ((state, count) in counts) parts.add("$count " + uiText(when (state) {
        AlertSummary.DELIVERED -> "Delivered"
        AlertSummary.SENT -> "Sent"
        AlertSummary.PENDING -> "Pending"
        AlertSummary.UNKNOWN -> "Unconfirmed"
        else -> "Failed"
    }))
    Text(parts.joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun RecordingTimer(incident: String?) {
    val start = incident?.toLongOrNull() ?: return
    var elapsed by remember(start) { mutableLongStateOf(0L) }
    LaunchedEffect(start) {
        while (true) {
            elapsed = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
            delay(1000L)
        }
    }
    TimerDisplay(elapsed)
}
