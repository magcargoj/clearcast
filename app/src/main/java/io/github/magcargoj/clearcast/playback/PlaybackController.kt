package io.github.magcargoj.clearcast.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import io.github.magcargoj.clearcast.domain.PlaybackMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackUiState(
    val activeEpisodeId: Long? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.00f
)

class PlaybackController(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaController: MediaController? = null
    private var positionTickerJob: Job? = null

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    fun connect() {
        if (mediaController != null) return
        scope.launch {
            runCatching {
                val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
                val controller = MediaController.Builder(context, token).buildAsync().await()
                mediaController = controller
                controller.addListener(controllerListener)
                syncFromPlayer(controller)
                startTicker()
            }
        }
    }

    fun release() {
        positionTickerJob?.cancel()
        mediaController?.removeListener(controllerListener)
        mediaController?.release()
        mediaController = null
    }

    private val controllerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            syncFromPlayer(player)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            mediaController?.let { syncFromPlayer(it) }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            mediaController?.let { syncFromPlayer(it) }
        }
    }

    private fun syncFromPlayer(player: Player) {
        val epId = player.currentMediaItem?.mediaId?.toLongOrNull()
        _state.update { prev ->
            prev.copy(
                activeEpisodeId = epId ?: prev.activeEpisodeId,
                isPlaying = player.isPlaying,
                isBuffering = player.playbackState == Player.STATE_BUFFERING,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = player.duration.takeIf { it > 0L } ?: prev.durationMs,
                playbackSpeed = PlaybackMath.normalizeSpeed(player.playbackParameters.speed)
            )
        }
    }

    private fun startTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = scope.launch {
            while (isActive) {
                val c = mediaController
                if (c != null && (c.isPlaying || c.playbackState == Player.STATE_BUFFERING)) {
                    syncFromPlayer(c)
                }
                delay(300L)
            }
        }
    }

    fun playEpisode(episodeId: Long, autoPlay: Boolean = true) {
        scope.launch {
            val c = ensureConnected() ?: return@launch
            val args = Bundle().apply {
                putLong(PlaybackService.ARG_EPISODE_ID, episodeId)
                putBoolean(PlaybackService.ARG_AUTO_PLAY, autoPlay)
            }
            c.sendCustomCommand(SessionCommand(PlaybackService.CMD_PLAY_EPISODE, Bundle.EMPTY), args)
        }
    }

    fun togglePlayPause() {
        val c = mediaController ?: return
        if (c.isPlaying) {
            c.pause()
        } else {
            if (c.playbackState == Player.STATE_IDLE) {
                c.prepare()
            }
            c.play()
        }
    }

    fun skipBack60s() {
        scope.launch {
            val c = ensureConnected() ?: return@launch
            c.sendCustomCommand(
                SessionCommand(PlaybackService.CMD_SKIP_BACK_60, Bundle.EMPTY),
                Bundle.EMPTY
            )
            delay(50L)
            syncFromPlayer(c)
        }
    }

    fun skipForward60s() {
        scope.launch {
            val c = ensureConnected() ?: return@launch
            c.sendCustomCommand(
                SessionCommand(PlaybackService.CMD_SKIP_FORWARD_60, Bundle.EMPTY),
                Bundle.EMPTY
            )
            delay(50L)
            syncFromPlayer(c)
        }
    }

    fun seekTo(positionMs: Long) {
        val c = mediaController ?: return
        c.seekTo(positionMs.coerceAtLeast(0L))
        syncFromPlayer(c)
    }

    fun setLivePlaybackSpeed(speed: Float) {
        val c = mediaController ?: return
        val normalized = PlaybackMath.normalizeSpeed(speed)
        c.setPlaybackParameters(PlaybackParameters(normalized, 1.0f))
        syncFromPlayer(c)
    }

    fun markCurrentPlayedAndNext() {
        scope.launch {
            val c = ensureConnected() ?: return@launch
            c.sendCustomCommand(
                SessionCommand(PlaybackService.CMD_MARK_PLAYED_AND_NEXT, Bundle.EMPTY),
                Bundle.EMPTY
            )
        }
    }

    private suspend fun ensureConnected(): MediaController? {
        mediaController?.let { return it }
        return runCatching {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val controller = MediaController.Builder(context, token).buildAsync().await()
            mediaController = controller
            controller.addListener(controllerListener)
            syncFromPlayer(controller)
            startTicker()
            controller
        }.getOrNull()
    }
}
