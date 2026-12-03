package io.github.magcargoj.clearcast.data.repo

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import io.github.magcargoj.clearcast.data.db.ClearCastDatabase
import io.github.magcargoj.clearcast.data.db.DownloadStatus
import io.github.magcargoj.clearcast.data.db.EpisodeEntity
import io.github.magcargoj.clearcast.data.db.EpisodeWithPodcast
import io.github.magcargoj.clearcast.data.db.PodcastEntity
import io.github.magcargoj.clearcast.data.db.PodcastWithStats
import io.github.magcargoj.clearcast.data.network.ItunesSearchClient
import io.github.magcargoj.clearcast.data.network.OpmlEntry
import io.github.magcargoj.clearcast.data.network.OpmlParser
import io.github.magcargoj.clearcast.data.network.ParsedPodcast
import io.github.magcargoj.clearcast.data.network.PodcastSearchResult
import io.github.magcargoj.clearcast.data.network.RssParser
import io.github.magcargoj.clearcast.data.prefs.SettingsRepository
import io.github.magcargoj.clearcast.domain.PlaybackMath
import io.github.magcargoj.clearcast.worker.EpisodeDownloadWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream

data class OpmlImportSummary(
    val totalFound: Int,
    val newlySubscribed: Int,
    val alreadySubscribed: Int,
    val failedCount: Int
)

class PodcastRepository(
    private val context: Context,
    private val db: ClearCastDatabase,
    private val settingsRepository: SettingsRepository,
    private val okHttpClient: OkHttpClient,
    private val searchClient: ItunesSearchClient
) {
    private val podcastDao = db.podcastDao()
    private val episodeDao = db.episodeDao()
    private val queueDao = db.queueDao()
    private val workManager = WorkManager.getInstance(context)

    fun observePodcasts(): Flow<List<PodcastWithStats>> = podcastDao.observeAllWithStats()
    fun observePodcast(podcastId: Long): Flow<PodcastEntity?> = podcastDao.observeById(podcastId)
    fun observeAllEpisodes(): Flow<List<EpisodeWithPodcast>> = episodeDao.observeAllWithPodcast()
    fun observeEpisodesForPodcast(podcastId: Long): Flow<List<EpisodeWithPodcast>> =
        episodeDao.observeByPodcast(podcastId)

    fun observeQueue(): Flow<List<EpisodeWithPodcast>> = queueDao.observeQueue()
    fun observeEpisode(episodeId: Long): Flow<EpisodeWithPodcast?> =
        episodeDao.observeByIdWithPodcast(episodeId)

    suspend fun searchPodcasts(query: String): List<PodcastSearchResult> =
        searchClient.search(query)

    suspend fun subscribe(feedUrl: String, downloadLatest: Boolean = true): Result<PodcastEntity> =
        withContext(Dispatchers.IO) {
            runCatching {
                val normalizedUrl = normalizeFeedUrl(feedUrl)
                val existing = podcastDao.getByFeedUrl(normalizedUrl)
                if (existing != null) {
                    return@runCatching existing
                }

                val parsed = fetchAndParseFeed(normalizedUrl)
                val now = System.currentTimeMillis()
                val latestPubDate = parsed.episodes.maxOfOrNull { it.pubDateMs } ?: 0L

                val entity = PodcastEntity(
                    feedUrl = normalizedUrl,
                    title = parsed.title,
                    author = parsed.author,
                    description = parsed.description,
                    imageUrl = parsed.imageUrl,
                    autoDownload = true,
                    subscribedAtMs = now,
                    lastSyncedAtMs = now,
                    lastEpisodePubDateMs = latestPubDate
                )

                val podcastId = podcastDao.insert(entity)
                val savedPodcast = if (podcastId > 0L) {
                    entity.copy(id = podcastId)
                } else {
                    podcastDao.getByFeedUrl(normalizedUrl)
                        ?: throw IllegalStateException("Failed to save podcast")
                }

                val episodeEntities = parsed.episodes.map { ep ->
                    EpisodeEntity(
                        podcastId = savedPodcast.id,
                        guid = ep.guid,
                        title = ep.title,
                        description = ep.description,
                        audioUrl = ep.audioUrl,
                        imageUrl = ep.imageUrl,
                        pubDateMs = ep.pubDateMs,
                        durationMs = ep.durationMs,
                        fileSizeBytes = ep.fileSizeBytes
                    )
                }
                val insertedIds = episodeDao.insertAll(episodeEntities)

                val settings = settingsRepository.getSettings()
                if (downloadLatest && settings.autoDownloadNewEpisodes && episodeEntities.isNotEmpty()) {
                    val newestIndex = episodeEntities.indices.maxByOrNull { episodeEntities[it].pubDateMs }
                    if (newestIndex != null) {
                        val newestId = insertedIds.getOrNull(newestIndex)?.takeIf { it > 0L }
                            ?: episodeDao.getByPodcastAndGuid(savedPodcast.id, episodeEntities[newestIndex].guid)?.id
                        if (newestId != null) {
                            enqueueDownload(newestId, isAutoDownload = true)
                        }
                    }
                }

                savedPodcast
            }
        }

    suspend fun importOpml(
        inputStream: InputStream,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): OpmlImportSummary = withContext(Dispatchers.IO) {
        val entries = OpmlParser.parse(inputStream)
        val total = entries.size
        if (total == 0) {
            return@withContext OpmlImportSummary(0, 0, 0, 0)
        }

        val semaphore = Semaphore(4)
        var completed = 0
        var newlySubscribed = 0
        var alreadySubscribed = 0
        var failedCount = 0
        val lock = Any()

        coroutineScope {
            entries.map { entry ->
                async {
                    semaphore.withPermit {
                        val normalized = normalizeFeedUrl(entry.feedUrl)
                        val existing = podcastDao.getByFeedUrl(normalized)
                        if (existing != null) {
                            synchronized(lock) {
                                alreadySubscribed++
                                completed++
                                onProgress(completed, total)
                            }
                        } else {
                            val res = subscribe(normalized, downloadLatest = true)
                            synchronized(lock) {
                                if (res.isSuccess) newlySubscribed++ else failedCount++
                                completed++
                                onProgress(completed, total)
                            }
                        }
                    }
                }
            }.awaitAll()
        }

        OpmlImportSummary(
            totalFound = total,
            newlySubscribed = newlySubscribed,
            alreadySubscribed = alreadySubscribed,
            failedCount = failedCount
        )
    }

    suspend fun exportOpml(): String = withContext(Dispatchers.IO) {
        val podcasts = podcastDao.getAll()
        OpmlParser.export(podcasts.map { OpmlEntry(title = it.title, feedUrl = it.feedUrl) })
    }

    suspend fun refreshAllFeeds(): Int = withContext(Dispatchers.IO) {
        val podcasts = podcastDao.getAll()
        if (podcasts.isEmpty()) return@withContext 0
        val semaphore = Semaphore(4)
        coroutineScope {
            podcasts.map { podcast ->
                async {
                    semaphore.withPermit {
                        runCatching { refreshPodcast(podcast.id) }.getOrDefault(0)
                    }
                }
            }.awaitAll().sum()
        }
    }

    /**
     * Refreshes a single podcast feed, inserts new episodes, updates metadata on existing episodes,
     * and schedules Wi-Fi auto-downloads for genuinely new episodes.
     * Returns the count of newly discovered episodes.
     */
    suspend fun refreshPodcast(podcastId: Long): Int = withContext(Dispatchers.IO) {
        val podcast = podcastDao.getById(podcastId) ?: return@withContext 0
        val settings = settingsRepository.getSettings()
        val parsed = fetchAndParseFeed(podcast.feedUrl)

        val existingGuids = episodeDao.getGuidsForPodcast(podcastId).toSet()
        val fetchedPairs = parsed.episodes.map { it.guid to it.pubDateMs }
        val guidsToAutoDownload = PlaybackMath.selectNewEpisodesForAutoDownload(
            previousLastPubDateMs = podcast.lastEpisodePubDateMs,
            existingGuids = existingGuids,
            fetchedEpisodes = fetchedPairs,
            globalAutoDownload = settings.autoDownloadNewEpisodes,
            podcastAutoDownload = podcast.autoDownload
        )

        var newCount = 0
        for (ep in parsed.episodes) {
            if (ep.guid !in existingGuids) {
                val insertedId = episodeDao.insert(
                    EpisodeEntity(
                        podcastId = podcastId,
                        guid = ep.guid,
                        title = ep.title,
                        description = ep.description,
                        audioUrl = ep.audioUrl,
                        imageUrl = ep.imageUrl,
                        pubDateMs = ep.pubDateMs,
                        durationMs = ep.durationMs,
                        fileSizeBytes = ep.fileSizeBytes
                    )
                )
                if (insertedId > 0L) {
                    newCount++
                    if (ep.guid in guidsToAutoDownload) {
                        enqueueDownload(insertedId, isAutoDownload = true)
                    }
                }
            } else {
                val existing = episodeDao.getByPodcastAndGuid(podcastId, ep.guid)
                if (existing != null) {
                    episodeDao.refreshMetadata(
                        id = existing.id,
                        title = ep.title,
                        description = ep.description,
                        audioUrl = ep.audioUrl,
                        imageUrl = ep.imageUrl,
                        pubDateMs = ep.pubDateMs,
                        durationMs = ep.durationMs
                    )
                }
            }
        }

        val maxPubDate = maxOf(
            podcast.lastEpisodePubDateMs,
            parsed.episodes.maxOfOrNull { it.pubDateMs } ?: 0L
        )
        podcastDao.update(
            podcast.copy(
                title = parsed.title.ifBlank { podcast.title },
                author = parsed.author.ifBlank { podcast.author },
                description = parsed.description.ifBlank { podcast.description },
                imageUrl = parsed.imageUrl ?: podcast.imageUrl,
                lastSyncedAtMs = System.currentTimeMillis(),
                lastEpisodePubDateMs = maxPubDate
            )
        )

        newCount
    }

    suspend fun enqueueDownload(episodeId: Long, isAutoDownload: Boolean) = withContext(Dispatchers.IO) {
        val episode = episodeDao.getById(episodeId) ?: return@withContext
        if (episode.downloadStatus == DownloadStatus.DOWNLOADED &&
            !episode.localFilePath.isNullOrBlank() &&
            File(episode.localFilePath).exists()
        ) {
            return@withContext
        }

        val settings = settingsRepository.getSettings()
        episodeDao.updateDownloadProgress(episodeId, DownloadStatus.QUEUED, 0)

        val requireUnmetered = isAutoDownload && settings.downloadOnWifiOnly
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (requireUnmetered) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<EpisodeDownloadWorker>()
            .setConstraints(constraints)
            .setInputData(Data.Builder().putLong(EpisodeDownloadWorker.KEY_EPISODE_ID, episodeId).build())
            .addTag("episode_download")
            .build()

        workManager.enqueueUniqueWork(
            EpisodeDownloadWorker.uniqueWorkName(episodeId),
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    suspend fun cancelDownload(episodeId: Long) = withContext(Dispatchers.IO) {
        workManager.cancelUniqueWork(EpisodeDownloadWorker.uniqueWorkName(episodeId))
        File(File(context.filesDir, "episodes"), "ep_${episodeId}.part").delete()
        episodeDao.updateDownloadState(episodeId, DownloadStatus.NOT_DOWNLOADED, 0, null, null)
    }

    suspend fun deleteDownload(episodeId: Long) = withContext(Dispatchers.IO) {
        workManager.cancelUniqueWork(EpisodeDownloadWorker.uniqueWorkName(episodeId))
        val episode = episodeDao.getById(episodeId)
        episode?.localFilePath?.let { runCatching { File(it).delete() } }
        episode?.localArtworkPath?.let { runCatching { File(it).delete() } }
        File(File(context.filesDir, "episodes"), "ep_${episodeId}.part").delete()
        episodeDao.updateDownloadState(episodeId, DownloadStatus.NOT_DOWNLOADED, 0, null, null)
        episodeDao.updateLocalArtworkPath(episodeId, null)
    }

    /**
     * Marks episode played, removes from queue, and auto-deletes downloaded audio if enabled.
     * Returns the next queued episode ID (if any).
     */
    suspend fun markEpisodeFinished(episodeId: Long): Long? = withContext(Dispatchers.IO) {
        val episode = episodeDao.getById(episodeId)
        val settings = settingsRepository.getSettings()

        if (episode != null) {
            episodeDao.setPlayedState(episodeId, isPlayed = true, positionMs = episode.durationMs)
        }
        queueDao.deleteByEpisodeId(episodeId)

        if (settings.autoDeleteAfterListening) {
            deleteDownload(episodeId)
        }

        queueDao.getQueuedEpisodeIds().firstOrNull()
    }

    suspend fun markEpisodeUnplayed(episodeId: Long) = withContext(Dispatchers.IO) {
        episodeDao.setPlayedState(episodeId, isPlayed = false, positionMs = 0L)
    }

    suspend fun setPodcastAutoDownload(podcastId: Long, enabled: Boolean) = withContext(Dispatchers.IO) {
        podcastDao.setAutoDownload(podcastId, enabled)
    }

    suspend fun setPodcastSpeedOverride(podcastId: Long, speed: Float?) = withContext(Dispatchers.IO) {
        val normalized = speed?.let { PlaybackMath.normalizeSpeed(it) }
        podcastDao.setPlaybackSpeedOverride(podcastId, normalized)
    }

    suspend fun unsubscribe(podcastId: Long) = withContext(Dispatchers.IO) {
        val downloaded = episodeDao.getDownloadedByPodcast(podcastId)
        for (ep in downloaded) {
            workManager.cancelUniqueWork(EpisodeDownloadWorker.uniqueWorkName(ep.id))
            ep.localFilePath?.let { runCatching { File(it).delete() } }
            ep.localArtworkPath?.let { runCatching { File(it).delete() } }
        }
        podcastDao.deleteById(podcastId)
    }

    // --- Queue operations ---

    suspend fun playNext(episodeId: Long, activeEpisodeId: Long?) = withContext(Dispatchers.IO) {
        val current = queueDao.getQueuedEpisodeIds().toMutableList()
        current.remove(episodeId)
        val insertIndex = if (activeEpisodeId != null && current.firstOrNull() == activeEpisodeId) 1 else 0
        current.add(insertIndex.coerceAtMost(current.size), episodeId)
        queueDao.replaceQueue(current)
    }

    suspend fun addToQueueEnd(episodeId: Long) = withContext(Dispatchers.IO) {
        val current = queueDao.getQueuedEpisodeIds().toMutableList()
        if (episodeId !in current) {
            current.add(episodeId)
            queueDao.replaceQueue(current)
        }
    }

    suspend fun removeFromQueue(episodeId: Long) = withContext(Dispatchers.IO) {
        queueDao.deleteByEpisodeId(episodeId)
    }

    suspend fun clearQueue(keepActiveEpisodeId: Long? = null) = withContext(Dispatchers.IO) {
        if (keepActiveEpisodeId != null) {
            queueDao.replaceQueue(listOf(keepActiveEpisodeId))
        } else {
            queueDao.clearAll()
        }
    }

    suspend fun moveQueueItem(fromIndex: Int, toIndex: Int) = withContext(Dispatchers.IO) {
        val current = queueDao.getQueuedEpisodeIds().toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) {
            return@withContext
        }
        val moved = current.removeAt(fromIndex)
        current.add(toIndex, moved)
        queueDao.replaceQueue(current)
    }

    suspend fun queueSortedEpisodes(
        sortedEpisodeIds: List<Long>,
        replaceExisting: Boolean,
        activeEpisodeId: Long?
    ) = withContext(Dispatchers.IO) {
        val updated = if (replaceExisting) {
            PlaybackMath.buildReplacedQueueIds(activeEpisodeId, sortedEpisodeIds)
        } else {
            val existing = queueDao.getQueuedEpisodeIds()
            PlaybackMath.buildAppendedQueueIds(existing, sortedEpisodeIds)
        }
        queueDao.replaceQueue(updated)
    }

    suspend fun ensureInQueueTop(episodeId: Long) = withContext(Dispatchers.IO) {
        val current = queueDao.getQueuedEpisodeIds().toMutableList()
        current.remove(episodeId)
        current.add(0, episodeId)
        queueDao.replaceQueue(current)
    }

    suspend fun calculateDownloadedStorageBytes(): Long = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "episodes")
        if (!dir.exists()) return@withContext 0L
        dir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    private fun fetchAndParseFeed(feedUrl: String): ParsedPodcast {
        val request = Request.Builder()
            .url(feedUrl)
            .header("User-Agent", "ClearCast/1.0 (Android Podcast Player)")
            .header("Accept", "application/rss+xml, application/xml, text/xml, */*")
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Feed request failed (HTTP ${response.code})")
            }
            val body = response.body ?: throw IllegalStateException("Empty RSS response")
            return RssParser.parse(body.byteStream())
        }
    }

    private fun normalizeFeedUrl(raw: String): String {
        val trimmed = raw.trim()
        return if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            "https://$trimmed"
        } else {
            trimmed
        }
    }
}
