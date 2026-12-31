package com.bithead.shelter.feature.emergency

import com.bithead.shelter.services.ContactAlertStatus
import com.bithead.shelter.services.SmsOutcome
import com.bithead.shelter.services.outcome

/** Only aggregate delivery state may appear outside the authenticated vault. */
internal enum class AlertSummary(val message: String) {
    UNAVAILABLE("SMS unavailable"),
    FAILED("SMS failed"),
    PARTIAL("Some SOS messages failed"),
    PENDING("Sending SOS"),
    UNKNOWN("Send unconfirmed"),
    SENT("Sent • delivery unconfirmed"),
    DELIVERED("SMS delivered")
}

internal fun summarizeAlerts(statuses: List<ContactAlertStatus>): AlertSummary {
    if (statuses.isEmpty()) return AlertSummary.UNAVAILABLE
    val states = statuses.map { it.outcome }
    return when {
        states.all { it.failed } -> AlertSummary.FAILED
        states.any { it.failed } -> AlertSummary.PARTIAL
        SmsOutcome.SENDING in states -> AlertSummary.PENDING
        SmsOutcome.UNKNOWN in states -> AlertSummary.UNKNOWN
        states.all { it == SmsOutcome.DELIVERED } -> AlertSummary.DELIVERED
        else -> AlertSummary.SENT
    }
}
