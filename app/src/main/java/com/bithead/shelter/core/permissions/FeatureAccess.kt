package com.bithead.shelter.core.permissions

import android.Manifest
import android.os.Build
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import com.bithead.shelter.ui.localization.uiText

internal enum class FeatureAccess(val code: Int, val explanation: String, vararg val permissions: String) {
    AUDIO(101, "VAANI uses the microphone for voice triggers, practice and SOS audio. SOS audio can continue while locked and is encrypted on this device. SMS can work without it.", Manifest.permission.RECORD_AUDIO),
    SMS(102, "Each manual or automatic SOS attempts one SMS to each trusted contact. It may include a recent location if sharing is on. Carrier charges may apply. No emergency service is contacted.", Manifest.permission.SEND_SMS),
    TRACK(103, "VAANI collects location while SOS sharing is on, even when the screen is off or another app is open. A recent fix can be sent to trusted contacts and saved with evidence. Turn off sharing in Settings to stop.", Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
    MAP(104, "Show your location on the map once. Map tiles are requested from OpenStreetMap and may reveal the area viewed. This does not start SOS sharing.", Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
    SETUP_LOCATION(106, "Allow positioning for maps and optional SOS location sharing. Sharing stays off until you start it separately.", Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
    CAMERA(107, "Use the camera only when you choose to capture a photo or silent video for the vault.", Manifest.permission.CAMERA),
    NOTIFY(105, "Show ongoing recording, motion and location notifications with controls to stop protection. These can identify VAANI on your lock screen.", Manifest.permission.POST_NOTIFICATIONS);

    val supported get() = this != NOTIFY || Build.VERSION.SDK_INT >= 33
}

@Composable
internal fun AccessDisclosure(access: FeatureAccess, dismiss: () -> Unit, proceed: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(uiText("Feature access")) },
        text = { Text(uiText(access.explanation)) },
        confirmButton = { TextButton(onClick = proceed) { Text(uiText("Continue")) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(uiText("Cancel")) } }
    )
}
