package io.github.magcargoj.clearcast.playback

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.magcargoj.clearcast.ClearCastApp
import io.github.magcargoj.clearcast.MainActivity
import io.github.magcargoj.clearcast.R
import io.github.magcargoj.clearcast.data.db.DownloadStatus
import io.github.magcargoj.clearcast.data.db.EpisodeWithPodcast
import io.github.magcargoj.clearcast.domain.PlaybackMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var exoPlayer: ExoPlayer
    private lateinit var mediaSession: MediaSession
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var progressSaveJob: Job? = null

    @Volatile
    private var currentEpisodeId: Long? = null

    @Volatile
    private var steeringWheelSeeksMinute: Boolean = true

    private val app: ClearCastApp
        get() = applicationContext as ClearCastApp

    override fun onCreate() {
        super.onCreate()

        val httpFactory = OkHttpDataSource.Factory(app.okHttpClient)
            .setUserAgent("ClearCast/1.0 (Android Podcast Player)")
        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()

        exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(PlaybackMath.SKIP_INCREMENT_MS)
            .setSeekForwardIncrementMs(PlaybackMath.SKIP_INCREMENT_MS)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        exoPlayer.addListener(playerListener)

        val carPlayer = CarFriendlyForwardingPlayer(exoPlayer)

        val skipBackButton = CommandButton.Builder(CommandButton.ICON_SKIP_BACK)
            .setDisplayName("Back 1 min")
            .setCustomIconResId(R.drawable.ic_replay_60)
            .setSessionCommand(SessionCommand(CMD_SKIP_BACK_60, Bundle.EMPTY))
            .build()

        val skipForwardButton = CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD)
            .setDisplayName("Forward 1 min")
            .setCustomIconResId(R.drawable.ic_forward_60)
            .setSessionCommand(SessionCommand(CMD_SKIP_FORWARD_60, Bundle.EMPTY))
            .build()

        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, carPlayer)
            .setSessionActivity(openAppIntent)
            .setCallback(sessionCallback)
            .setCustomLayout(listOf(skipBackButton, skipForwardButton))
            .build()

        // Observe settings live so speed, trim silence, volume boost, and steering-wheel behavior stay synced
        serviceScope.launch {
            app.settingsRepository.settingsFlow.collectLatest { settings ->
                steeringWheelSeeksMinute = settings.steeringWheelSeeksMinute
                exoPlayer.skipSilenceEnabled = settings.trimSilenceEnabled
                applyVolumeBoost(settings.volumeBoostEnabled)
                applyEffectiveSpeedForCurrentEpisode(settings.globalPlaybackSpeed)
            }
        }

        // Restore last active episode (paused) so Bluetooth Play works immediately in the car
        serviceScope.launch {
            val settings = app.settingsRepository.getSettings()
            val lastId = settings.activeEpisodeId
            if (lastId != null && exoPlayer.mediaItemCount == 0) {
                loadEpisode(lastId, autoPlay = false)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession.player
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        persistCurrentPositionBlocking()
        progressSaveJob?.cancel()
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        mediaSession.release()
        exoPlayer.removeListener(playerListener)
        exoPlayer.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    private val sessionCallback = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(CMD_SKIP_BACK_60, Bundle.EMPTY))
                .add(SessionCommand(CMD_SKIP_FORWARD_60, Bundle.EMPTY))
                .add(SessionCommand(CMD_PLAY_EPISODE, Bundle.EMPTY))
                .add(SessionCommand(CMD_MARK_PLAYED_AND_NEXT, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                CMD_SKIP_BACK_60 -> {
                    seekBy(-PlaybackMath.SKIP_INCREMENT_MS)
                }
                CMD_SKIP_FORWARD_60 -> {
                    seekBy(PlaybackMath.SKIP_INCREMENT_MS)
                }
                CMD_PLAY_EPISODE -> {
                    val episodeId = args.getLong(ARG_EPISODE_ID, -1L)
                    val autoPlay = args.getBoolean(ARG_AUTO_PLAY, true)
                    if (episodeId > 0L) {
                        serviceScope.launch {
                            loadEpisode(episodeId, autoPlay = autoPlay)
                        }
                    }
                }
                CMD_MARK_PLAYED_AND_NEXT -> {
                    serviceScope.launch {
                        handleCurrentEpisodeFinished(autoPlayNext = exoPlayer.isPlaying)
                    }
                }
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    private inner class CarFriendlyForwardingPlayer(player: Player) : ForwardingPlayer(player) {
        override fun getAvailableCommands(): Player.Commands {
            return super.getAvailableCommands().buildUpon()
                .add(COMMAND_SEEK_BACK)
                .add(COMMAND_SEEK_FORWARD)
                .add(COMMAND_SEEK_TO_NEXT)
                .add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(COMMAND_SEEK_TO_PREVIOUS)
                .add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .build()
        }

        override fun seekBack() {
            seekBy(-PlaybackMath.SKIP_INCREMENT_MS)
        }

        override fun seekForward() {
            seekBy(PlaybackMath.SKIP_INCREMENT_MS)
        }

        override fun seekToNext() {
            if (steeringWheelSeeksMinute) {
                seekBy(PlaybackMath.SKIP_INCREMENT_MS)
            } else {
                serviceScope.launch { playNextInQueue() }
            }
        }

        override fun seekToNextMediaItem() {
            seekToNext()
        }

        override fun seekToPrevious() {
            if (steeringWheelSeeksMinute) {
                seekBy(-PlaybackMath.SKIP_INCREMENT_MS)
            } else {
                seekTo(0L)
            }
        }

        override fun seekToPreviousMediaItem() {
            seekToPrevious()
        }
    }

    private fun seekBy(deltaMs: Long) {
        val duration = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, duration)
        exoPlayer.seekTo(target)
        persistCurrentPositionAsync()
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                startProgressSaver()
            } else {
                stopProgressSaver()
                persistCurrentPositionAsync()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> {
                    val epId = currentEpisodeId ?: return
                    val duration = exoPlayer.duration
                    if (duration > 0L) {
                        serviceScope.launch(Dispatchers.IO) {
                            app.database.episodeDao().updateDuration(epId, duration)
                        }
                    }
                }
                Player.STATE_ENDED -> {
                    serviceScope.launch {
                        handleCurrentEpisodeFinished(autoPlayNext = true)
                    }
                }
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            serviceScope.launch {
                val settings = app.settingsRepository.getSettings()
                applyVolumeBoost(settings.volumeBoostEnabled)
            }
        }
    }

    private suspend fun loadEpisode(episodeId: Long, autoPlay: Boolean) {
        persistCurrentPositionSync()

        val epWithPodcast = withContext(Dispatchers.IO) {
            app.database.episodeDao().getByIdWithPodcast(episodeId)
        } ?: return

        val settings = app.settingsRepository.getSettings()
        currentEpisodeId = episodeId
        app.settingsRepository.setActiveEpisodeId(episodeId)
        app.podcastRepository.ensureInQueueTop(episodeId)

        val mediaItem = buildMediaItem(epWithPodcast)
        val effectiveSpeed = PlaybackMath.normalizeSpeed(
            epWithPodcast.podcastSpeedOverride ?: settings.globalPlaybackSpeed
        )

        val startPos = if (epWithPodcast.episode.isPlayed) {
            0L
        } else {
            epWithPodcast.episode.positionMs.coerceAtLeast(0L)
        }

        exoPlayer.setMediaItem(mediaItem, startPos)
        exoPlayer.setPlaybackParameters(PlaybackParameters(effectiveSpeed, 1.0f))
        exoPlayer.skipSilenceEnabled = settings.trimSilenceEnabled
        applyVolumeBoost(settings.volumeBoostEnabled)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = autoPlay
    }

    private fun buildMediaItem(item: EpisodeWithPodcast): MediaItem {
        val ep = item.episode
        val localFile = ep.localFilePath?.takeIf { it.isNotBlank() }?.let { File(it) }
        val playUri = if (ep.downloadStatus == DownloadStatus.DOWNLOADED &&
            localFile != null &&
            localFile.exists()
        ) {
            Uri.fromFile(localFile)
        } else {
            Uri.parse(ep.audioUrl)
        }

        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(ep.title)
            .setArtist(item.podcastTitle)
            .setAlbumTitle(item.podcastTitle)
            .setSubtitle(item.podcastAuthor)
            .setDisplayTitle(ep.title)

        // Prioritize individual episode artwork (RSS URL -> local extracted ID3 bytes -> show URL)
        val rssArt = ep.imageUrl?.takeIf { it.isNotBlank() }
        val localArtFile = ep.localArtworkPath?.takeIf { it.isNotBlank() }?.let { File(it) }
        when {
            rssArt != null -> metadataBuilder.setArtworkUri(Uri.parse(rssArt))
            localArtFile != null && localArtFile.exists() -> {
                runCatching {
                    metadataBuilder.setArtworkData(
                        localArtFile.readBytes(),
                        MediaMetadata.PICTURE_TYPE_FRONT_COVER
                    )
                }
            }
            !item.podcastImageUrl.isNullOrBlank() -> {
                metadataBuilder.setArtworkUri(Uri.parse(item.podcastImageUrl))
            }
        }

        return MediaItem.Builder()
            .setMediaId(ep.id.toString())
            .setUri(playUri)
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    private suspend fun handleCurrentEpisodeFinished(autoPlayNext: Boolean) {
        val finishedId = currentEpisodeId ?: return
        exoPlayer.stop()
        exoPlayer.clearMediaItems()

        val nextEpisodeId = app.podcastRepository.markEpisodeFinished(finishedId)
        if (nextEpisodeId != null) {
            loadEpisode(nextEpisodeId, autoPlay = autoPlayNext)
        } else {
            currentEpisodeId = null
            app.settingsRepository.setActiveEpisodeId(null)
        }
    }

    private suspend fun playNextInQueue() {
        persistCurrentPositionSync()
        val currentId = currentEpisodeId
        val queued = withContext(Dispatchers.IO) {
            app.database.queueDao().getQueuedEpisodeIds()
        }
        val nextId = queued.firstOrNull { it != currentId }
        if (nextId != null) {
            loadEpisode(nextId, autoPlay = true)
        }
    }

    private suspend fun applyEffectiveSpeedForCurrentEpisode(globalSpeed: Float) {
        val epId = currentEpisodeId
        val speed = if (epId != null) {
            val ep = withContext(Dispatchers.IO) {
                app.database.episodeDao().getByIdWithPodcast(epId)
            }
            PlaybackMath.normalizeSpeed(ep?.podcastSpeedOverride ?: globalSpeed)
        } else {
            PlaybackMath.normalizeSpeed(globalSpeed)
        }
        exoPlayer.setPlaybackParameters(PlaybackParameters(speed, 1.0f))
    }

    private fun applyVolumeBoost(enabled: Boolean) {
        val sessionId = exoPlayer.audioSessionId
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId <= 0) return
        runCatching {
            if (enabled) {
                if (loudnessEnhancer == null) {
                    loudnessEnhancer = LoudnessEnhancer(sessionId)
                }
                loudnessEnhancer?.setTargetGain(650) // +6.5 dB voice boost for car road noise
                loudnessEnhancer?.enabled = true
            } else {
                loudnessEnhancer?.enabled = false
            }
        }
    }

    private fun startProgressSaver() {
        progressSaveJob?.cancel()
        progressSaveJob = serviceScope.launch {
            while (isActive) {
                delay(4_000L)
                persistCurrentPositionSync()
            }
        }
    }

    private fun stopProgressSaver() {
        progressSaveJob?.cancel()
        progressSaveJob = null
    }

    private fun persistCurrentPositionAsync() {
        val epId = currentEpisodeId ?: return
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        serviceScope.launch(Dispatchers.IO) {
            app.database.episodeDao().updatePosition(epId, pos)
        }
    }

    private suspend fun persistCurrentPositionSync() {
        val epId = currentEpisodeId ?: return
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        withContext(Dispatchers.IO) {
            app.database.episodeDao().updatePosition(epId, pos)
        }
    }

    private fun persistCurrentPositionBlocking() {
        val epId = currentEpisodeId ?: return
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        app.applicationScope.launch(Dispatchers.IO) {
            app.database.episodeDao().updatePosition(epId, pos)
        }
    }

    companion object {
        const val CMD_SKIP_BACK_60 = "io.github.magcargoj.clearcast.SKIP_BACK_60"
        const val CMD_SKIP_FORWARD_60 = "io.github.magcargoj.clearcast.SKIP_FORWARD_60"
        const val CMD_PLAY_EPISODE = "io.github.magcargoj.clearcast.PLAY_EPISODE"
        const val CMD_MARK_PLAYED_AND_NEXT = "io.github.magcargoj.clearcast.MARK_PLAYED_AND_NEXT"
        const val ARG_EPISODE_ID = "episode_id"
        const val ARG_AUTO_PLAY = "auto_play"
    }
}
