package com.bithead.shelter.domain.usecases

import com.bithead.shelter.services.CachedLocation

internal class SendEmergencyAlert(
    private val dispatch: (Long, CachedLocation?) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis
) {
    operator fun invoke(id: Long, enabled: Boolean, permitted: Boolean, fix: CachedLocation?) {
        val allowed = fix?.takeIf {
            enabled && permitted && it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0 &&
                it.timestampMillis > 0 && clock() - it.timestampMillis in 0L..120_000L
        }
        dispatch(id, allowed)
    }
}
