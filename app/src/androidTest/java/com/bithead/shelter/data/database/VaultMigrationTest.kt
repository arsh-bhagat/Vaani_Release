package com.bithead.shelter.data.database

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

/** Synthetic pre-v3 databases, isolated from the installed vault and its keystore. */
class VaultMigrationTest {
    @Test fun upgradeFromOne() = upgrade(1)
    @Test fun upgradeFromTwo() = upgrade(2)

    private fun upgrade(version: Int) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "migration-${UUID.randomUUID()}.db"
        val media = File(context.filesDir, "$name.enc")
        val bytes = ByteArray(128) { it.toByte() }
        try {
            media.writeBytes(bytes)
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
                db.execSQL("""CREATE TABLE evidence (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, createdAt INTEGER NOT NULL,
                    encryptedFile TEXT NOT NULL, latitude REAL, longitude REAL,
                    threatLabel TEXT NOT NULL, threatScore INTEGER NOT NULL, sha256 TEXT NOT NULL,
                    previousHash TEXT)""")
                db.execSQL("""INSERT INTO evidence (id, createdAt, encryptedFile, threatLabel,
                    threatScore, sha256, previousHash) VALUES (7, 1000, ?, 'Audio', 0, 'digest', 'prior')""",
                    arrayOf(media.name))
                if (version == 2) {
                    db.execSQL("ALTER TABLE evidence ADD COLUMN deletedFileHash TEXT")
                    db.execSQL("ALTER TABLE evidence ADD COLUMN deletedAt INTEGER")
                    db.execSQL("UPDATE evidence SET deletedFileHash = 'pending' WHERE id = 7")
                }
                db.version = version
            }
            val upgraded = AppDatabase.open(context, name)
            try {
                val row = runBlocking { requireNotNull(upgraded.evidenceDao().byId(7)) }
                assertEquals(media.name, row.encryptedFile)
                assertArrayEquals(bytes, media.readBytes())
                assertEquals("digest", row.sha256)
                assertEquals("prior", row.previousHash)
                assertEquals(if (version == 2) "pending" else null, row.deletedFileHash)
                assertNull(row.deletedAt)
                assertNull(row.incidentId)
                assertEquals("AUDIO", row.mediaType)
                assertEquals("audio/mp4", row.mimeType)
            } finally { upgraded.close() }
        } finally {
            context.deleteDatabase(name)
            media.delete()
        }
    }
}
