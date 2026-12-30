package com.bithead.shelter.services

import org.junit.Assert.*
import org.junit.Test

class RecorderSessionTest {
    @Test fun pauseThenTimeoutAndDestroyFinalizeOnlyOnce() {
        val events = mutableListOf<String>()
        val session = RecorderSession<Any>({ events.add("stop") }, { events.add("release") })
        val old = Any()
        session.start(old) {}
        assertTrue(session.finish())
        assertFalse(session.finish())
        assertFalse(session.finish())
        assertEquals(listOf("stop", "release"), events)
        session.start(Any()) {}
        assertFalse(session.owns(old))
    }

    @Test fun preparationFailureReleasesWithoutStopping() {
        var released = false
        val session = RecorderSession<Any>({ fail() }, { released = true })
        assertThrows(IllegalStateException::class.java) { session.start(Any()) { error("microphone busy") } }
        assertTrue(released)
        assertFalse(session.finish())
    }

    @Test fun failedStopReleasesAndReportsIncompleteCapture() {
        var releases = 0
        val session = RecorderSession<Any>({ error("too short") }, { releases++ })
        session.start(Any()) {}
        assertFalse(session.finish())
        assertFalse(session.finish())
        assertEquals(1, releases)
    }
}
