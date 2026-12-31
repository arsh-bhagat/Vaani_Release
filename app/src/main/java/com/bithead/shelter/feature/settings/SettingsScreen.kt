package com.bithead.shelter.feature.settings

import com.bithead.shelter.ui.screens.*
import com.bithead.shelter.feature.education.SafetyGuides

import com.bithead.shelter.ui.localization.uiText

import androidx.compose.material3.Text
import android.content.Intent
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import com.bithead.shelter.R
import com.bithead.shelter.ui.walkthrough.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

internal enum class SettingsPage(val label: String) {
    CONTACTS("Trusted contacts"), LOCATION("Location protection"), MOTION("Motion confirmation"),
    SAFEWORD("Safeword"), SCREEN_OFF("Screen-off protection"), BATTERY("Battery protection"),
    ACCESS("Feature access"), SPEECH("Speech language"), LANGUAGE("Interface language"),
    VAULT("Biometric vault lock"), CAMERA("Camera evidence"), EXIT("Lock and exit"),
    GUIDES("Safety guides"), PRIVACY("Privacy policy"), HELP("");

    val icon: ImageVector get() = when (this) {
        CONTACTS -> Icons.Outlined.People
        LOCATION -> Icons.Outlined.LocationOn
        MOTION -> Icons.Outlined.Vibration
        SAFEWORD -> Icons.Outlined.Mic
        SCREEN_OFF -> Icons.Outlined.ScreenLockPortrait
        BATTERY -> Icons.Outlined.BatteryChargingFull
        ACCESS -> Icons.Outlined.Tune
        SPEECH -> Icons.Outlined.RecordVoiceOver
        LANGUAGE -> Icons.Outlined.Language
        VAULT -> Icons.Outlined.Fingerprint
        CAMERA -> Icons.Outlined.PhotoCamera
        EXIT -> Icons.Outlined.Lock
        GUIDES -> Icons.Outlined.MenuBook
        PRIVACY -> Icons.Outlined.PrivacyTip
        HELP -> Icons.Outlined.Info
    }

    @Composable
    fun title() = if (this == HELP) stringResource(R.string.tour_help) else uiText(label)
}

@Composable
internal fun SettingsScreen(
    page: SettingsPage?, select: (SettingsPage?) -> Unit,
    power: com.bithead.shelter.domain.usecases.PowerPolicy,
    criticalGestures: Boolean, pauseAtFive: Boolean, setOptions: (Boolean, Boolean) -> Unit,
    safeword: String,
    gestureWakeMode: Boolean, onGestureWakeModeChange: (Boolean) -> Unit, edit: () -> Unit,
    onAudioAccess: () -> Unit, onNotificationAccess: () -> Unit, quickExit: () -> Unit,
    unlocked: Boolean, unlock: () -> Unit,
    trustedContacts: List<TrustedContact>, smsStatuses: List<ContactAlertStatus>, locationTracking: Boolean,
    cachedLocation: CachedLocation?, onAddContact: (String, String) -> Unit, onRemoveContact: (String) -> Unit,
    onPickContact: () -> Unit, onLocationTrackingChange: (Boolean) -> Unit,
    onRequestSmsPermission: () -> Unit, onImportMedia: () -> Unit, onCaptureMedia: () -> Unit,
    replaySetup: () -> Unit, replay: () -> Unit, featureHelp: () -> Unit, tourEnabled: Boolean, speechStatus: String,
    onUseSuggestedSafeword: (String) -> Unit, onRefreshSpeech: () -> Unit, onDownloadSpeech: () -> Unit, onPractice: () -> Unit) {
    val menuState = rememberLazyListState()
    if (page == null) {
        LazyColumn(state = menuState, modifier = Modifier.testTag("settings_menu"),
            contentPadding = PaddingValues(SafetySpacing.page)) {
            items(SettingsPage.entries, key = { it.name }) { destination ->
                val endGroup = destination == SettingsPage.LOCATION || destination == SettingsPage.BATTERY ||
                    destination == SettingsPage.LANGUAGE || destination == SettingsPage.EXIT
                Surface(color = SurfacePanel) {
                    DestinationRow(destination.title(), destination.icon) { select(destination) }
                }
                if (endGroup) Spacer(Modifier.height(SafetySpacing.gap))
                else if (destination != SettingsPage.HELP) HorizontalDivider(color = BorderSubtle)
            }
        }
        return
    }
    val context = LocalContext.current
    var removal by remember(page, unlocked) { mutableStateOf<TrustedContact?>(null) }
    if (unlocked) removal?.takeIf { it in trustedContacts }?.let { contact ->
        RemovalDialog(
            "Remove trusted contact?",
            contact.name + "\n" + contact.number + "\n\n" + uiText("This number will no longer receive your SOS texts."),
            "Remove",
            dismiss = { removal = null },
            confirm = { removal = null; onRemoveContact(contact.number) }
        )
    }
    var contactName by remember(unlocked) { mutableStateOf("") }
    var contactNumber by remember(unlocked) { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { select(null) }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.tour_back), tint = GoldPrimary)
            }
            Text(page.title(), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        }
        if (page == SettingsPage.GUIDES) {
            SafetyGuides()
            return@Column
        }
        if (page == SettingsPage.PRIVACY) {
            PrivacyPolicy()
            return@Column
        }
        LazyColumn(
            modifier = Modifier.testTag("settings_list"),
            state = LocalWalkthrough.current?.lists?.get(4) ?: rememberLazyListState(),
            contentPadding = PaddingValues(SafetySpacing.page),
            verticalArrangement = Arrangement.spacedBy(SafetySpacing.section)
        ) {
            when (page) {
                SettingsPage.CONTACTS -> {
                    item(key = "contacts") {
                        Panel(Modifier.featureTarget(FeatureHelp.CONTACTS)) {
                            FeatureHelpLink(FeatureHelp.CONTACTS)
                            Caption("Emergency SMS sends only to contacts you add here.")
                            if (!unlocked) {
                                Button(onClick = unlock) { Text(uiText("Unlock vault")) }
                                return@Panel
                            }
                            if (trustedContacts.isEmpty()) {
                                InfoBlock(Icons.Outlined.PersonAdd, "No trusted contacts",
                                    "Add a number or choose someone from your contacts.")
                            }
                            trustedContacts.forEach { contact ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) { Text(contact.name); Caption(contact.number) }
                                    TextButton(onClick = { removal = contact }) { Text(uiText("Remove"), color = CrimsonText) }
                                }
                            }
                            Column(Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                OutlinedTextField(contactName, { contactName = it }, Modifier.fillMaxWidth(),
                                    label = { Text(uiText("Name")) }, singleLine = true)
                                OutlinedTextField(contactNumber, { contactNumber = it }, Modifier.fillMaxWidth(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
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
                            if (smsStatuses.isNotEmpty()) SectionLabel("Latest SMS attempt")
                            smsStatuses.forEach { status ->
                                Column {
                                    Text(status.name)
                                    Caption(status.status)
                                }
                            }
                        }
                    }
                    item { Panel {
                        Heading("Emergency dispatch")
                        FeatureHelpLink(FeatureHelp.DISPATCH)
                        Caption("SMS goes to trusted contacts only. VAANI does not dispatch emergency services.")
                    } }
                }
                SettingsPage.LOCATION -> {
                    item { Panel {
                        FeatureHelpLink(FeatureHelp.LOCATION)
                        Caption("Tracks until stopped. SOS includes only fixes up to two minutes old.")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(uiText("Share location in SOS"), Modifier.weight(1f))
                            BrutalSwitch(locationTracking, onLocationTrackingChange, label = "Share location in SOS")
                        }
                        if (unlocked) {
                            val formatter = java.text.DateFormat.getDateTimeInstance(
                                java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, context.resources.configuration.locales[0])
                            Caption(if (cachedLocation == null) "No location fix cached yet"
                                else "Last fix: ${formatter.format(Date(cachedLocation.timestampMillis))}")
                        }
                    } }
                }
                SettingsPage.MOTION -> {
                    item { Panel {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(uiText("Motion confirmation"), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            BrutalSwitch(gestureWakeMode, onGestureWakeModeChange, label = "Motion confirmation")
                        }
                        Caption("Motion checks for your safeword for up to 15 seconds above 10% battery.")
                        Caption("Motion rules can miss events or respond to ordinary handling. Test on your device before relying on this feature.")
                        Caption("Offline recognition depends on your device.")
                        FeatureHelpLink(FeatureHelp.GESTURE)
                    } }
                }
                SettingsPage.SAFEWORD -> {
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
                        FeatureHelpLink(FeatureHelp.SAFEWORD)
                    } }
                }
                SettingsPage.SCREEN_OFF -> {
                    item(key = "screen_off") { Panel {
                        val armed by ScreenOffSession.active.collectAsStateWithLifecycle()
                        val error by ScreenOffSession.error.collectAsStateWithLifecycle()
                        val recording by Recording.state.collectAsStateWithLifecycle()
                        val unavailable = ScreenOffSession.unavailable(context)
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
                }
                SettingsPage.BATTERY -> {
                    item { Panel {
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
                }
                SettingsPage.ACCESS -> {
                    item { Panel {
                        OutlinedButton(onClick = onAudioAccess) { Text(uiText("Allow microphone")) }
                        if (android.os.Build.VERSION.SDK_INT >= 33) {
                            OutlinedButton(onClick = onNotificationAccess) { Text(uiText("Allow notifications")) }
                        }
                    } }
                }
                SettingsPage.SPEECH -> {
                    item(key = "language") { SpeechSettingsCard(safeword.takeIf { unlocked }, speechStatus, onUseSuggestedSafeword,
                        onRefreshSpeech, onDownloadSpeech, tourEnabled) }
                }
                SettingsPage.LANGUAGE -> {
                    item(key = "ui_language") { UiLanguageSettingsCard(tourEnabled) }
                }
                SettingsPage.VAULT -> {
                    item { Panel { FeatureHelpLink(FeatureHelp.SECURITY); Caption("Uses your device fingerprint, face, or screen lock. The vault locks when the app leaves the foreground."); Action("Device security settings", Icons.Outlined.Fingerprint, { context.startActivity(Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)) }, primary = false) } }
                }
                SettingsPage.CAMERA -> {
                    item { Panel { FeatureHelpLink(FeatureHelp.CAMERA); Caption("Capture private photos or silent videos up to 60 seconds, then seal them in the encrypted vault."); Action("Open private camera", Icons.Outlined.PhotoCamera, onCaptureMedia); Action("Import image or video", Icons.Outlined.FileOpen, onImportMedia, primary = false) } }
                }
                SettingsPage.EXIT -> {
                    item(key = "quick_exit") { Panel {
                        FeatureHelpLink(FeatureHelp.QUICK_EXIT)
                        Caption("Locks private details and leaves VAANI. Active recording and armed services continue.")
                        Action("Lock and exit", Icons.Outlined.Lock, quickExit, primary = false)
                    } }
                }
                SettingsPage.HELP -> {
                    item(key = "help") { Panel(Modifier.featureTarget(FeatureHelp.REPLAY)) {
                        OutlinedButton(onClick = replaySetup, enabled = tourEnabled) { Text(uiText("Open setup")) }
                        Button(onClick = replay, enabled = tourEnabled) { Text(stringResource(R.string.tour_replay)) }
                        TextButton(onClick = featureHelp) { Text(stringResource(R.string.tour_feature_help)) }
                        if (!tourEnabled) Caption(stringResource(R.string.tour_wait))
                    } }
                }
                SettingsPage.GUIDES, SettingsPage.PRIVACY -> Unit
            }
        }
    }
}
