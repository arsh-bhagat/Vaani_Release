package com.bithead.shelter.feature.settings

import com.bithead.shelter.ui.screens.*

import com.bithead.shelter.ui.localization.uiText
import com.bithead.shelter.ui.localization.tr

import androidx.compose.material3.Text
import android.content.Intent
import android.location.Location
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import com.bithead.shelter.R
import com.bithead.shelter.ui.walkthrough.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bithead.shelter.data.preferences.TrustedContact
import com.bithead.shelter.services.CachedLocation
import com.bithead.shelter.services.ScreenOffSession
import com.bithead.shelter.services.Recording
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bithead.shelter.services.ContactAlertStatus
import com.bithead.shelter.ui.components.*
import com.bithead.shelter.ui.theme.*
import java.util.Date

@Composable
internal fun SettingsScreen(power: com.bithead.shelter.domain.usecases.PowerPolicy,
    criticalGestures: Boolean, pauseAtFive: Boolean, setOptions: (Boolean, Boolean) -> Unit,
    safeword: String, listening: Boolean, onListen: (Boolean) -> Unit,
    gestureWakeMode: Boolean, onGestureWakeModeChange: (Boolean) -> Unit, edit: () -> Unit,
    onAudioAccess: () -> Unit, onNotificationAccess: () -> Unit, quickExit: () -> Unit,
    unlocked: Boolean, unlock: () -> Unit,
    trustedContacts: List<TrustedContact>, smsStatuses: List<ContactAlertStatus>, locationTracking: Boolean,
    cachedLocation: CachedLocation?, onAddContact: (String, String) -> Unit, onRemoveContact: (String) -> Unit,
    onPickContact: () -> Unit, onLocationTrackingChange: (Boolean) -> Unit,
    onRequestSmsPermission: () -> Unit, onImportMedia: () -> Unit, onCaptureMedia: () -> Unit,
    replay: () -> Unit, featureHelp: () -> Unit, tourEnabled: Boolean, speechStatus: String,
    onUseSuggestedSafeword: (String) -> Unit, onRefreshSpeech: () -> Unit, onDownloadSpeech: () -> Unit, onPractice: () -> Unit) {
    val context = LocalContext.current
    var contactName by remember(unlocked) { mutableStateOf("") }
    var contactNumber by remember(unlocked) { mutableStateOf("") }
    LazyColumn(modifier = Modifier.testTag("settings_list"), state = LocalWalkthrough.current?.lists?.get(4) ?: rememberLazyListState(), contentPadding = PaddingValues(SafetySpacing.page), verticalArrangement = Arrangement.spacedBy(SafetySpacing.section)) {
        item(key = "contacts") {
            Panel(Modifier.featureTarget(FeatureHelp.CONTACTS)) {
                Heading("Trusted contacts")
                FeatureHelpLink(FeatureHelp.CONTACTS)
                Caption("Emergency SMS sends only to contacts you add here.")
                if (!unlocked) {
                    Button(onClick = unlock) { Text(uiText("Unlock vault")) }
                    return@Panel
                }
                trustedContacts.forEach { contact ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(contact.name); Caption(contact.number) }
                        TextButton(onClick = { onRemoveContact(contact.number) }) { Text(uiText("Remove")) }
                    }
                }
                Column(Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(contactName, { contactName = it }, Modifier.fillMaxWidth(),
                        label = { Text(uiText("Name")) }, singleLine = true)
                    OutlinedTextField(contactNumber, { contactNumber = it }, Modifier.fillMaxWidth(),
                        label = { Text(uiText("Phone number")) }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            onAddContact(contactName, contactNumber)
                            contactName = ""; contactNumber = ""
                        }) { Text(uiText("Add")) }
                        OutlinedButton(onClick = onPickContact) { Text(uiText("Pick contact")) }
                    }
                    OutlinedButton(onClick = onRequestSmsPermission, modifier = Modifier.fillMaxWidth()) {
                        Text(uiText("Allow emergency SMS"))
                    }
                }
                smsStatuses.forEach { status -> Row { Text(status.name); Caption(": ${tr(status.status)}") } }
            }
        }
        item { Panel { Heading("Location protection"); FeatureHelpLink(FeatureHelp.LOCATION); Caption("Tracks until stopped. SOS includes only fixes up to two minutes old."); Row(verticalAlignment = Alignment.CenterVertically) { Text(uiText("Share location in SOS"), Modifier.weight(1f)); BrutalSwitch(locationTracking, onLocationTrackingChange, label = "Share location in SOS") }; if (unlocked) Caption(if (cachedLocation == null) "No location fix cached yet" else "Last fix: ${java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, context.resources.configuration.locales[0]).format(Date(cachedLocation.timestampMillis))}") } }
        item(key = "ui_language") { UiLanguageSettingsCard(tourEnabled) }
        item(key = "privacy") { PrivacyPolicy() }
        item(key = "language") { SpeechSettingsCard(safeword.takeIf { unlocked }, speechStatus, onUseSuggestedSafeword,
            onRefreshSpeech, onDownloadSpeech, tourEnabled) }
        item(key = "help") { Panel(Modifier.featureTarget(FeatureHelp.REPLAY)) {
            Heading(stringResource(R.string.tour_help))
            Button(onClick = replay, enabled = tourEnabled) { Text(stringResource(R.string.tour_replay)) }
            TextButton(onClick = featureHelp) { Text(stringResource(R.string.tour_feature_help)) }
            if (!tourEnabled) Caption(stringResource(R.string.tour_wait))
        } }
        item { Heading("Protection preferences") }
        item { Panel {
            Heading("Battery protection")
            Caption("At 20% or in Battery Saver, voice checks last 8 seconds and recordings last 2 minutes. At 10% or below, new alerts use SMS only.")
            Caption("Two motion events 5–15 seconds apart send SOS without voice")
            Caption("Requires motion mode. Accidental movements can send real SMS and your permitted location.")
            if (unlocked) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(uiText("Enable two-motion SOS at 10% or less"), Modifier.weight(1f))
                    BrutalSwitch(criticalGestures, { setOptions(it, pauseAtFive) }, label = "Enable two-motion SOS at 10% or less")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(uiText("Pause motion at 5% or less"), Modifier.weight(1f))
                    BrutalSwitch(pauseAtFive, { setOptions(criticalGestures, it) }, label = "Pause motion at 5% or less")
                }
            } else Button(onClick = unlock) { Text(uiText("Unlock vault")) }
        } }
        item { Panel {
            Heading("Feature access")
            OutlinedButton(onClick = onAudioAccess) { Text(uiText("Allow microphone")) }
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                OutlinedButton(onClick = onNotificationAccess) { Text(uiText("Allow notifications")) }
            }
        } }
        item(key = "screen_off") { Panel {
            val armed by ScreenOffSession.active.collectAsStateWithLifecycle()
            val error by ScreenOffSession.error.collectAsStateWithLifecycle()
            val recording by Recording.state.collectAsStateWithLifecycle()
            val unavailable = ScreenOffSession.unavailable(context)
            Heading("Screen-off protection")
            Caption("Motion can open the microphone while locked. Your safeword triggers SMS, permitted location and recording. Protection ends after SOS or when stopped.")
            if (criticalGestures) Caption("Two motion events 5–15 seconds apart send SOS without voice at 10% or less, even while locked.")
            if (armed) {
                Caption(if (power.motionAllowed(criticalGestures, pauseAtFive)) "Armed for screen off"
                    else "Motion paused • manual SOS available")
                Button(onClick = { ScreenOffSession.request(context, false) }) { Text(uiText("Stop monitoring")) }
            } else {
                if (unavailable != null) Caption(unavailable)
                else if (!gestureWakeMode) Caption("Enable motion confirmation first.")
                error?.let { Caption(it) }
                if (unlocked) Button(
                    enabled = gestureWakeMode && unavailable == null && recording.id == null && tourEnabled,
                    onClick = { ScreenOffSession.request(context, true) }
                ) { Text(uiText("Arm screen-off protection")) }
                else Button(onClick = unlock) { Text(uiText("Unlock vault")) }
            }
        } }
        item { Heading("ACOUSTIC TRIGGER") }
        item { Panel(color = ShelterSurfaceRaised) {
            if (!unlocked) {
                Caption("Unlock to view, practice or change your safeword")
                OutlinedButton(onClick = unlock) { Text(uiText("Unlock vault")) }
            } else {
                Caption("Current safeword phrase")
                Heading("“$safeword”")
                val monitoring by ScreenOffSession.active.collectAsStateWithLifecycle()
                OutlinedButton(onClick = onPractice, enabled = tourEnabled && !power.smsOnly && !monitoring) {
                    Text(uiText("Practice safeword"))
                }
                if (monitoring) Caption("Stop screen-off monitoring before practice.")
                else if (power.smsOnly) Caption("Practice requires more than 10% battery.")
                Action("Edit safeword", Icons.Outlined.Edit, edit, primary = false)
            }
            Row(verticalAlignment = Alignment.CenterVertically) { Text(uiText("Continuous acoustic trigger"), Modifier.weight(1f)); BrutalSwitch(listening, onListen, enabled = power == com.bithead.shelter.domain.usecases.PowerPolicy.NORMAL, label = "Continuous acoustic trigger") }
            Caption("Continuous listening pauses in power saving modes.")
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(uiText("Motion confirmation"), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                BrutalSwitch(gestureWakeMode, onGestureWakeModeChange, label = "Motion confirmation")
            }
            Caption("Motion checks for your safeword for up to 15 seconds above 10% battery.")
            Caption("Motion rules can miss events or respond to ordinary handling. Test on your device before relying on this feature.")
            Caption("Offline recognition depends on your device.")
            FeatureHelpLink(FeatureHelp.GESTURE)
            FeatureHelpLink(FeatureHelp.SAFEWORD)
        } }
        item { Heading("DEVICE & VAULT SECURITY") }
        item { Panel { Heading("Biometric vault lock"); FeatureHelpLink(FeatureHelp.SECURITY); Caption("Uses your device fingerprint, face, or screen lock. The vault locks when the app leaves the foreground."); Action("Device security settings", Icons.Outlined.Fingerprint, { context.startActivity(Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)) }, primary = false) } }
        item { Panel { Heading("Camera evidence"); FeatureHelpLink(FeatureHelp.CAMERA); Caption("Capture private photos or silent videos up to 60 seconds, then seal them in the encrypted vault."); Action("Open private camera", Icons.Outlined.PhotoCamera, onCaptureMedia); Action("Import image or video", Icons.Outlined.FileOpen, onImportMedia, primary = false) } }
        item(key = "quick_exit") { Panel(Modifier.featureTarget(FeatureHelp.QUICK_EXIT)) {
            Heading("Lock and exit")
            FeatureHelpLink(FeatureHelp.QUICK_EXIT)
            Caption("Locks private details and leaves VAANI. Active recording and armed services continue.")
            Action("Lock and exit", Icons.Outlined.Lock, quickExit, primary = false)
        } }
        item { Panel {
            Heading("Emergency dispatch")
            FeatureHelpLink(FeatureHelp.DISPATCH)
            Caption("SMS goes to trusted contacts only. VAANI does not dispatch emergency services.")
        } }
    }
}
