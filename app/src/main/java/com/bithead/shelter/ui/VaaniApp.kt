package com.bithead.shelter.ui

import com.bithead.shelter.data.repositories.InterruptedItem
import com.bithead.shelter.ui.localization.uiText
import com.bithead.shelter.ui.localization.tr

import androidx.compose.material3.Text
import android.media.RingtoneManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.bithead.shelter.ui.walkthrough.*
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bithead.shelter.R
import com.bithead.shelter.data.database.Evidence
import com.bithead.shelter.data.preferences.TrustedContact
import com.bithead.shelter.services.CachedLocation
import com.bithead.shelter.services.ContactAlertStatus
import com.bithead.shelter.ui.components.*
import com.bithead.shelter.ui.components.EvidencePlaybackState
import com.bithead.shelter.ui.components.EvidenceMediaPreviewState
import com.bithead.shelter.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

import com.bithead.shelter.ui.screens.*
import com.bithead.shelter.feature.community.*
import com.bithead.shelter.feature.emergency.*
import com.bithead.shelter.feature.settings.*
import com.bithead.shelter.feature.support.*
import com.bithead.shelter.feature.vault.*

private val tabs = listOf("SOS", "Vault", "Map", "Support", "Settings")
private val tabIcons = listOf(Icons.Outlined.Dashboard, Icons.Outlined.FolderSpecial, Icons.Outlined.NearMe, Icons.AutoMirrored.Outlined.HelpOutline, Icons.Outlined.Tune)
@Composable
fun VaaniApp(
    walkthroughSessionId: String = "preview",
    walkthroughPending: Boolean, walkthroughEligible: Boolean,
    onWalkthroughActive: (Boolean) -> Unit, onWalkthroughHandled: (Boolean) -> Unit,
    isEmergency: Boolean, isSealing: Boolean, safeword: String,
    evidence: List<Evidence>, vaultUnlocked: Boolean,
    mapLat: Double?, mapLng: Double?, mapAccuracyMeters: Float?, mapLocationTimestamp: Long?,
    biometricAvailable: Boolean, snackbarHostState: SnackbarHostState,
    onTrigger: () -> Unit, onEditSafeword: () -> Unit,
    playbackState: EvidencePlaybackState, onPlaybackToggle: (Evidence) -> Unit,
    onPlaybackStop: () -> Unit, onPlaybackSeek: (Evidence, Long) -> Unit,
    mediaPreviewState: EvidenceMediaPreviewState, onOpenMedia: (Evidence) -> Unit,
    onCloseMedia: () -> Unit,
    onExport: (Evidence) -> Unit, onDeleteEvidence: (Evidence) -> Unit,
    onVerifyChain: () -> Unit, onUnlockVault: () -> Unit,
    listeningActive: Boolean,
    gestureWakeMode: Boolean, gestureWindowOpening: Boolean, gestureWindowSecondsRemaining: Int,
    onGestureWakeModeChange: (Boolean) -> Unit, onLockVault: () -> Unit, onVaultHidden: () -> Unit,
    onQuickExit: () -> Unit = {}, onAudioAccess: () -> Unit = {}, onNotificationAccess: () -> Unit = {},
    onRefreshMapLocation: () -> Unit,
    trustedContacts: List<TrustedContact>, smsStatuses: List<ContactAlertStatus>,
    locationTracking: Boolean, cachedLocation: CachedLocation?,
    onAddContact: (String, String) -> Unit, onRemoveContact: (String) -> Unit,
    onPickContact: () -> Unit, onLocationTrackingChange: (Boolean) -> Unit,
    onRequestSmsPermission: () -> Unit, onImportMedia: () -> Unit,
    pendingEvidenceDir: java.io.File, activeIncidentId: String?, onMediaCaptured: (java.io.File) -> Unit,
    power: com.bithead.shelter.domain.usecases.PowerPolicy = com.bithead.shelter.domain.usecases.PowerPolicy.NORMAL,
    criticalGestures: Boolean = false, pauseAtFive: Boolean = true,
    onBatteryOptions: (Boolean, Boolean) -> Unit = { _, _ -> },
    recordingSeconds: Int = 300, recordingStarted: Boolean = true,
    interruptedItems: List<InterruptedItem> = emptyList(),
    onInterruptedAction: (InterruptedItem, Boolean) -> Unit = { _, _ -> },
    onInterruptedCapture: (java.io.File) -> Unit = {},
    mediaBusy: Boolean = false,
    replaySetup: () -> Unit = {}, setupName: String = "",
    mapBusy: Boolean = false, mapFailed: Boolean = false,
    smsBatch: String? = null, smsTime: Long = 0L,
    alertMessage: String? = null,
    speechStatus: String = "Voice support has not been checked",
    onUseSuggestedSafeword: (String) -> Unit = {},
    onRefreshSpeech: () -> Unit = {}, onDownloadSpeech: () -> Unit = {}, onPractice: () -> Unit = {}
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var blackout by remember { mutableStateOf(false) }
    var decoyDelay by rememberSaveable { mutableIntStateOf(0) }
    var decoyCall by rememberSaveable { mutableStateOf(false) }
    var showCamera by rememberSaveable { mutableStateOf(false) }
    val listStates = listOf(rememberLazyListState(), rememberLazyListState(), rememberLazyListState(), rememberLazyListState(), rememberLazyListState())
    var settingsPage by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val selectPage: (SettingsPage?) -> Unit = { page ->
        if (page != null) listStates[4].requestScrollToItem(0)
        settingsPage = page
    }
    var observedBatch by rememberSaveable { mutableStateOf(smsBatch) }
    LaunchedEffect(smsBatch, isEmergency, tab, settingsPage) {
        val newAttempt = smsBatch != null && smsBatch != observedBatch
        observedBatch = smsBatch
        if (tab == 4 && settingsPage == SettingsPage.GUIDES && (newAttempt || isEmergency)) {
            // Return to the SOS controls without overriding a deliberate blackout.
            decoyDelay = 0
            decoyCall = false
            listStates[0].requestScrollToItem(0)
            settingsPage = null
            tab = 0
        }
    }
    val tour = remember { WalkthroughScope(listStates) }
    var tourIndex by rememberSaveable(key = "tour_index_$walkthroughSessionId") { mutableIntStateOf(-2) }
    var replay by rememberSaveable(key = "tour_replay_$walkthroughSessionId") { mutableStateOf(false) }
    var originIndex by rememberSaveable(key = "tour_origin_index_$walkthroughSessionId") { mutableIntStateOf(0) }
    var originOffset by rememberSaveable(key = "tour_origin_offset_$walkthroughSessionId") { mutableIntStateOf(0) }
    var showFeatureHelp by rememberSaveable { mutableStateOf(false) }
    var targetReady by remember { mutableStateOf(false) }
    val available = walkthroughEligible && !isEmergency && !isSealing && !blackout &&
        !showCamera && !decoyCall && decoyDelay == 0 && mediaPreviewState.evidenceId == null
    val visibleTour = tourIndex >= -1 && available
    SideEffect { tour.active = tourIndex >= -1 }
    val configuration = LocalConfiguration.current
    val targetPadding = with(LocalDensity.current) { 16.dp.toPx() }
    val finishTour: (Boolean) -> Unit = { completed ->
        tourIndex = -2
        settingsPage = if (replay) SettingsPage.HELP else null
        tab = if (replay) 4 else 0
        onWalkthroughActive(false)
        onWalkthroughHandled(completed)
    }
    val startReplay = {
        if (available) {
            originIndex = listStates[4].firstVisibleItemIndex
            originOffset = listStates[4].firstVisibleItemScrollOffset
            replay = true
            onLockVault()
            onWalkthroughActive(true)
            tourIndex = -1
        }
    }
    LaunchedEffect(walkthroughPending, available) {
        if (walkthroughPending && available && tourIndex == -2) {
            replay = false
            onLockVault()
            onWalkthroughActive(true)
            tourIndex = -1
        }
    }
    LaunchedEffect(tourIndex, visibleTour, configuration) {
        targetReady = false
        if (visibleTour && tourIndex >= 0) {
            val step = walkthroughSteps[tourIndex]
            if (step.tab == 4) {
                selectPage(when (step.feature) {
                    FeatureHelp.CONTACTS -> SettingsPage.CONTACTS
                    FeatureHelp.QUICK_EXIT -> SettingsPage.EXIT
                    FeatureHelp.REPLAY -> SettingsPage.HELP
                    else -> null
                })
            }
            tab = step.tab
            // Let the newly selected tab compose and place before consulting its old list state.
            withFrameNanos { }
            withFrameNanos { }
            if (step.feature == FeatureHelp.NAVIGATION || step.feature == FeatureHelp.QUICK_EXIT) {
                targetReady = tour.targets[step.feature] != null
                return@LaunchedEffect
            }
            withTimeoutOrNull(5_000L) {
                val state = listStates[step.tab]
                snapshotFlow { state.layoutInfo.totalItemsCount }.first { it > 0 }
                // Search stable item keys rather than coupling the tour to screen item counts.
                var index = 0
                while (index < state.layoutInfo.totalItemsCount) {
                    state.scrollToItem(index)
                    withFrameNanos { }
                    withFrameNanos { }
                    val visible = snapshotFlow { state.layoutInfo.visibleItemsInfo }.first { it.isNotEmpty() }
                    val found = visible.firstOrNull { it.key == step.itemKey }
                    if (found != null) {
                        state.scrollToItem(found.index)
                        withFrameNanos { }
                        withFrameNanos { }
                        val bounds = snapshotFlow { tour.targets[step.feature] }.first { it != null }!!
                        // Align the actual control, which can be deep inside a tall contacts panel.
                        state.scrollBy(bounds.top - tour.viewport.top - targetPadding)
                        withFrameNanos { }
                        withFrameNanos { }
                        targetReady = true
                        break
                    }
                    index = maxOf(index + 1, visible.maxOf { it.index } + 1)
                }
            }
        } else if (tourIndex == -2 && replay) {
            listStates[4].scrollToItem(originIndex, originOffset)
            replay = false
        }
    }
    LaunchedEffect(isEmergency, isSealing, blackout, showCamera) {
        if (tourIndex >= -1 && (isEmergency || isSealing || blackout || showCamera)) {
            tourIndex = -2
            onWalkthroughActive(false)
        }
    }
    DisposableEffect(Unit) { onDispose { onWalkthroughActive(false) } }
    LaunchedEffect(tab, blackout, vaultUnlocked) {
        if (tab != 1 || blackout || !vaultUnlocked) onVaultHidden()
    }
    LaunchedEffect(decoyDelay) {
        if (decoyDelay > 0) {
            delay(decoyDelay * 1000L)
            decoyDelay = 0
            decoyCall = true
        }
    }
    val quickExit = { onLockVault(); tab = 0; onQuickExit() }
    BackHandler(blackout || tab != 0) {
        when {
            blackout -> blackout = false
            tab == 4 && settingsPage != null -> selectPage(null)
            else -> tab = 0
        }
    }
    if (blackout) {
        Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
            detectTapGestures(onDoubleTap = { blackout = false })
        }.semantics {
            customActions = listOf(CustomAccessibilityAction(tr("Exit blackout")) { blackout = false; true })
        }) {
            Text(uiText("Double-tap to exit blackout"), color = TextMidGray.copy(alpha = 0.3f),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp))
        }
        return
    }
    if (showCamera) {
        EvidenceCamera(
            pendingDir = pendingEvidenceDir,
            incidentId = activeIncidentId,
            onInterrupted = onInterruptedCapture,
            onPhoto = { showCamera = false; onMediaCaptured(it) },
            onVideo = { showCamera = false; onMediaCaptured(it) },
            onClose = { showCamera = false }
        )
        return
    }
    Box(Modifier.fillMaxSize()) {
    CompositionLocalProvider(LocalWalkthrough provides tour) {
    Scaffold(
        modifier = if (visibleTour) Modifier.clearAndSetSemantics { } else Modifier,
        containerColor = ShelterInk,
        snackbarHost = { SnackbarHost(snackbarHostState) { data ->
            Snackbar(action = { data.visuals.actionLabel?.let { label ->
                TextButton(onClick = { data.performAction() }) { Text(uiText(label)) }
            } }, dismissAction = { if (data.visuals.withDismissAction) {
                TextButton(onClick = { data.dismiss() }) { Text(uiText("Close")) }
            } }) { Text(uiText(data.visuals.message)) }
        } },
        topBar = {
            Column {
            Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.vaani_mark), null, Modifier.size(40.dp))
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        Text("VAANI", style = MaterialTheme.typography.titleLarge)
                        if (tab != 0) Text(uiText(listOf("", "Evidence / Vault", "Map", "Support Network", "Discreet Settings")[tab]), style = MaterialTheme.typography.labelMedium, color = ShelterBlueSoft)
                    }
                    Row(Modifier.featureTarget(FeatureHelp.QUICK_EXIT)) {
                    IconButton(onClick = { onLockVault(); blackout = true }) {
                        Icon(Icons.Outlined.VisibilityOff, uiText("Blackout display"), tint = TextMidGray)
                    }
                    IconButton(onClick = quickExit) {
                        Icon(Icons.Outlined.Lock, uiText("Lock and exit"), tint = GoldPrimary)
                    }
                    }
            }

            }
        },
        bottomBar = {
            Column(Modifier.background(SurfaceLowest).navigationBarsPadding()) {
                HorizontalDivider(color = BorderSubtle)
                Row(Modifier.fillMaxWidth().featureTarget(FeatureHelp.NAVIGATION).selectableGroup()) {
                    tabs.forEachIndexed { i, title ->
                        val active = tab == i
                        Column(Modifier.weight(1f).heightIn(min = 48.dp).selectable(selected = active, role = androidx.compose.ui.semantics.Role.Tab,
                            onClick = { settingsPage = null; tab = i }), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.fillMaxWidth().height(2.dp).background(if (active) GoldPrimaryDim else Color.Transparent))
                            Column(Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(tabIcons[i], null, tint = if (active) GoldPrimary else TextMidGray)
                                Text(uiText(title), color = if (active) GoldPrimary else TextMidGray,
                                    fontSize = 13.sp, lineHeight = 17.sp,
                                    maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize().onGloballyPositioned {
            tour.viewport = Rect(it.positionInRoot(), it.size.toSize())
        }) {
            when (tab) {
                0 -> EmergencyScreen(
                    power, criticalGestures, pauseAtFive, recordingSeconds, recordingStarted,
                    isEmergency, isSealing, mediaBusy, safeword.isNotBlank(), alertMessage,
                    listeningActive, gestureWindowOpening, gestureWindowSecondsRemaining,
                    onTrigger, { selectPage(SettingsPage.CONTACTS); tab = 4 },
                    { selectPage(null); tab = 4 }, onAudioAccess, decoyDelay,
                    { if (it == 0) decoyCall = true else decoyDelay = it },
                    trustedContacts.size, { showCamera = true }, activeIncidentId,
                    locationTracking, smsStatuses, smsTime, biometricAvailable
                )
                1 -> VaultScreen(isEmergency, isSealing, evidence, vaultUnlocked, biometricAvailable,
                    onTrigger, onUnlockVault, onVerifyChain, playbackState, onPlaybackToggle, onPlaybackStop,
                    onPlaybackSeek, mediaPreviewState, onOpenMedia, onCloseMedia, onExport, onDeleteEvidence,
                    { onLockVault(); blackout = true }, { showCamera = true }, onImportMedia,
                    onLockVault, locationTracking, cachedLocation, smsStatuses, interruptedItems, onInterruptedAction)
                2 -> CommunityScreen(mapLat, mapLng, mapAccuracyMeters, mapLocationTimestamp, mapBusy, mapFailed, onRefreshMapLocation)
                3 -> SupportScreen(quickExit)
                4 -> SettingsScreen(settingsPage, selectPage, power, criticalGestures, pauseAtFive, onBatteryOptions, safeword, gestureWakeMode, onGestureWakeModeChange, onEditSafeword, onAudioAccess, onNotificationAccess, quickExit, vaultUnlocked, onUnlockVault, trustedContacts, smsStatuses, locationTracking, cachedLocation, onAddContact, onRemoveContact, onPickContact, onLocationTrackingChange, onRequestSmsPermission, onImportMedia, { showCamera = true }, replaySetup, startReplay, { showFeatureHelp = true }, available, speechStatus, onUseSuggestedSafeword, onRefreshSpeech, onDownloadSpeech, onPractice)
            }
        }
    }
    } // CompositionLocalProvider
    if (showFeatureHelp && available) FeatureHelpDialog { showFeatureHelp = false }
    if (visibleTour) {
        WalkthroughOverlay(tourIndex, if (tourIndex >= 0) tour.targets[walkthroughSteps[tourIndex].feature] else null,
            targetReady && (tourIndex < 0 || tour.targets[walkthroughSteps[tourIndex].feature] != null), firstName = if (replay) "" else setupName, onStart = { targetReady = false; tourIndex = 0 }, onBack = { targetReady = false; tourIndex-- },
            onNext = { targetReady = false; if (tourIndex == walkthroughSteps.lastIndex) finishTour(true) else tourIndex++ },
            onSkip = { finishTour(false) })
    }
    if (decoyCall) {
        val context = LocalContext.current
        DisposableEffect(Unit) {
            val ringtone = runCatching {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                RingtoneManager.getRingtone(context, uri).also { it.play() }
            }.getOrNull()
            onDispose { ringtone?.stop() }
        }
        AlertDialog(onDismissRequest = { decoyCall = false }, icon = { Icon(Icons.Outlined.Phone, null) },
            title = { Text(uiText("Incoming call · Home")) }, text = { Text(uiText("Local decoy call. It does not place a real call or play a voice clip.")) },
            confirmButton = { TextButton(onClick = { decoyCall = false }) { Text(uiText("End call")) } })
    }
    if (vaultUnlocked && mediaPreviewState.evidenceId != null) MediaPreview(mediaPreviewState, onCloseMedia)
    } // Shared app / walkthrough coordinate root
}
