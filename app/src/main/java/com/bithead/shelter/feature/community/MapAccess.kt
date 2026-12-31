package com.bithead.shelter.feature.community

import android.Manifest
import android.content.*
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bithead.shelter.ui.localization.uiText
import com.bithead.shelter.ui.theme.*

internal data class MapAccess(val granted: Boolean, val precise: Boolean, val enabled: Boolean)

@Composable
internal fun rememberMapAccess(): MapAccess {
    val context = LocalContext.current
    fun read(): MapAccess {
        fun allowed(permission: String) = ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED
        val fine = allowed(Manifest.permission.ACCESS_FINE_LOCATION)
        val service = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return MapAccess(fine || allowed(Manifest.permission.ACCESS_COARSE_LOCATION), fine,
            LocationManagerCompat.isLocationEnabled(service))
    }
    var state by remember(context) { mutableStateOf(read()) }
    LifecycleResumeEffect(context) {
        state = read()
        val changes = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { state = read() }
        }
        ContextCompat.registerReceiver(context, changes, IntentFilter(LocationManager.MODE_CHANGED_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        onPauseOrDispose { context.unregisterReceiver(changes) }
    }
    return state
}

@Composable
internal fun MapStatus(access: MapAccess, busy: Boolean, failed: Boolean, refresh: () -> Unit) {
    val context = LocalContext.current
    fun settings(intent: Intent) {
        try { context.startActivity(intent) }
        catch (_: ActivityNotFoundException) { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }
    val (status, color, action) = when {
        !access.granted -> Triple("Location permission not granted", CrimsonText, "Grant now")
        !access.enabled -> Triple("Device location is off", CrimsonText, "Turn on")
        busy -> Triple("Finding location…", GoldPrimary, "")
        failed -> Triple("Location unavailable", CrimsonText, "Retry")
        !access.precise -> Triple("Approximate location only", GoldPrimary, "Improve accuracy")
        else -> Triple("Location access on", ShelterBlueSoft, "")
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(uiText(status), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            color = color, style = MaterialTheme.typography.bodyMedium)
        if (action.isNotEmpty()) TextButton(onClick = {
            when {
                !access.granted || failed && access.enabled -> refresh()
                !access.enabled -> settings(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                else -> settings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)))
            }
        }) { Text(uiText(action)) }
    }
}
