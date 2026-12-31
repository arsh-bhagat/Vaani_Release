package com.bithead.shelter.services

import java.io.File

/** Budget for both pending audio and its encrypted copy, plus filesystem and database writes. */
internal object AudioStorage {
    private const val HEADROOM = 8L * 1024 * 1024
    private const val MIN_AUDIO = 256L * 1024

    fun limit(available: Long): Long {
        if (available < HEADROOM + 2 * MIN_AUDIO) return 0
        return (available - HEADROOM) / 2
    }

    fun shouldSeal(available: Long, recorded: Long): Boolean =
        available <= HEADROOM || available - HEADROOM <= recorded + MIN_AUDIO

    fun available(directory: File): Long = runCatching { directory.usableSpace }.getOrDefault(0L)
}
