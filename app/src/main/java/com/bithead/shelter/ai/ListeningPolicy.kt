package com.bithead.shelter.ai

/** Automatic recognition is limited to a motion-initiated window. */
object ListeningPolicy {
    fun mayListen(motionEnabled: Boolean, windowPending: Boolean) = motionEnabled && windowPending

    fun mayMatch(motionEnabled: Boolean, windowPending: Boolean, windowOpening: Boolean,
        deadlineMs: Long, nowMs: Long) =
        mayListen(motionEnabled, windowPending) && !windowOpening && deadlineMs > nowMs

    fun mayActivate(motionEnabled: Boolean, confirmedInWindow: Boolean) =
        motionEnabled && confirmedInWindow
}
