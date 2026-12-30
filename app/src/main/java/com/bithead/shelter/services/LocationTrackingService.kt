package com.bithead.shelter.services

import com.bithead.shelter.ui.localization.UiLanguage
import com.bithead.shelter.ui.localization.tr

import android.Manifest
import com.bithead.shelter.domain.usecases.PowerPolicy
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.os.PowerManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.bithead.shelter.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow

data class CachedLocation(
    val latitude: Double,
    val longitude: Double,
    val timestampMillis: Long,
    val accuracyMeters: Float?
)

object LocationCache {
    private const val PREFS = "vaani_location_protection"
    val latest = MutableStateFlow<CachedLocation?>(null)
    val trackingEnabled = MutableStateFlow(false)

    // Only the active tracking session may supply a fix. Never restore map or old session data.
    fun clearLegacyStorage(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun setEnabled(enabled: Boolean) {
        latest.value = null
        trackingEnabled.value = enabled
    }

    fun save(location: Location) {
        if (!trackingEnabled.value || location.time <= 0L) return
        if (location.latitude !in -90.0..90.0 || location.longitude !in -180.0..180.0) return
        if ((latest.value?.timestampMillis ?: 0L) > location.time) return
        latest.value = CachedLocation(location.latitude, location.longitude, location.time,
            location.accuracy.takeIf { location.hasAccuracy() && it > 0f })
    }
}

class LocationTrackingService : Service(), LocationListener {
    companion object {
        const val ACTION_START = "com.bithead.shelter.LOCATION_START"
        const val ACTION_STOP = "com.bithead.shelter.LOCATION_STOP"
        private const val CHANNEL = "vaani_location_protection"
        private const val NOTIFICATION_ID = 701
    }

    private lateinit var manager: LocationManager

    private var subscribed: PowerPolicy? = null
    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (subscribed != null && readPowerPolicy() != subscribed) subscribe()
        }
    }

    override fun onCreate() {
        super.onCreate()
        UiLanguage.initialize(applicationContext)
        manager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        ContextCompat.registerReceiver(this, changes, IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            LocationCache.setEnabled(false)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!LocationCache.trackingEnabled.value || !hasLocationPermission()) {
            stopSelf()
            return START_NOT_STICKY
        }
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(
            CHANNEL, tr("Location protection"), NotificationManager.IMPORTANCE_LOW
        ))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1,
            Intent(this, LocationTrackingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(tr("Location protection active"))
            .setContentText(tr("Share location in SOS"))
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, tr("Stop"), stop)
            .build()
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification,
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0)
            subscribe()
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun subscribe() {
        val policy = readPowerPolicy()
        subscribed = policy
        runCatching { manager.removeUpdates(this) }
        if (!hasLocationPermission()) {
            stopSelf()
            return
        }
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val providers = buildList {
            add(LocationManager.NETWORK_PROVIDER)
            if (fine && !policy.smsOnly) add(LocationManager.GPS_PROVIDER)
        }
        providers.forEach { provider ->
            if (runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)) {
                runCatching { manager.requestLocationUpdates(provider, policy.locationIntervalMs, 0f, this, mainLooper) }
            }
        }
    }

    override fun onLocationChanged(location: Location) = LocationCache.save(location)

    override fun onDestroy() {
        unregisterReceiver(changes)
        runCatching { manager.removeUpdates(this) }
        LocationCache.setEnabled(false)
        super.onDestroy()
    }
}
