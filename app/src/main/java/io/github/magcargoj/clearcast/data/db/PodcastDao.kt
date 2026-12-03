package io.github.magcargoj.clearcast.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class PodcastWithStats(
    @Embedded val podcast: PodcastEntity,
    val unplayedCount: Int,
    val downloadedCount: Int,
    val totalEpisodes: Int
)

@Dao
interface PodcastDao {
    @Query(
        """
        SELECT p.*,
            (SELECT COUNT(*) FROM episodes e WHERE e.podcastId = p.id AND e.isPlayed = 0) AS unplayedCount,
            (SELECT COUNT(*) FROM episodes e WHERE e.podcastId = p.id AND e.downloadStatus = 'DOWNLOADED') AS downloadedCount,
            (SELECT COUNT(*) FROM episodes e WHERE e.podcastId = p.id) AS totalEpisodes
        FROM podcasts p
        ORDER BY p.title COLLATE NOCASE ASC
        """
    )
    fun observeAllWithStats(): Flow<List<PodcastWithStats>>

    @Query("SELECT * FROM podcasts ORDER BY title COLLATE NOCASE ASC")
    suspend fun getAll(): List<PodcastEntity>

    @Query("SELECT * FROM podcasts WHERE id = :id")
    fun observeById(id: Long): Flow<PodcastEntity?>

    @Query("SELECT * FROM podcasts WHERE id = :id")
    suspend fun getById(id: Long): PodcastEntity?

    @Query("SELECT * FROM podcasts WHERE feedUrl = :feedUrl LIMIT 1")
    suspend fun getByFeedUrl(feedUrl: String): PodcastEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(podcast: PodcastEntity): Long

    @Update
    suspend fun update(podcast: PodcastEntity)

    @Query("UPDATE podcasts SET autoDownload = :enabled WHERE id = :id")
    suspend fun setAutoDownload(id: Long, enabled: Boolean)

    @Query("UPDATE podcasts SET playbackSpeedOverride = :speed WHERE id = :id")
    suspend fun setPlaybackSpeedOverride(id: Long, speed: Float?)

    @Query("DELETE FROM podcasts WHERE id = :id")
    suspend fun deleteById(id: Long)
}
