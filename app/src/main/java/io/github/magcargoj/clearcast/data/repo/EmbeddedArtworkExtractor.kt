package io.github.magcargoj.clearcast.data.repo

import android.content.Context
import android.media.MediaMetadataRetriever
import java.io.File

object EmbeddedArtworkExtractor {
    fun extractIfNeeded(context: Context, episodeId: Long, audioFile: File): String? {
        if (!audioFile.exists() || audioFile.length() <= 0L) return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(audioFile.absolutePath)
            val bytes = retriever.embeddedPicture ?: return null
            if (bytes.isEmpty()) return null
            val artDir = File(context.filesDir, "art").apply { mkdirs() }
            val outFile = File(artDir, "ep_$episodeId.jpg")
            outFile.writeBytes(bytes)
            outFile.absolutePath
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
