package com.bithead.shelter.domain.usecases

import com.bithead.shelter.domain.usecases.CriticalGestureGate.Result.*
import org.junit.Assert.*
import org.junit.Test

class PowerPolicyTest {
    @Test fun batteryBoundaries() {
        for (level in 0..100) {
            val expected = when (level) {
                in 0..5 -> PowerPolicy.SURVIVAL
                in 6..10 -> PowerPolicy.CRITICAL
                in 11..20 -> PowerPolicy.SAVING
                else -> PowerPolicy.NORMAL
            }
            assertEquals(expected, PowerPolicy.select(level, false))
            assertEquals(if (level > 20) PowerPolicy.SAVING else expected, PowerPolicy.select(level, true))
        }
    }

    @Test fun unknownCapacityDoesNotEnableDirectSms() {
        for (level in listOf(-1, Int.MIN_VALUE, 101)) {
            assertEquals(PowerPolicy.NORMAL, PowerPolicy.select(level, false))
            assertEquals(PowerPolicy.SAVING, PowerPolicy.select(level, true))
        }
    }

    @Test fun savingLimits() {
        assertEquals(8, PowerPolicy.SAVING.listeningSeconds)
        assertEquals(120, PowerPolicy.SAVING.recordingSeconds)
        assertEquals(300, PowerPolicy.NORMAL.recordingSeconds)
        assertEquals(60_000L, PowerPolicy.SAVING.locationIntervalMs)
    }

    @Test fun criticalSosSkipsAudio() {
        for (mode in listOf(PowerPolicy.CRITICAL, PowerPolicy.SURVIVAL)) {
            var alerts = 0
            val activate = ActivateEmergency({ alerts++ }, { fail("Recorder started") })
            assertTrue(activate(!mode.smsOnly))
            assertEquals(1, alerts)
            assertEquals(0, mode.listeningSeconds)
            assertFalse(mode.motionAllowed(false, false))
        }
    }

    @Test fun fivePercentPause() {
        assertTrue(PowerPolicy.CRITICAL.motionAllowed(true, true))
        assertFalse(PowerPolicy.SURVIVAL.motionAllowed(true, true))
        assertTrue(PowerPolicy.SURVIVAL.motionAllowed(true, false))
    }

    @Test fun twoMotionsAndCooldown() {
        val gate = CriticalGestureGate()
        assertEquals(WAIT, gate.candidate(0, true))
        assertEquals(IGNORE, gate.candidate(4999, true))
        assertEquals(SEND, gate.candidate(5000, true))
        gate.reset()
        assertEquals(IGNORE, gate.candidate(64999, true))
        assertEquals(WAIT, gate.candidate(65000, true))
        assertEquals(SEND, gate.candidate(80000, true))
    }

    @Test fun timeoutPauseAndOptOutDiscardPendingGesture() {
        val gate = CriticalGestureGate()
        assertEquals(WAIT, gate.candidate(0, true))
        assertEquals(WAIT, gate.candidate(15001, true))
        gate.reset()
        assertEquals(WAIT, gate.candidate(21000, true))
        assertEquals(IGNORE, gate.candidate(27000, false))
        assertEquals(WAIT, gate.candidate(33000, true))
    }
}
