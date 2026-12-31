package com.bithead.shelter.services

/** Per-recipient state. Only an explicit delivery report can confirm receipt. */
internal enum class SmsOutcome(val text: String, val failed: Boolean = false) {
    SENDING("Sending SOS"),
    UNKNOWN("Send unconfirmed"),
    SENT("Sent • delivery unconfirmed"),
    DELIVERED("Delivered"),
    NOT_DELIVERED("Delivery failed", true),
    DENIED("SMS permission missing", true),
    NO_SIM("No default SMS SIM", true),
    RADIO_OFF("Mobile radio off", true),
    NO_SERVICE("No mobile service", true),
    FAILED("Send failed", true);

    fun advance(event: SmsOutcome): SmsOutcome = when {
        this == DELIVERED || this == NOT_DELIVERED -> this
        event == DELIVERED || event == NOT_DELIVERED -> event
        this == SENT || failed -> this
        event == SENDING -> this
        else -> event
    }

    companion object {
        fun fromText(text: String): SmsOutcome = entries.firstOrNull { it.text == text } ?: when {
            text == "SOS: Delivered" -> DELIVERED
            text.startsWith("SOS: Sent") -> SENT
            text.startsWith("Send failed") -> FAILED
            else -> UNKNOWN
        }

        // 3GPP TS 23.040 TP-Status. Forwarding and intermediate reports are not proof of receipt.
        fun fromReport(status: Int): SmsOutcome? = when (status) {
            0 -> DELIVERED
            in 0x40..0x7f -> NOT_DELIVERED
            in 1..0x3f -> SENT
            else -> null
        }
    }
}

internal val ContactAlertStatus.outcome: SmsOutcome get() = SmsOutcome.fromText(status)
