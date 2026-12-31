package com.bithead.shelter.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmsOutcomeTest {
    @Test fun onlyConfirmedReceiptMeansDelivered() {
        assertEquals(SmsOutcome.DELIVERED, SmsOutcome.fromReport(0))
        for (status in listOf(1, 2, 0x20, 0x3f)) {
            assertEquals(SmsOutcome.SENT, SmsOutcome.fromReport(status))
        }
        for (status in listOf(0x40, 0x60, 0x7f)) {
            assertEquals(SmsOutcome.NOT_DELIVERED, SmsOutcome.fromReport(status))
        }
        assertNull(SmsOutcome.fromReport(0x80))
        assertNull(SmsOutcome.fromReport(-1))
    }

    @Test fun lateSendCallbacksCannotUndoFinalReports() {
        for (final in listOf(SmsOutcome.DELIVERED, SmsOutcome.NOT_DELIVERED)) {
            assertEquals(final, final.advance(SmsOutcome.SENT))
            assertEquals(final, final.advance(SmsOutcome.FAILED))
        }
    }

    @Test fun timeoutAllowsLateSendAndReceipt() {
        val sent = SmsOutcome.UNKNOWN.advance(SmsOutcome.SENT)
        assertEquals(SmsOutcome.SENT, sent)
        assertEquals(SmsOutcome.DELIVERED, sent.advance(SmsOutcome.DELIVERED))
        assertEquals(SmsOutcome.NOT_DELIVERED, SmsOutcome.UNKNOWN.advance(SmsOutcome.NOT_DELIVERED))
    }
}
