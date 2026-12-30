package com.bithead.shelter.data.repositories

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** A pending file is never an evidence entry until the user requests recovery. */
data class InterruptedItem(val name: String, val protected: Boolean) {
    val timestamp: Long get() = name.substringAfter("evidence_").takeWhile(Char::isDigit).toLong()
    internal val destination: String get() = if (name.endsWith(".m4a")) "evidence_$timestamp.enc"
        else name.replace(".raw.", ".") + ".enc"
}

/** Access under the same mutex as normal sealing. Only scan the entire directory at cold start. */
internal class InterruptedEvidence(
    private val root: File,
    private val matches: (File, File) -> Boolean,
    private val encrypt: (File, File) -> Unit
) {
    private val pending = File(root, "pending")
    private val pattern = Regex("""evidence_([0-9]{1,18})(?:\.raw\.m4a|_image_[0-9]+\.raw\.(?:jpg|png|webp|heic)|_video_[0-9]+\.raw\.mp4)""")

    private fun checked(name: String): File {
        require(pattern.matches(name))
        return File(pending, name)
    }

    fun discover(): List<String> = pending.listFiles().orEmpty().filter { it.isFile }
        .map { it.name.removeSuffix(".hold") }.filter(pattern::matches).distinct().sorted()

    fun protect(name: String): InterruptedItem? {
        val raw = checked(name)
        val hold = File(pending, "$name.hold")
        val tmp = File(pending, "$name.hold.tmp")
        tmp.delete()
        if (!raw.exists() && !hold.exists()) return null
        if (raw.exists()) {
            try {
                if (hold.exists()) {
                    check(matches(hold, raw))
                } else {
                    encrypt(raw, tmp)
                    check(tmp.length() == raw.length() + 28L) // 12-byte IV and 16-byte authentication tag
                    Files.move(tmp.toPath(), hold.toPath(), StandardCopyOption.ATOMIC_MOVE)
                }
                if (hold.length() == raw.length() + 28L) raw.delete()
            } catch (_: Exception) {
                // Keep the only copy, even on ENOSPC. The vault offers retry or deletion.
            } finally {
                tmp.delete()
            }
        }
        return InterruptedItem(name, !raw.exists() && hold.isFile)
    }

    fun discard(item: InterruptedItem) {
        val raw = checked(item.name)
        for (file in listOf(raw, File(pending, raw.name + ".hold.tmp"), File(pending, raw.name + ".hold"))) {
            check(!file.exists() || file.delete())
        }
    }

    suspend fun recover(item: InterruptedItem, validate: (File) -> Boolean, index: suspend (File) -> Unit) {
        val raw = checked(item.name)
        val sealed = File(pending, raw.name + ".hold")
        check(!raw.exists() && sealed.isFile && sealed.length() > 28L)
        val destination = File(root, item.destination)
        check(!destination.exists() && validate(sealed))
        // After this atomic rename a process death leaves a normal sealed orphan.
        Files.move(sealed.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE)
        try {
            index(destination)
        } catch (failure: Exception) {
            Files.move(destination.toPath(), sealed.toPath(), StandardCopyOption.ATOMIC_MOVE)
            throw failure
        }
    }
}
