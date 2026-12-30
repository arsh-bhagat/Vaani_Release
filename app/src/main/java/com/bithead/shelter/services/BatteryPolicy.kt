package com.bithead.shelter.services

import android.content.Context
import android.os.BatteryManager
import android.os.PowerManager
import com.bithead.shelter.domain.usecases.PowerPolicy

internal fun Context.readPowerPolicy(): PowerPolicy {
    val percent = runCatching {
        getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }.getOrDefault(-1)
    val saver = runCatching { getSystemService(PowerManager::class.java).isPowerSaveMode }.getOrDefault(false)
    return PowerPolicy.select(percent, saver)
}
