package com.bithead.shelter.feature.vault

import com.bithead.shelter.data.repositories.InterruptedItem
import com.bithead.shelter.ui.screens.*

import com.bithead.shelter.ui.localization.uiText
import com.bithead.shelter.ui.localization.tr

import androidx.compose.material3.Text
import android.graphics.BitmapFactory
import android.location.Location
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import com.bithead.shelter.ui.walkthrough.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import com.bithead.shelter.ai.IncidentSummary
import com.bithead.shelter.data.database.Evidence
import com.bithead.shelter.services.CachedLocation
import com.bithead.shelter.services.ContactAlertStatus
import com.bithead.shelter.services.outcome
import com.bithead.shelter.ui.components.*
import com.bithead.shelter.ui.components.EvidencePlaybackState
import com.bithead.shelter.ui.components.EvidenceMediaPreviewState
import com.bithead.shelter.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun VaultScreen(emergency: Boolean, isSealing: Boolean, evidence: List<Evidence>, unlocked: Boolean,
    biometric: Boolean, trigger: () -> Unit, unlock: () -> Unit, verify: () -> Unit,
    playback: EvidencePlaybackState, togglePlayback: (Evidence) -> Unit, stopPlayback: () -> Unit,
    seekPlayback: (Evidence, Long) -> Unit, mediaPreview: EvidenceMediaPreviewState,
    openMedia: (Evidence) -> Unit, closeMedia: () -> Unit, export: (Evidence) -> Unit,
    deleteEvidence: (Evidence) -> Unit, blackout: () -> Unit, openCamera: () -> Unit,
    importMedia: () -> Unit, lock: () -> Unit, locationTracking: Boolean,
    cachedLocation: CachedLocation?, smsStatuses: List<ContactAlertStatus>,
    interruptedItems: List<InterruptedItem> = emptyList(),
    onInterruptedAction: (InterruptedItem, Boolean) -> Unit = { _, _ -> },
) {
    val uiLanguage = com.bithead.shelter.ui.localization.LocalUiLanguage.current
    val dateFormat = remember(uiLanguage) { SimpleDateFormat("dd MMM, HH:mm", Locale.forLanguageTag(uiLanguage)) }
    var pendingDeletion by remember(unlocked) { mutableStateOf<Evidence?>(null) }
    var discard by remember(unlocked) { mutableStateOf<InterruptedItem?>(null) }
    val incidents = remember(evidence) { evidence.groupBy { it.incidentId ?: "legacy-${it.id}" }.entries.toList() }
    val tour = LocalWalkthrough.current
    val list = tour?.lists?.get(1) ?: rememberLazyListState()
    LaunchedEffect(unlocked) {
        if (!unlocked && tour?.active != true) list.scrollToItem(0)
    }
    LazyColumn(
        state = list,
        contentPadding = PaddingValues(SafetySpacing.page),
        verticalArrangement = Arrangement.spacedBy(SafetySpacing.section)
    ) {
        item(key = "vault") {
            Column(Modifier.featureTarget(FeatureHelp.VAULT),
                verticalArrangement = Arrangement.spacedBy(SafetySpacing.gap)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(uiText("Vault"), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                    if (unlocked) {
                        TextButton(onClick = lock) {
                            Icon(Icons.Outlined.Lock, null)
                            Spacer(Modifier.width(8.dp))
                            Text(uiText("Lock vault"))
                        }
                    } else Badge("Locked")
                }
                Caption("On-device • AES-256-GCM")
            }
        }
        if (emergency) item {
            BrutalButton(trigger, Modifier.fillMaxWidth(), tone = BrutalButtonTone.Emergency) {
                Text(uiText("Stop & seal audio"))
            }
        }
        if (isSealing) item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(uiText("Sealing evidence…"))
            }
        }
        if (!unlocked) item {
            Panel {
                InfoBlock(Icons.Outlined.Fingerprint, "Your evidence is private",
                    if (biometric) "Authenticate to view sealed recordings."
                    else "Set up a device screen lock or biometrics to access the vault.")
                Action("Unlock vault", Icons.Outlined.LockOpen, unlock, enabled = biometric)
            }
        }
        if (unlocked) items(interruptedItems, key = { "pending-${it.name}" }) { entry ->
            Panel {
                InfoBlock(Icons.Outlined.Warning, "Interrupted capture",
                    if (entry.protected) "Encrypted. Recovery checks whether the media can be opened."
                    else "Unencrypted file. Free storage and retry or delete it.", warning = true)
                Caption(dateFormat.format(Date(entry.timestamp)) + " · " + entry.name.substringAfterLast('.'))
                Action("Recover file", Icons.Outlined.Restore, { onInterruptedAction(entry, false) })
                TextButton(onClick = { discard = entry }) { Text(uiText("Delete permanently"), color = CrimsonText) }
            }
        }
        if (unlocked) item {
            Panel {
                SectionLabel("SOS location")
                Caption(if (locationTracking) "Location protection on" else "Location protection off")
                if (locationTracking) {
                    if (cachedLocation != null) {
                        Text(String.format(Locale.ROOT, "%.5f°, %.5f°", cachedLocation.latitude, cachedLocation.longitude),
                            style = MaterialTheme.typography.labelLarge)
                        Caption("Last fix: ${dateFormat.format(Date(cachedLocation.timestampMillis))}")
                    } else Caption("No location fix cached yet")
                }
                HorizontalDivider(color = BorderMedium)
                SectionLabel("Latest SMS attempt")
                if (smsStatuses.isEmpty()) Caption("No SMS delivery receipts yet")
                smsStatuses.forEach { status ->
                    Column {
                        Text(status.name, style = MaterialTheme.typography.titleMedium)
                        Text(uiText(status.status), color = if (status.outcome.failed) CrimsonText else ShelterBlueSoft)
                    }
                }
            }
        }
        item(key = "media") {
            BoxWithConstraints(Modifier.fillMaxWidth().featureTarget(FeatureHelp.CAMERA)) {
                if (maxWidth < 340.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Action("Capture", Icons.Outlined.PhotoCamera, openCamera)
                        Action("Import", Icons.Outlined.FileOpen, importMedia, primary = false)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Action("Capture", Icons.Outlined.PhotoCamera, openCamera, Modifier.weight(1f))
                        Action("Import", Icons.Outlined.FileOpen, importMedia, Modifier.weight(1f), primary = false)
                    }
                }
            }
        }
        if (unlocked) {
            item { SectionLabel("ENCRYPTED EVIDENCE LOG") }
            if (evidence.isEmpty()) item {
                Panel {
                    InfoBlock(Icons.Outlined.FolderOpen, "No sealed evidence yet",
                        "Capture or import media, or stop and seal an SOS recording.")
                }
            }
            item { Action("Verify chain integrity", Icons.Outlined.VerifiedUser, verify, primary = false) }
            items(incidents, key = { it.key }) { incident ->
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(uiText("INCIDENT ${incident.key.takeLast(8)}"), style = MaterialTheme.typography.labelLarge, color = ShelterSafe)
                            Caption("${incident.value.size} sealed item${if (incident.value.size == 1) "" else "s"}")
                        }
                        Badge("Hash chained")
                    }
                    incident.value.forEach { entry ->
                        EvidenceCard(
                            index = entry.id,
                            timestamp = dateFormat.format(Date(entry.createdAt)),
                            threatLabel = entry.threatLabel,
                            lat = entry.latitude,
                            lng = entry.longitude,
                            chainHash = entry.sha256,
                            previousHash = entry.previousHash,
                            summary = IncidentSummary.describeForUi(entry, uiLanguage),
                            mediaType = entry.mediaType,
                            playback = playback,
                            onPlayPause = { togglePlayback(entry) },
                            onStop = stopPlayback,
                            onSeek = { seekPlayback(entry, it) },
                            onOpenMedia = { openMedia(entry) },
                            onExport = { export(entry) },
                            deletionPending = entry.deletedFileHash != null,
                            onDelete = { pendingDeletion = entry }
                        )
                    }
                }
            }
        }
        item {
            Caption("Sealed recordings stay on this device. Unlock to play or export a chain-of-custody record. No cloud or peer sync is connected.")
            FeatureHelpLink(FeatureHelp.VAULT)
        }
        item { Action("Blackout display", Icons.Outlined.VisibilityOff, blackout, primary = false) }
    }
    if (unlocked) discard?.let { entry ->
        RemovalDialog(
            "Delete interrupted capture permanently?",
            uiText("This removes the pending file. You will no longer be able to recover it."),
            "Delete permanently",
            dismiss = { discard = null },
            confirm = { discard = null; onInterruptedAction(entry, true) }
        )
    }
    if (unlocked) pendingDeletion?.let { entry ->
        RemovalDialog(
            if (entry.deletedFileHash == null) "Delete evidence?" else "Retry deletion?",
            uiText("The media file will be permanently deleted. The local record keeps hashes, timestamps, file details and any saved location."),
            "Delete permanently",
            dismiss = { pendingDeletion = null },
            confirm = { pendingDeletion = null; deleteEvidence(entry) }
        )
    }
}

@Composable
internal fun MediaPreview(state: EvidenceMediaPreviewState, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = ShelterSurface,
            shape = RoundedCornerShape(4.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Heading(if (state.mediaType.equals("VIDEO", true)) "Video evidence" else "Image evidence")
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, uiText("Close preview")) }
                }
                when {
                    state.isPreparing -> Box(Modifier.fillMaxWidth().height(320.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    state.filePath == null -> Caption("Preview unavailable")
                    state.mediaType.equals("VIDEO", true) -> AndroidView(
                        factory = { context ->
                            VideoView(context).apply {
                                val controller = MediaController(context)
                                controller.setAnchorView(this)
                                setMediaController(controller)
                                setVideoPath(state.filePath)
                                setOnPreparedListener { start() }
                            }
                        },
                        update = { view -> if (!view.isPlaying) view.start() },
                        modifier = Modifier.fillMaxWidth().height(420.dp)
                    )
                    else -> {
                        val bitmap = remember(state.filePath) { BitmapFactory.decodeFile(state.filePath)?.asImageBitmap() }
                        if (bitmap == null) Caption("This image could not be decoded") else Image(
                            bitmap = bitmap,
                            contentDescription = tr("Decrypted evidence image"),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp)
                        )
                    }
                }
                Caption("Temporary decrypted preview • removed when this window closes")
            }
        }
    }
}
