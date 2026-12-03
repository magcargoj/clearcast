package io.github.magcargoj.clearcast.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class DownloadStatus {
    NOT_DOWNLOADED,
    QUEUED,
    DOWNLOADING,
    DOWNLOADED,
    FAILED
}

@Entity(
    tableName = "episodes",
    foreignKeys = [
        ForeignKey(
            entity = PodcastEntity::class,
            parentColumns = ["id"],
            childColumns = ["podcastId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["podcastId", "guid"], unique = true),
        Index(value = ["pubDateMs"]),
        Index(value = ["downloadStatus"])
    ]
)
data class EpisodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val podcastId: Long,
    val guid: String,
    val title: String,
    val description: String = "",
    val audioUrl: String,
    val imageUrl: String? = null,
    val localArtworkPath: String? = null,
    val pubDateMs: Long = 0L,
    val durationMs: Long = 0L,
    val fileSizeBytes: Long = 0L,
    val positionMs: Long = 0L,
    val isPlayed: Boolean = false,
    val downloadStatus: DownloadStatus = DownloadStatus.NOT_DOWNLOADED,
    val downloadProgress: Int = 0,
    val localFilePath: String? = null,
    val downloadedAtMs: Long? = null
)

data class EpisodeWithPodcast(
    @Embedded val episode: EpisodeEntity,
    val podcastTitle: String,
    val podcastAuthor: String,
    val podcastImageUrl: String?,
    val podcastSpeedOverride: Float?,
    val isQueued: Boolean = false
) {
    /**
     * Resolves artwork with individual episode art prioritized:
     * 1. RSS episode-specific image URL
     * 2. Extracted embedded ID3 artwork file from downloaded audio
     * 3. Podcast show artwork URL
     */
    val effectiveArtworkModel: Any?
        get() = episode.imageUrl?.takeIf { it.isNotBlank() }
            ?: episode.localArtworkPath?.takeIf { it.isNotBlank() }?.let { java.io.File(it) }
            ?: podcastImageUrl?.takeIf { it.isNotBlank() }

    val effectiveArtworkUriString: String?
        get() = episode.imageUrl?.takeIf { it.isNotBlank() }
            ?: episode.localArtworkPath?.takeIf { it.isNotBlank() }?.let { "file://$it" }
            ?: podcastImageUrl?.takeIf { it.isNotBlank() }

    val remainingMs: Long
        get() = if (episode.durationMs > 0L) {
            (episode.durationMs - episode.positionMs).coerceAtLeast(0L)
        } else {
            0L
        }
}
