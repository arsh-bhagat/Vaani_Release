package com.bithead.shelter.feature.vault

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.bithead.shelter.services.CachedLocation
import com.bithead.shelter.services.ContactAlertStatus
import com.bithead.shelter.ui.components.EvidenceMediaPreviewState
import com.bithead.shelter.ui.components.EvidencePlaybackState
import org.junit.Rule
import org.junit.Test

class VaultPrivacyTest {
    @get:Rule val compose = createComposeRule()

    @Test fun relockingRemovesLocationAndReceiptsFromSemantics() {
        val unlocked = mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                VaultScreen(
                    emergency = false, isSealing = false, evidence = emptyList(),
                    unlocked = unlocked.value, biometric = true, trigger = {}, unlock = {}, verify = {},
                    playback = EvidencePlaybackState(), togglePlayback = {}, stopPlayback = {},
                    seekPlayback = { _, _ -> }, mediaPreview = EvidenceMediaPreviewState(),
                    openMedia = {}, closeMedia = {}, export = {}, deleteEvidence = {},
                    blackout = {}, openCamera = {}, importMedia = {}, lock = {}, locationTracking = true,
                    cachedLocation = CachedLocation(19.0, 73.0, 10L, null),
                    smsStatuses = listOf(ContactAlertStatus("Test recipient", "123", "Private status"))
                )
            }
        }
        val coordinates = compose.onNodeWithText("19.00000°", substring = true, useUnmergedTree = true)
        coordinates.assertExists()
        compose.runOnIdle { unlocked.value = false }
        coordinates.assertDoesNotExist()
        compose.onNodeWithText("Test recipient", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Private status", useUnmergedTree = true).assertDoesNotExist()
    }
}
