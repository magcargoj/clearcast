package io.github.magcargoj.clearcast.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.magcargoj.clearcast.ClearCastApp
import io.github.magcargoj.clearcast.data.db.EpisodeWithPodcast
import io.github.magcargoj.clearcast.data.db.PodcastWithStats
import io.github.magcargoj.clearcast.data.network.PodcastSearchResult
import io.github.magcargoj.clearcast.data.prefs.UserSettings
import io.github.magcargoj.clearcast.data.repo.OpmlImportSummary
import io.github.magcargoj.clearcast.domain.PlaybackMath
import io.github.magcargoj.clearcast.domain.SortDirection
import io.github.magcargoj.clearcast.domain.SortField
import io.github.magcargoj.clearcast.playback.PlaybackController
import io.github.magcargoj.clearcast.playback.PlaybackUiState
import io.github.magcargoj.clearcast.worker.FeedRefreshWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class OpmlImportState(
    val isImporting: Boolean = false,
    val completed: Int = 0,
    val total: Int = 0,
    val summary: OpmlImportSummary? = null
)

class ClearCastViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as ClearCastApp
    private val repository = app.podcastRepository
    private val settingsRepo = app.settingsRepository

    val playbackController = PlaybackController(application).apply { connect() }

    val settings: StateFlow<UserSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    val podcasts: StateFlow<List<PodcastWithStats>> = repository.observePodcasts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allEpisodes: StateFlow<List<EpisodeWithPodcast>> = repository.observeAllEpisodes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val queue: StateFlow<List<EpisodeWithPodcast>> = repository.observeQueue()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playbackState: StateFlow<PlaybackUiState> = playbackController.state

    val activeEpisode: StateFlow<EpisodeWithPodcast?> = combine(
        allEpisodes,
        playbackState,
        settings
    ) { episodes, pState, userSettings ->
        val id = pState.activeEpisodeId ?: userSettings.activeEpisodeId
        episodes.firstOrNull { it.episode.id == id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _searchResults = MutableStateFlow<List<PodcastSearchResult>>(emptyList())
    val searchResults: StateFlow<List<PodcastSearchResult>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _subscribingFeedUrl = MutableStateFlow<String?>(null)
    val subscribingFeedUrl: StateFlow<String?> = _subscribingFeedUrl.asStateFlow()

    private val _opmlState = MutableStateFlow(OpmlImportState())
    val opmlState: StateFlow<OpmlImportState> = _opmlState.asStateFlow()

    private val _storageBytes = MutableStateFlow(0L)
    val storageBytes: StateFlow<Long> = _storageBytes.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    init {
        refreshStorageUsage()
    }

    override fun onCleared() {
        playbackController.release()
        super.onCleared()
    }

    fun refreshStorageUsage() {
        viewModelScope.launch {
            _storageBytes.value = repository.calculateDownloadedStorageBytes()
        }
    }

    fun searchPodcasts(query: String) {
        viewModelScope.launch {
            _isSearching.value = true
            try {
                _searchResults.value = repository.searchPodcasts(query)
            } catch (e: Exception) {
                _messages.tryEmit("Search failed: ${e.message ?: "check internet"}")
            } finally {
                _isSearching.value = false
            }
        }
    }

    fun subscribeByUrl(feedUrl: String, downloadLatest: Boolean = true, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _subscribingFeedUrl.value = feedUrl
            val res = repository.subscribe(feedUrl, downloadLatest)
            _subscribingFeedUrl.value = null
            res.onSuccess { podcast ->
                _messages.tryEmit("Subscribed to ${podcast.title}")
                onSuccess()
            }.onFailure { err ->
                _messages.tryEmit("Could not subscribe: ${err.message ?: "invalid feed"}")
            }
        }
    }

    fun importOpmlFromUri(uri: Uri) {
        viewModelScope.launch {
            _opmlState.value = OpmlImportState(isImporting = true)
            try {
                val summary = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { stream ->
                        repository.importOpml(stream) { done, total ->
                            _opmlState.value = OpmlImportState(
                                isImporting = true,
                                completed = done,
                                total = total
                            )
                        }
                    } ?: throw IllegalStateException("Could not open selected file")
                }
                _opmlState.value = OpmlImportState(
                    isImporting = false,
                    completed = summary.totalFound,
                    total = summary.totalFound,
                    summary = summary
                )
                _messages.tryEmit(
                    "Imported ${summary.newlySubscribed} new shows (${summary.alreadySubscribed} already added)"
                )
            } catch (e: Exception) {
                _opmlState.value = OpmlImportState(isImporting = false)
                _messages.tryEmit("OPML import failed: ${e.message ?: "invalid file"}")
            }
        }
    }

    fun exportOpmlToUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val xml = repository.exportOpml()
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(xml.toByteArray(Charsets.UTF_8))
                    }
                }
                _messages.tryEmit("Subscriptions exported to OPML")
            } catch (e: Exception) {
                _messages.tryEmit("Export failed: ${e.message}")
            }
        }
    }

    fun refreshAllFeeds() {
        viewModelScope.launch {
            if (_isRefreshing.value) return@launch
            _isRefreshing.value = true
            try {
                val newCount = repository.refreshAllFeeds()
                refreshStorageUsage()
                _messages.tryEmit(
                    if (newCount > 0) "Found $newCount new episode${if (newCount == 1) "" else "s"}"
                    else "All feeds up to date"
                )
            } catch (e: Exception) {
                _messages.tryEmit("Refresh error: ${e.message}")
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun refreshSinglePodcast(podcastId: Long) {
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                val newCount = repository.refreshPodcast(podcastId)
                _messages.tryEmit(
                    if (newCount > 0) "Found $newCount new episode${if (newCount == 1) "" else "s"}"
                    else "No new episodes"
                )
            } catch (e: Exception) {
                _messages.tryEmit("Refresh failed: ${e.message}")
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    // --- Playback controls ---

    fun playEpisode(episodeId: Long) {
        playbackController.playEpisode(episodeId, autoPlay = true)
    }

    fun togglePlayPause() {
        val currentId = activeEpisode.value?.episode?.id
        if (currentId == null) {
            val firstQueued = queue.value.firstOrNull()?.episode?.id
            if (firstQueued != null) {
                playbackController.playEpisode(firstQueued, autoPlay = true)
            }
        } else {
            playbackController.togglePlayPause()
        }
    }

    fun skipBack60s() = playbackController.skipBack60s()
    fun skipForward60s() = playbackController.skipForward60s()
    fun seekTo(ms: Long) = playbackController.seekTo(ms)

    fun setSpeed(speed: Float, applyToCurrentPodcastOnly: Boolean) {
        val normalized = PlaybackMath.normalizeSpeed(speed)
        playbackController.setLivePlaybackSpeed(normalized)
        viewModelScope.launch {
            val currentPodcastId = activeEpisode.value?.episode?.podcastId
            if (applyToCurrentPodcastOnly && currentPodcastId != null) {
                repository.setPodcastSpeedOverride(currentPodcastId, normalized)
            } else {
                settingsRepo.setGlobalPlaybackSpeed(normalized)
                if (currentPodcastId != null) {
                    repository.setPodcastSpeedOverride(currentPodcastId, null)
                }
            }
        }
    }

    fun clearPodcastSpeedOverride(podcastId: Long) {
        viewModelScope.launch {
            repository.setPodcastSpeedOverride(podcastId, null)
            playbackController.setLivePlaybackSpeed(settings.value.globalPlaybackSpeed)
        }
    }

    fun setTrimSilence(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setTrimSilenceEnabled(enabled) }
    }

    fun setVolumeBoost(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setVolumeBoostEnabled(enabled) }
    }

    fun finishCurrentEpisodeAndPlayNext() {
        playbackController.markCurrentPlayedAndNext()
        viewModelScope.launch { refreshStorageUsage() }
    }

    // --- Episode & Download actions ---

    fun downloadEpisode(episodeId: Long) {
        viewModelScope.launch {
            repository.enqueueDownload(episodeId, isAutoDownload = false)
        }
    }

    fun cancelDownload(episodeId: Long) {
        viewModelScope.launch {
            repository.cancelDownload(episodeId)
            refreshStorageUsage()
        }
    }

    fun deleteDownload(episodeId: Long) {
        viewModelScope.launch {
            repository.deleteDownload(episodeId)
            refreshStorageUsage()
            _messages.tryEmit("Download deleted")
        }
    }

    fun markEpisodePlayed(episodeId: Long) {
        viewModelScope.launch {
            if (activeEpisode.value?.episode?.id == episodeId) {
                playbackController.markCurrentPlayedAndNext()
            } else {
                repository.markEpisodeFinished(episodeId)
            }
            refreshStorageUsage()
        }
    }

    fun markEpisodeUnplayed(episodeId: Long) {
        viewModelScope.launch {
            repository.markEpisodeUnplayed(episodeId)
        }
    }

    // --- Queue & Sort actions ---

    fun setSort(field: SortField, direction: SortDirection) {
        viewModelScope.launch { settingsRepo.setSort(field, direction) }
    }

    fun playNext(episodeId: Long) {
        viewModelScope.launch {
            repository.playNext(episodeId, activeEpisode.value?.episode?.id)
            _messages.tryEmit("Added to Play Next")
        }
    }

    fun addToQueueEnd(episodeId: Long) {
        viewModelScope.launch {
            repository.addToQueueEnd(episodeId)
            _messages.tryEmit("Added to Queue")
        }
    }

    fun removeFromQueue(episodeId: Long) {
        viewModelScope.launch { repository.removeFromQueue(episodeId) }
    }

    fun clearQueue() {
        viewModelScope.launch {
            repository.clearQueue(keepActiveEpisodeId = activeEpisode.value?.episode?.id)
            _messages.tryEmit("Queue cleared")
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        viewModelScope.launch { repository.moveQueueItem(fromIndex, toIndex) }
    }

    fun queueSortedEpisodes(episodes: List<EpisodeWithPodcast>, replaceExisting: Boolean) {
        viewModelScope.launch {
            val ids = episodes.map { it.episode.id }
            if (ids.isEmpty()) return@launch
            repository.queueSortedEpisodes(
                sortedEpisodeIds = ids,
                replaceExisting = replaceExisting,
                activeEpisodeId = activeEpisode.value?.episode?.id
            )
            val action = if (replaceExisting) "Replaced queue with" else "Added"
            _messages.tryEmit("$action ${ids.size} episode${if (ids.size == 1) "" else "s"}")
        }
    }

    // --- Podcast & Settings actions ---

    fun setPodcastAutoDownload(podcastId: Long, enabled: Boolean) {
        viewModelScope.launch { repository.setPodcastAutoDownload(podcastId, enabled) }
    }

    fun unsubscribe(podcastId: Long, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.unsubscribe(podcastId)
            refreshStorageUsage()
            _messages.tryEmit("Unsubscribed")
            onDone()
        }
    }

    fun setAutoDownloadNewEpisodes(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoDownloadNewEpisodes(enabled) }
    }

    fun setDownloadOnWifiOnly(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setDownloadOnWifiOnly(enabled)
            FeedRefreshWorker.schedule(app, enabled)
        }
    }

    fun setAutoDeleteAfterListening(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoDeleteAfterListening(enabled) }
    }

    fun setSteeringWheelSeeksMinute(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setSteeringWheelSeeksMinute(enabled) }
    }
}
