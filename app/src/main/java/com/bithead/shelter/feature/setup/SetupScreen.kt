package com.bithead.shelter.feature.setup

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import com.bithead.shelter.services.EmergencySms
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bithead.shelter.R
import com.bithead.shelter.core.permissions.FeatureAccess
import com.bithead.shelter.data.preferences.SetupProgress
import com.bithead.shelter.feature.settings.PrivacyPolicy
import com.bithead.shelter.ui.components.*
import com.bithead.shelter.ui.localization.*
import com.bithead.shelter.ui.screens.*
import com.bithead.shelter.ui.theme.*

private val options = listOf(
    FeatureAccess.AUDIO to "Microphone", FeatureAccess.SETUP_LOCATION to "Location",
    FeatureAccess.SMS to "Emergency SMS", FeatureAccess.NOTIFY to "Notifications",
    FeatureAccess.CAMERA to "Camera"
).filter { it.first.supported }

@Composable
private fun WelcomeLanguages() {
    val current = LocalUiLanguage.current
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.fillMaxWidth().selectableGroup().padding(4.dp).height(IntrinsicSize.Min)) {
            UiLanguage.choices.forEach { (code, label) ->
                val selected = code == current
                Surface(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) GoldPrimary else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (selected) CanvasDark else MaterialTheme.colorScheme.onSurfaceVariant
                ) {
                    Box(Modifier.selectable(selected, role = Role.RadioButton, onClick = { UiLanguage.select(code) })
                        .heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center) {
                        Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SetupScreen(
    activity: Activity, progress: SetupProgress, snackbar: SnackbarHostState,
    request: (FeatureAccess) -> Unit, unlocked: Boolean, unlock: () -> Unit,
    contacts: Int, pickContact: () -> Unit, add: (String, String) -> Unit, edit: () -> Unit, practice: () -> Unit,
    customPhrase: Boolean, motion: Boolean, changeMotion: (Boolean) -> Unit, smsOnly: Boolean,
    finish: (Boolean) -> Unit
) {
    var stage by remember { mutableIntStateOf(progress.stage.coerceAtMost(3)) }
    var name by remember { mutableStateOf(progress.name) }
    var legal by remember { mutableStateOf("") }
    var entered by remember { mutableStateOf(false) }
    val fade by animateFloatAsState(if (entered) 1f else 0f, label = "Welcome")
    LaunchedEffect(Unit) { entered = true }
    fun go(step: Int) {
        progress.stage = step
        stage = step
    }
    fun grants() = options.filter { (access, _) ->
        access.permissions.any { activity.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }.map { it.first }.toSet()
    var allowed by remember { mutableStateOf(grants()) }
    LifecycleResumeEffect(stage) {
        allowed = grants()
        onPauseOrDispose { }
    }
    val back: () -> Unit = {
        if (legal.isNotEmpty()) legal = ""
        else if (stage > 0) go(stage - 1)
        else finish(false)
    }
    BackHandler { back() }
    Scaffold(containerColor = CanvasDark, snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (stage > 0 || legal.isNotEmpty()) TextButton(onClick = back) { Text(stringResource(R.string.tour_back)) }
                else TextButton(onClick = { go(1) }) { Text(uiText("Skip")) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { finish(false) }) { Text(uiText("Open SOS"), color = CrimsonText) }
            }
        }
    ) { inset ->
        Column(Modifier.padding(inset).fillMaxSize().imePadding()) {
            if (legal.isNotEmpty()) {
                Text(uiText(legal), Modifier.padding(18.dp), style = MaterialTheme.typography.headlineMedium)
                if (legal == "Privacy policy") PrivacyPolicy()
                else Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp)) {
                    Text(uiText("VAANI attempts alerts to your contacts. Delivery and recording can fail. Contact emergency services directly if needed."))
                    Spacer(Modifier.height(16.dp))
                    Text(uiText("Get consent before adding contacts or recording. Follow local laws. SMS charges may apply."))
                }
                return@Column
            }
            Row(Modifier.padding(horizontal = 22.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(4) { Box(Modifier.weight(1f).height(3.dp).background(if (it <= stage) GoldPrimary else BorderMedium)) }
            }
            key(stage) {
                Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (stage == 0) {
                        WelcomeLanguages()
                        Column(Modifier.fillMaxWidth().alpha(fade),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            VaaniMark(112.dp)
                            Text("VAANI", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                            Text(uiText("Your safety, within reach."), textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.bodyMedium, color = ShelterTextDim)
                        }
                        Profile(activity, name, { name = it; progress.name = it }) { go(1) }
                        Row {
                            listOf("Privacy policy", "Terms of use").forEach { label ->
                                TextButton(onClick = { legal = label }, modifier = Modifier.weight(1f)) { Text(uiText(label)) }
                            }
                        }
                    } else {
                        val title = when (stage) {
                            1 -> "Choose permissions"
                            2 -> "Set up protection"
                            else -> "Setup summary"
                        }
                        Text(uiText(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                        when (stage) {
                            1 -> {
                                Caption("Each permission is optional. You can change it later in Settings.")
                                options.forEach { (access, label) ->
                                    Panel {
                                        Text(uiText(label), style = MaterialTheme.typography.titleMedium)
                                        Caption(access.explanation)
                                        if (access in allowed) Text(uiText("Allowed"), color = ShelterBlueSoft)
                                        else OutlinedButton(onClick = { request(access) }) { Text(uiText("Allow")) }
                                    }
                                }
                                TextButton(onClick = {
                                    activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:" + activity.packageName)))
                                }) { Text(uiText("Android app settings")) }
                            }
                            2 -> {
                                Panel {
                                    SectionLabel("Trusted contacts")
                                    Caption("Contacts: $contacts")
                                    if (unlocked) {
                                        OutlinedButton(onClick = pickContact, modifier = Modifier.fillMaxWidth()) {
                                            Text(uiText("Pick contact"))
                                        }
                                        var who by remember { mutableStateOf("") }
                                        var phone by remember { mutableStateOf("") }
                                        OutlinedTextField(who, { who = it }, Modifier.fillMaxWidth(), label = { Text(uiText("Name")) }, singleLine = true)
                                        OutlinedTextField(phone, { phone = it }, Modifier.fillMaxWidth(), label = { Text(uiText("Phone number")) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                                        Button(onClick = { add(who, phone); who = ""; phone = "" },
                                            modifier = Modifier.fillMaxWidth(), enabled = phone.count(Char::isDigit) in 7..15) { Text(uiText("Add")) }
                                    } else Button(onClick = unlock, modifier = Modifier.fillMaxWidth()) { Text(uiText("Unlock vault")) }
                                }
                                Panel {
                                    SectionLabel("Safeword")
                                    if (unlocked) {
                                        OutlinedButton(onClick = edit) { Text(uiText("Edit safeword")) }
                                        OutlinedButton(onClick = practice, enabled = !smsOnly && FeatureAccess.AUDIO in allowed) {
                                            Text(uiText("Practice safeword"))
                                        }
                                        if (smsOnly) Caption("Practice requires more than 10% battery.")
                                        else if (FeatureAccess.AUDIO !in allowed) Caption("Microphone permission denied")
                                    } else Caption("Unlock to view, practice or change your safeword")
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(uiText("Motion confirmation"), Modifier.weight(1f))
                                        BrutalSwitch(motion, changeMotion, label = "Motion confirmation")
                                    }
                                    Caption("Motion checks for your safeword for up to 15 seconds above 10% battery.")
                                    Caption("At 20% or in Battery Saver, voice checks last 8 seconds and recordings last 2 minutes. At 10% or below, new alerts use SMS only.")
                                    Caption("Enable screen-off protection separately in Settings.")
                                }
                            }
                            else -> {
                                val sim = EmergencySms.hasDefaultSim()
                                Panel {
                                    SectionLabel("Safeword")
                                    Text(uiText(if (customPhrase) "Set • Hidden" else "Default phrase"))
                                    SectionLabel("Emergency SMS")
                                    Text(uiText(when {
                                        contacts == 0 -> "No trusted contacts"
                                        FeatureAccess.SMS !in allowed -> "SMS permission missing"
                                        !sim -> "No default SMS SIM"
                                        else -> "Contacts: $contacts"
                                    }))
                                    Caption("Delivery depends on your SIM and signal.")
                                    SectionLabel("Motion confirmation")
                                    Text(uiText(when {
                                        !motion -> "Off"
                                        smsOnly -> "Low battery • SMS only"
                                        FeatureAccess.AUDIO !in allowed -> "Microphone permission denied"
                                        else -> "Enabled"
                                    }))
                                    SectionLabel("Feature access")
                                    options.forEach { (access, label) ->
                                        Text(uiText(label) + " · " + uiText(if (access in allowed) "Allowed" else "Permission needed"))
                                    }
                                    Caption("Enable screen-off protection separately in Settings.")
                                }
                            }
                        }
                        Button(onClick = { if (stage == 3) finish(true) else go(stage + 1) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                            Text(stringResource(if (stage == 3) R.string.tour_finish else R.string.tour_next))
                        }
                        if (stage < 3) TextButton(onClick = { go(stage + 1) }) { Text(uiText("Skip")) }
                    }
                }
            }
        }
    }
}
