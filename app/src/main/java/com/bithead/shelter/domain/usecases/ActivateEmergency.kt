package com.bithead.shelter.domain.usecases

/** Each accepted activation has one alert attempt, independent of capture availability. */
internal class ActivateEmergency(
    private val sendAlert: (Long) -> Unit,
    private val startRecording: (Long) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis
) {
    operator fun invoke(canRecord: Boolean): Boolean {
        val incident = clock()
        val submitted = try {
            sendAlert(incident)
            true
        } catch (_: Exception) {
            false
        }
        if (canRecord) startRecording(incident)
        return submitted
    }
}
