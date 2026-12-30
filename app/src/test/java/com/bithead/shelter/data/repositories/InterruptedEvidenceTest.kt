package com.bithead.shelter.data.repositories

import com.bithead.shelter.core.security.Crypto
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class InterruptedEvidenceTest {
    @get:Rule val folder = TemporaryFolder()
    private val key = Crypto.newKey()
    private val name = "evidence_123.raw.m4a"
    private fun source(filename: String = name) = File(folder.root, "pending/$filename").apply {
        parentFile!!.mkdirs()
        writeText("synthetic capture")
    }

    private fun repository() = InterruptedEvidence(folder.root, { _, _ -> false }) { raw, temp ->
        Crypto.encrypt(raw, temp, key)
    }

    @Test fun coldStartFindsOnlySupportedCaptureNames() {
        source()
        source("other.raw.m4a")
        source("evidence_321_video_567.raw.mp4")
        source("evidence_999_image_567.raw.jpg")
        assertEquals(3, repository().discover().size)
        assertThrows(IllegalArgumentException::class.java) { repository().protect("../$name") }
    }

    @Test fun encryptedRecoverySurvivesRestartAndRunsOnce() = runBlocking {
        val raw = source()
        val original = raw.readBytes()
        val item = repository().protect(name)!!
        assertTrue(item.protected)
        assertFalse(raw.exists())
        val afterRestart = repository()
        assertEquals(listOf(name), afterRestart.discover())
        val restored = folder.newFile()
        afterRestart.recover(item, { true }) {
            assertEquals("evidence_123.enc", it.name)
            Crypto.decrypt(it, restored, key)
        }
        assertArrayEquals(original, restored.readBytes())
        assertTrue(afterRestart.discover().isEmpty())
        assertTrue(runCatching { afterRestart.recover(item, { true }) { fail() } }.isFailure)
    }

    @Test fun noSpacePreservesOnlyCopyAndAllowsRetry() {
        val raw = source()
        val broken = InterruptedEvidence(folder.root, { _, _ -> false }) { _, tmp ->
            tmp.writeText("partial")
            throw IOException("ENOSPC")
        }
        assertFalse(broken.protect(name)!!.protected)
        assertEquals("synthetic capture", raw.readText())
        assertFalse(File(raw.path + ".hold.tmp").exists())
        assertTrue(repository().protect(name)!!.protected)
    }

    @Test fun unreadableOrFailedInsertKeepsProtectedCopy() = runBlocking {
        source()
        val repo = repository()
        val item = repo.protect(name)!!
        assertTrue(runCatching { repo.recover(item, { false }) { fail() } }.isFailure)
        assertTrue(runCatching { repo.recover(item, { true }) { error("Room failure") } }.isFailure)
        assertEquals(item, repo.protect(name))
        assertFalse(File(folder.root, item.destination).exists())
        repo.discard(item)
        assertTrue(repo.discover().isEmpty())
    }

    @Test fun existingDestinationIsNeverOverwritten() = runBlocking {
        val video = "evidence_321_video_123.raw.mp4"
        source(video)
        val repo = repository()
        val item = repo.protect(video)!!
        val destination = folder.newFile("evidence_321_video_123.mp4.enc")
        destination.writeText("original")
        assertTrue(runCatching { repo.recover(item, { true }) { fail() } }.isFailure)
        assertEquals("original", destination.readText())
        assertEquals(listOf(video), repo.discover())
    }
}
