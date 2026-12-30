package com.bithead.shelter.data.repositories

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import java.io.File

/** Reject empty, unreadable or unfinalized containers. This is not a forensic verification. */
internal fun hasReadableMedia(file: File, rawName: String): Boolean {
    if (file.length() == 0L) return false
    if ("_image_" in rawName) {
        val options = BitmapFactory.Options().apply { inSampleSize = 8 }
        val bitmap = BitmapFactory.decodeFile(file.path, options) ?: return false
        bitmap.recycle()
        return true
    }
    val reader = MediaMetadataRetriever()
    return try {
        reader.setDataSource(file.path)
        val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        val track = if (rawName.endsWith(".m4a")) MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO
            else MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO
        duration > 0 && reader.extractMetadata(track) == "yes"
    } finally {
        reader.release()
    }
}
