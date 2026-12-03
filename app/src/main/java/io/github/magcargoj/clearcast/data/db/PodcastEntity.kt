package io.github.magcargoj.clearcast.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "podcasts",
    indices = [Index(value = ["feedUrl"], unique = true)]
)
data class PodcastEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val feedUrl: String,
    val title: String,
    val author: String = "",
    val description: String = "",
    val imageUrl: String? = null,
    val autoDownload: Boolean = true,
    val playbackSpeedOverride: Float? = null,
    val subscribedAtMs: Long = System.currentTimeMillis(),
    val lastSyncedAtMs: Long = 0L,
    val lastEpisodePubDateMs: Long = 0L
)
