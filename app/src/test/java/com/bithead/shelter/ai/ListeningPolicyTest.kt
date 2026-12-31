package com.bithead.shelter.ai

import org.junit.Assert.*
import org.junit.Test

class ListeningPolicyTest {
    @Test fun motionAloneNeverOpensTheMicrophoneWithoutAWindow() {
        assertFalse(ListeningPolicy.mayListen(true, false))
        assertFalse(ListeningPolicy.mayListen(false, true))
        assertTrue(ListeningPolicy.mayListen(true, true))
    }

    @Test fun onlyReadyUnexpiredWindowsCanMatch() {
        assertFalse(ListeningPolicy.mayMatch(true, false, false, 15_000, 100))
        assertFalse(ListeningPolicy.mayMatch(true, true, true, 15_000, 100))
        assertFalse(ListeningPolicy.mayMatch(true, true, false, 15_000, 15_000))
        assertTrue(ListeningPolicy.mayMatch(true, true, false, 15_000, 14_999))
    }

    @Test fun deferredActivationRequiresMotionAndConfirmation() {
        assertFalse(ListeningPolicy.mayActivate(true, false))
        assertFalse(ListeningPolicy.mayActivate(false, true))
        assertTrue(ListeningPolicy.mayActivate(true, true))
    }
}
