package com.bithead.shelter.services.speech

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipFile
import javax.net.ssl.HttpsURLConnection

internal enum class VoicePack(val folder: String, val sha256: String) {
    ENGLISH("vosk-model-small-en-us-0.15", "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498"),
    HINDI("vosk-model-small-hi-0.22", "7c50a10866889f0ac21d912c20537a055a597ed09fc1d3e5bcd798f9f0017e48");

    fun directory(context: Context) = File(context.noBackupFilesDir, folder)
}

internal object SpeechModelManager {
    fun selected(context: Context, code: String): VoicePack? = when (code) {
        "en" -> VoicePack.ENGLISH
        "hi" -> VoicePack.HINDI.takeIf { ready(context, it) }
        else -> null
    }

    private fun ready(context: Context, pack: VoicePack): Boolean {
        val dir = pack.directory(context)
        return listOf("am/final.mdl", "conf/mfcc.conf", "graph/HCLr.fst", "graph/Gr.fst", ".complete")
            .all { File(dir, it).length() > 0L }
    }

    // The Hindi archive is fetched only on an explicit user request.
    suspend fun downloadHindi(context: Context) = withContext(Dispatchers.IO) {
        val pack = VoicePack.HINDI
        val file = File.createTempFile("voice", ".zip", context.cacheDir)
        val connection = URL("https://alphacephei.com/vosk/models/${pack.folder}.zip")
            .openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            check(connection.responseCode == 200)
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    var size = 0L
                    while (true) {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        size += count
                        check(size <= 50_000_000)
                        output.write(buffer, 0, count)
                    }
                }
            }
            install(context, pack, file)
        } finally {
            connection.disconnect()
            file.delete()
        }
    }

    fun prepare(context: Context, pack: VoicePack): File {
        if (!ready(context, pack)) {
            check(pack == VoicePack.ENGLISH)
            val file = File.createTempFile("english", ".zip", context.cacheDir)
            try {
                context.assets.open("${pack.folder}.zip").use { input ->
                    file.outputStream().use { input.copyTo(it) }
                }
                install(context, pack, file)
            } finally { file.delete() }
        }
        return pack.directory(context)
    }

    @Synchronized private fun install(context: Context, pack: VoicePack, file: File) {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().use {
            val bytes = ByteArray(65536)
            while (true) {
                val length = it.read(bytes)
                if (length < 0) break
                hash.update(bytes, 0, length)
            }
        }
        check(hash.digest().joinToString("") { "%02x".format(it) } == pack.sha256)
        if (ready(context, pack)) return
        val destination = pack.directory(context)
        val staging = File(context.noBackupFilesDir, pack.folder + ".install")
        staging.deleteRecursively()
        check(staging.mkdir())
        try {
            ZipFile(file).use { zip ->
                for (entry in zip.entries()) {
                    if (entry.isDirectory) continue
                    require(entry.name.startsWith(pack.folder + "/"))
                    val output = File(staging, entry.name.substringAfter('/'))
                    require(output.canonicalPath.startsWith(staging.canonicalPath + File.separator))
                    output.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input -> output.outputStream().use { input.copyTo(it) } }
                }
            }
            File(staging, ".complete").writeText(pack.sha256)
            if (destination.exists()) check(destination.deleteRecursively())
            check(staging.renameTo(destination))
            check(ready(context, pack))
        } finally { staging.deleteRecursively() }
    }
}
