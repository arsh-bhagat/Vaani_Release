package com.bithead.shelter.domain.usecases

import com.bithead.shelter.feature.emergency.AlertSummary
import com.bithead.shelter.feature.emergency.summarizeAlerts
import com.bithead.shelter.services.CachedLocation
import com.bithead.shelter.services.ContactAlertStatus
import com.bithead.shelter.services.LocationCache
import org.junit.Assert.*
import org.junit.Test

class EmergencyTest {
    private val now = 900_000L
    private val current = CachedLocation(19.0, 73.0, now, 10f)

    @Test fun unavailableRecorderStillAttemptsOneAlert() {
        val sent = mutableListOf<Long>()
        val activate = ActivateEmergency({ sent.add(it) }, { fail("Recorder unavailable") }, { now })
        assertTrue(activate(canRecord = false))
        assertEquals(listOf(now), sent)
    }

    @Test fun recorderFailureCannotCancelOrRepeatAlert() {
        val events = mutableListOf<String>()
        val activate = ActivateEmergency({ events.add("send $it") }, {
            events.add("record $it")
            error("Microphone busy")
        }, { now })
        assertThrows(IllegalStateException::class.java) { activate(true) }
        assertEquals(listOf("send $now", "record $now"), events)
    }

    @Test fun failedDispatchStillStartsRecorder() {
        var recording: Long? = null
        val activate = ActivateEmergency({ error("No SIM") }, { recording = it }, { now })
        assertFalse(activate(true))
        assertEquals(now, recording)
    }

    @Test fun rejectsUnsafeCoordinatesWithoutSuppressingAlert() {
        val delivered = mutableListOf<CachedLocation?>()
        val send = SendEmergencyAlert({ _, fix -> delivered.add(fix) }, { now })
        send(1, false, true, current)
        send(2, true, false, current)
        send(3, true, true, current.copy(timestampMillis = now - 120_001))
        send(4, true, true, current.copy(timestampMillis = now + 1))
        send(5, true, true, current.copy(latitude = Double.NaN))
        send(6, true, true, null)
        assertEquals(List<CachedLocation?>(6) { null }, delivered)
    }

    @Test fun sharesFreshFixAtBoundary() {
        val fix = current.copy(timestampMillis = now - 120_000)
        var sent: CachedLocation? = null
        SendEmergencyAlert({ _, location -> sent = location }, { now })(1, true, true, fix)
        assertEquals(fix, sent)
    }

    @Test fun trackingStopErasesFix() {
        LocationCache.setEnabled(true)
        LocationCache.latest.value = current
        LocationCache.setEnabled(false)
        assertNull(LocationCache.latest.value)
        assertFalse(LocationCache.trackingEnabled.value)
    }

    @Test fun aggregateStatusDoesNotClaimUnconfirmedDelivery() {
        fun summary(vararg statuses: String) = summarizeAlerts(statuses.map { ContactAlertStatus("Private", "123", it) })
        assertEquals(AlertSummary.UNAVAILABLE, summary())
        assertEquals(AlertSummary.FAILED, summary("No default SMS SIM", "SMS permission missing"))
        assertEquals(AlertSummary.PARTIAL, summary("SOS: Delivered", "Send failed (1): SOS"))
        assertEquals(AlertSummary.PENDING, summary("Sending SOS", "SOS: Delivered"))
        assertEquals(AlertSummary.SENT, summary("SOS: Sent; delivery unconfirmed"))
        assertEquals(AlertSummary.DELIVERED, summary("SOS: Delivered"))
    }
}
