package com.bithead.shelter.feature.emergency

import com.bithead.shelter.services.ContactAlertStatus

/** Only aggregate delivery state may appear outside the authenticated vault. */
internal enum class AlertSummary(val message: String) {
    UNAVAILABLE("SOS unavailable"),
    FAILED("SOS failed"),
    PARTIAL("Some SOS messages failed"),
    PENDING("Sending SOS"),
    SENT("SOS sent"),
    DELIVERED("SOS delivered")
}

internal fun summarizeAlerts(statuses: List<ContactAlertStatus>): AlertSummary {
    if (statuses.isEmpty()) return AlertSummary.UNAVAILABLE
    val states = statuses.map { it.status }
    val failures = states.count { it.startsWith("Send failed") || it == "SMS permission missing" || it == "No default SMS SIM" }
    return when {
        failures == states.size -> AlertSummary.FAILED
        failures > 0 -> AlertSummary.PARTIAL
        states.all { it == "SOS: Delivered" } -> AlertSummary.DELIVERED
        states.all { it.startsWith("SOS: Sent") || it == "SOS: Delivered" } -> AlertSummary.SENT
        else -> AlertSummary.PENDING
    }
}
