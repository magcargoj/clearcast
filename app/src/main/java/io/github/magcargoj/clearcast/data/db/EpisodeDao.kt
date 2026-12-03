package io.github.magcargoj.clearcast.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface EpisodeDao {
    @Query(
        """
        SELECT e.*,
            p.title AS podcastTitle,
            p.author AS podcastAuthor,
            p.imageUrl AS podcastImageUrl,
            p.playbackSpeedOverride AS podcastSpeedOverride,
            EXISTS(SELECT 1 FROM queue_entries q WHERE q.episodeId = e.id) AS isQueued
        FROM episodes e
        INNER JOIN podcasts p ON p.id = e.podcastId
        ORDER BY e.pubDateMs DESC
        """
    )
    fun observeAllWithPodcast(): Flow<List<EpisodeWithPodcast>>

    @Query(
        """
        SELECT e.*,
            p.title AS podcastTitle,
            p.author AS podcastAuthor,
            p.imageUrl AS podcastImageUrl,
            p.playbackSpeedOverride AS podcastSpeedOverride,
            EXISTS(SELECT 1 FROM queue_entries q WHERE q.episodeId = e.id) AS isQueued
        FROM episodes e
        INNER JOIN podcasts p ON p.id = e.podcastId
        WHERE e.podcastId = :podcastId
        ORDER BY e.pubDateMs DESC
        """
    )
    fun observeByPodcast(podcastId: Long): Flow<List<EpisodeWithPodcast>>

    @Query(
        """
        SELECT e.*,
            p.title AS podcastTitle,
            p.author AS podcastAuthor,
            p.imageUrl AS podcastImageUrl,
            p.playbackSpeedOverride AS podcastSpeedOverride,
            EXISTS(SELECT 1 FROM queue_entries q WHERE q.episodeId = e.id) AS isQueued
        FROM episodes e
        INNER JOIN podcasts p ON p.id = e.podcastId
        WHERE e.id = :episodeId
        LIMIT 1
        """
    )
    fun observeByIdWithPodcast(episodeId: Long): Flow<EpisodeWithPodcast?>

    @Query(
        """
        SELECT e.*,
            p.title AS podcastTitle,
            p.author AS podcastAuthor,
            p.imageUrl AS podcastImageUrl,
            p.playbackSpeedOverride AS podcastSpeedOverride,
            EXISTS(SELECT 1 FROM queue_entries q WHERE q.episodeId = e.id) AS isQueued
        FROM episodes e
        INNER JOIN podcasts p ON p.id = e.podcastId
        WHERE e.id = :episodeId
        LIMIT 1
        """
    )
    suspend fun getByIdWithPodcast(episodeId: Long): EpisodeWithPodcast?

    @Query("SELECT * FROM episodes WHERE id = :episodeId LIMIT 1")
    suspend fun getById(episodeId: Long): EpisodeEntity?

    @Query("SELECT guid FROM episodes WHERE podcastId = :podcastId")
    suspend fun getGuidsForPodcast(podcastId: Long): List<String>

    @Query("SELECT * FROM episodes WHERE podcastId = :podcastId AND guid = :guid LIMIT 1")
    suspend fun getByPodcastAndGuid(podcastId: Long, guid: String): EpisodeEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(episode: EpisodeEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(episodes: List<EpisodeEntity>): List<Long>

    @Query(
        """
        UPDATE episodes
        SET title = :title,
            description = :description,
            audioUrl = :audioUrl,
            imageUrl = COALESCE(:imageUrl, imageUrl),
            pubDateMs = CASE WHEN :pubDateMs > 0 THEN :pubDateMs ELSE pubDateMs END,
            durationMs = CASE WHEN durationMs = 0 AND :durationMs > 0 THEN :durationMs ELSE durationMs END
        WHERE id = :id
        """
    )
    suspend fun refreshMetadata(
        id: Long,
        title: String,
        description: String,
        audioUrl: String,
        imageUrl: String?,
        pubDateMs: Long,
        durationMs: Long
    )

    @Query("UPDATE episodes SET positionMs = :positionMs WHERE id = :id")
    suspend fun updatePosition(id: Long, positionMs: Long)

    @Query("UPDATE episodes SET durationMs = :durationMs WHERE id = :id AND :durationMs > 0")
    suspend fun updateDuration(id: Long, durationMs: Long)

    @Query("UPDATE episodes SET isPlayed = :isPlayed, positionMs = :positionMs WHERE id = :id")
    suspend fun setPlayedState(id: Long, isPlayed: Boolean, positionMs: Long)

    @Query(
        """
        UPDATE episodes
        SET downloadStatus = :status,
            downloadProgress = :progress,
            localFilePath = :localFilePath,
            downloadedAtMs = :downloadedAtMs
        WHERE id = :id
        """
    )
    suspend fun updateDownloadState(
        id: Long,
        status: DownloadStatus,
        progress: Int,
        localFilePath: String?,
        downloadedAtMs: Long?
    )

    @Query("UPDATE episodes SET downloadStatus = :status, downloadProgress = :progress WHERE id = :id")
    suspend fun updateDownloadProgress(id: Long, status: DownloadStatus, progress: Int)

    @Query("UPDATE episodes SET localArtworkPath = :path WHERE id = :id")
    suspend fun updateLocalArtworkPath(id: Long, path: String?)

    @Query("SELECT * FROM episodes WHERE downloadStatus = 'DOWNLOADED'")
    suspend fun getDownloadedEpisodes(): List<EpisodeEntity>

    @Query("SELECT * FROM episodes WHERE podcastId = :podcastId AND localFilePath IS NOT NULL")
    suspend fun getDownloadedByPodcast(podcastId: Long): List<EpisodeEntity>
}
