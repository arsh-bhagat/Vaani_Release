package com.bithead.shelter.data.repositories

import android.content.Context
import com.bithead.shelter.core.security.Crypto
import com.bithead.shelter.data.database.AppDatabase
import com.bithead.shelter.data.database.Evidence
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal val sealMutex = Mutex()
internal data class SealResult(val entryId: Long, val rawDeleted: Boolean)

internal class EvidenceSealer(context: Context) {
    private val filesDir = context.filesDir
    private val db = AppDatabase.get(context.applicationContext)
    private val key by lazy { Crypto.getOrCreateKeystoreKey() }

    suspend fun sealEvidence(
        raw: File, label: String, score: Int,
        mediaType: String = "AUDIO", mimeType: String = "audio/mp4", incidentId: String? = null,
        fix: com.bithead.shelter.services.CachedLocation? = null
    ): SealResult =
        withContext(NonCancellable + Dispatchers.IO) {
            sealMutex.withLock {
                val createdAt = Regex("^evidence_(\\d+)").find(raw.name)?.groupValues?.get(1)?.toLongOrNull()
                    ?: raw.lastModified().takeIf { it > 0L }
                    ?: System.currentTimeMillis()
                require(raw.name.contains(".raw.") && raw.name.startsWith("evidence_")) { "Invalid evidence filename" }
                val encrypted = File(filesDir, if (mediaType == "AUDIO") "evidence_$createdAt.enc" else
                    "${raw.name.substringBefore(".raw.")}.${raw.extension}.enc")
                val temporary = File(filesDir, "${encrypted.name}.tmp")
                var finalized = false
                var committed = false

                try {
                    if (encrypted.exists()) throw IOException("Evidence destination already exists")
                    if (temporary.exists() && !temporary.delete()) {
                        throw IOException("Could not clear an old temporary evidence file")
                    }

                    Crypto.encrypt(raw, temporary, key)
                    moveAtomically(temporary, encrypted)
                    finalized = true

                    val fileHash = Crypto.sha256(encrypted)
                    val entryId = db.evidenceDao().insertChained(
                        Evidence(
                            createdAt = createdAt,
                            encryptedFile = encrypted.name,
                            latitude = fix?.latitude,
                            longitude = fix?.longitude,
                            threatLabel = label,
                            threatScore = score,
                            sha256 = "",
                            previousHash = null,
                            incidentId = incidentId,
                            mediaType = mediaType,
                            mimeType = mimeType
                        ),
                        fileHash
                    )
                    committed = true
                    SealResult(entryId, raw.delete())
                } catch (failure: Exception) {
                    temporary.delete()
                    if (finalized && !committed) {
                        val lookup = runCatching { db.evidenceDao().entryIdForFile(encrypted.name) }
                        if (lookup.isSuccess && lookup.getOrNull() != null) {
                            return@withLock SealResult(lookup.getOrThrow()!!, raw.delete())
                        }
                        // Delete only when Room positively confirms that the
                        // transaction did not commit. Otherwise leave the final
                        // file for startup recovery to reconcile safely.
                        if (lookup.isSuccess) encrypted.delete()
                    }
                    throw failure
                }
            }
        }

    private fun moveAtomically(source: File, destination: File) {
        try {
            Files.move(source.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), destination.toPath())
        }
    }

}
