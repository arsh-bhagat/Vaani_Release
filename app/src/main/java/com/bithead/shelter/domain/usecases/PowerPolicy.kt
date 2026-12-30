package com.bithead.shelter.domain.usecases

enum class PowerPolicy(val listeningSeconds: Int, val recordingSeconds: Int) {
    NORMAL(15, 300), SAVING(8, 120), CRITICAL(0, 0), SURVIVAL(0, 0);

    val smsOnly get() = recordingSeconds == 0

    fun motionAllowed(optedIn: Boolean, pauseAtFive: Boolean): Boolean =
        !smsOnly || (optedIn && (this != SURVIVAL || !pauseAtFive))

    val locationIntervalMs get() = when (this) {
        NORMAL -> 30_000L
        SAVING -> 60_000L
        CRITICAL, SURVIVAL -> 110_000L
    }

    companion object {
        fun select(percent: Int, saver: Boolean) = when {
            percent in 0..5 -> SURVIVAL
            percent in 6..10 -> CRITICAL
            percent in 11..20 || saver -> SAVING
            else -> NORMAL
        }
    }
}

/** Two distinct motion candidates. The detector already has a five-second debounce. */
internal class CriticalGestureGate {
    enum class Result { IGNORE, WAIT, SEND }
    private var first: Long? = null
    private var blockedUntil = 0L

    fun reset() { first = null }

    fun candidate(now: Long, optedIn: Boolean): Result {
        if (!optedIn || now < blockedUntil) {
            reset()
            return Result.IGNORE
        }
        val previous = first
        if (previous == null || now - previous > 15_000L) {
            first = now
            return Result.WAIT
        }
        if (now - previous < 5_000L) return Result.IGNORE
        reset()
        blockedUntil = now + 60_000L
        return Result.SEND
    }
}
