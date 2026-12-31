package com.bithead.shelter.data.preferences

import android.content.Context

internal class SetupProgress(context: Context, tourOffered: Boolean) {
    private val prefs = context.getSharedPreferences("vaani_setup", Context.MODE_PRIVATE)
    init {
        if (!prefs.contains("stage")) {
            val updated = runCatching {
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                info.lastUpdateTime > info.firstInstallTime
            }.getOrDefault(false)
            val existing = updated || !tourOffered || context.getSharedPreferences("shelter_prefs", Context.MODE_PRIVATE)
                .contains("gesture_wake_mode") || TrustedContacts.load(context).isNotEmpty()
            prefs.edit().putInt("stage", if (existing) DONE else 0).apply()
        }
    }

    var stage: Int
        get() = prefs.getInt("stage", 0).coerceIn(0, DONE)
        set(value) { prefs.edit().putInt("stage", value).apply() }

    var name: String
        get() = prefs.getString("name", "").orEmpty()
        set(value) { prefs.edit().putString("name", value.take(48)).apply() }

    companion object { const val DONE = 4 }
}
