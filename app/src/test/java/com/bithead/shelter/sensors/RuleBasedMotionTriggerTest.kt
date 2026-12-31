package com.bithead.shelter.sensors

import org.junit.Assert.*
import org.junit.Test

class RuleBasedMotionTriggerTest {
    private fun frame(ms: Long, acceleration: Float = 9.81f, rotation: Float = 0f) =
        ImuFrame(ms * 1_000_000L, floatArrayOf(0f, 0f, acceleration, rotation, 0f, 0f))

    @Test fun snatchNeedsRotationAcrossTwoSamples() {
        val trigger = RuleBasedMotionTrigger()
        assertFalse(trigger.add(frame(0), true, 0))
        assertFalse(trigger.add(frame(20, 25f, 7f), true, 20))
        assertTrue(trigger.add(frame(40, 18f, 7f), true, 40))
    }

    @Test fun asynchronousSensorReplayRoutesDropDirectlyToConfirmation() {
        val trigger = RuleBasedMotionTrigger()
        val openings = mutableListOf<Long>()
        val sampler = ImuResampler({ trigger.reset() }) { frame ->
            if (trigger.add(frame, true, frame.timestampNs / 1_000_000L)) openings.add(frame.timestampNs)
        }
        // Independent sensor streams: gyro timestamps are offset by 10 ms.
        for (ms in 0L..240L step 20) {
            val acceleration = when (ms) {
                0L -> 9.81f
                in 20L..180L -> 0f
                200L -> 100f
                else -> 9.81f
            }
            sampler.add(true, ms * 1_000_000L, floatArrayOf(0f, 0f, acceleration))
            sampler.add(false, (ms + 10) * 1_000_000L, floatArrayOf(0f, 0f, 0f))
        }
        assertEquals(listOf(190_000_000L), openings)
    }

    @Test fun dropOpensWindowOnlyAfterFreefallAndImpact() {
        val trigger = RuleBasedMotionTrigger()
        for (ms in 0L..120L step 20) assertFalse(trigger.add(frame(ms, 0f), true, ms))
        assertTrue(trigger.add(frame(140, 45f), true, 140))
    }

    @Test fun mlModeReservesDropCandidatesForClassifierButKeepsSnatchRules() {
        val trigger = RuleBasedMotionTrigger()
        for (ms in 0L..120L step 20) assertFalse(trigger.add(frame(ms, 0f), true, ms, acceptDrop = false))
        assertFalse(trigger.add(frame(140, 45f), true, 140, acceptDrop = false))
        trigger.reset()
        assertFalse(trigger.add(frame(160, 12f, 7f), true, 160, acceptDrop = false))
        assertTrue(trigger.add(frame(180, 25f, 7f), true, 180, acceptDrop = false))
    }

    @Test fun cooldownSurvivesResetAndRequiresFreshMotion() {
        val trigger = RuleBasedMotionTrigger()
        trigger.add(frame(0), true, 0)
        assertFalse(trigger.add(frame(20, 25f, 7f), true, 20))
        assertTrue(trigger.add(frame(40, 18f, 7f), true, 40))
        trigger.reset()
        assertFalse(trigger.add(frame(40), true, 40))
        assertFalse(trigger.add(frame(60, 25f, 7f), true, 60))
        assertFalse(trigger.add(frame(5_040, 12f, 7f), true, 5_040))
        assertTrue(trigger.add(frame(5_060, 25f, 7f), true, 5_060))
    }

    @Test fun confirmationAndEmergencySuppressionDiscardPartialGestures() {
        val trigger = RuleBasedMotionTrigger()
        for (ms in 0L..120L step 20) trigger.add(frame(ms, 0f), true, ms)
        assertFalse(trigger.add(frame(140, 45f), false, 140))
        assertFalse(trigger.add(frame(160, 45f), true, 160))
        assertFalse(trigger.add(frame(180, 9.81f, 7f), false, 180))
    }

    @Test fun pauseOrSensorGapDiscardsFreefallHistory() {
        val trigger = RuleBasedMotionTrigger()
        for (ms in 0L..120L step 20) trigger.add(frame(ms, 0f), true, ms)
        trigger.reset()
        assertFalse(trigger.add(frame(140, 45f), true, 140))
    }

    @Test fun shortSetDownAndIsolatedRotatingImpactStayQuiet() {
        val trigger = RuleBasedMotionTrigger()
        for (ms in 0L..80L step 20) assertFalse(trigger.add(frame(ms, 1f), true, ms))
        assertFalse(trigger.add(frame(100, 45f), true, 100))
        assertFalse(trigger.add(frame(120, 24f, 8f), true, 120))
        assertFalse(trigger.add(frame(140), true, 140))
    }

    @Test fun normalMovementDoesNotOpenWindow() {
        val trigger = RuleBasedMotionTrigger()
        for (ms in 0L..5_000L step 20) assertFalse(trigger.add(frame(ms), true, ms))
        assertFalse(trigger.add(frame(5_020, 20f), true, 5_020)) // translation alone
        assertFalse(trigger.add(frame(5_040, 20f, 7f), true, 5_040)) // rotation alone
    }
}
