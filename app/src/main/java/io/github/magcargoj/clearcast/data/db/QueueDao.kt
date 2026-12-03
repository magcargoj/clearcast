package io.github.magcargoj.clearcast.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface QueueDao {
    @Query(
        """
        SELECT e.*,
            p.title AS podcastTitle,
            p.author AS podcastAuthor,
            p.imageUrl AS podcastImageUrl,
            p.playbackSpeedOverride AS podcastSpeedOverride,
            1 AS isQueued
        FROM queue_entries q
        INNER JOIN episodes e ON e.id = q.episodeId
        INNER JOIN podcasts p ON p.id = e.podcastId
        ORDER BY q.sortOrder ASC
        """
    )
    fun observeQueue(): Flow<List<EpisodeWithPodcast>>

    @Query("SELECT * FROM queue_entries ORDER BY sortOrder ASC")
    suspend fun getAllEntries(): List<QueueEntryEntity>

    @Query("SELECT episodeId FROM queue_entries ORDER BY sortOrder ASC")
    suspend fun getQueuedEpisodeIds(): List<Long>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM queue_entries")
    suspend fun getMaxSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<QueueEntryEntity>)

    @Query("DELETE FROM queue_entries WHERE episodeId = :episodeId")
    suspend fun deleteByEpisodeId(episodeId: Long)

    @Query("DELETE FROM queue_entries")
    suspend fun clearAll()

    @Transaction
    suspend fun replaceQueue(episodeIds: List<Long>) {
        clearAll()
        val unique = episodeIds.distinct()
        if (unique.isNotEmpty()) {
            insertAll(unique.mapIndexed { idx, epId -> QueueEntryEntity(episodeId = epId, sortOrder = idx) })
        }
    }
}
