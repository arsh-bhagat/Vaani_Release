package com.bithead.shelter.services

import org.junit.Assert.*
import org.junit.Test

class AudioStorageTest {
    private val mib = 1024L * 1024

    @Test fun requiresSpaceForBothCopiesAndHeadroom() {
        assertEquals(0L, AudioStorage.limit(0))
        assertEquals(0L, AudioStorage.limit(8 * mib + mib / 2 - 1))
        assertEquals(mib / 4, AudioStorage.limit(8 * mib + mib / 2))
        assertEquals(6 * mib, AudioStorage.limit(20 * mib))
    }

    @Test fun stopBeforeTheEncryptedCopyWouldConsumeTheMargin() {
        val boundary = 8 * mib + 3 * mib + mib / 4
        assertFalse(AudioStorage.shouldSeal(boundary + 1, 3 * mib))
        assertTrue(AudioStorage.shouldSeal(boundary, 3 * mib))
        assertTrue(AudioStorage.shouldSeal(0, 3 * mib))
    }
}
