package io.github.magcargoj.clearcast.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.magcargoj.clearcast.data.db.DownloadStatus
import io.github.magcargoj.clearcast.data.db.EpisodeWithPodcast
import io.github.magcargoj.clearcast.data.prefs.UserSettings
import io.github.magcargoj.clearcast.domain.PlaybackMath
import io.github.magcargoj.clearcast.playback.PlaybackUiState
import io.github.magcargoj.clearcast.ui.components.ClickableShowNotesText
import io.github.magcargoj.clearcast.ui.components.EpisodeArtwork
import io.github.magcargoj.clearcast.ui.components.formatPubDate
import io.github.magcargoj.clearcast.ui.theme.CarPlayerColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    activeEpisode: EpisodeWithPodcast?,
    playbackState: PlaybackUiState,
    queue: List<EpisodeWithPodcast>,
    settings: UserSettings,
    onTogglePlayPause: () -> Unit,
    onSkipBack60s: () -> Unit,
    onSkipForward60s: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSetSpeed: (Float, Boolean) -> Unit,
    onSetTrimSilence: (Boolean) -> Unit,
    onSetVolumeBoost: (Boolean) -> Unit,
    onFinishCurrentAndNext: () -> Unit,
    onPlayQueuedEpisode: (Long) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveFromQueue: (Long) -> Unit,
    onClearQueue: () -> Unit,
    onInspectEpisode: (Long) -> Unit,
    onBrowseShows: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }

    val effectiveSpeed = PlaybackMath.normalizeSpeed(
        activeEpisode?.podcastSpeedOverride ?: settings.globalPlaybackSpeed
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CarPlayerColors.Background)
            .statusBarsPadding()
    ) {
        if (activeEpisode == null) {
            EmptyPlayerState(
                queueCount = queue.size,
                onPlayFirstQueued = {
                    queue.firstOrNull()?.let { onPlayQueuedEpisode(it.episode.id) }
                },
                onBrowseShows = onBrowseShows
            )
        } else {
            val ep = activeEpisode.episode
            val durationMs = maxOf(playbackState.durationMs, ep.durationMs, 1L)
            val livePositionMs = if (playbackState.activeEpisodeId == ep.id) {
                playbackState.positionMs
            } else {
                ep.positionMs
            }

            var isScrubbing by remember { mutableStateOf(false) }
            var scrubFraction by remember { mutableFloatStateOf(0f) }

            val displayedPositionMs = if (isScrubbing) {
                (scrubFraction * durationMs).toLong()
            } else {
                livePositionMs.coerceIn(0L, durationMs)
            }
            val remainingRawMs = (durationMs - displayedPositionMs).coerceAtLeast(0L)
            val remainingAdjustedMs = PlaybackMath.adjustForSpeed(remainingRawMs, effectiveSpeed)
            val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
            val coroutineScope = rememberCoroutineScope()

            // Back swipe from Notes page smoothly returns to Player page
            BackHandler(enabled = pagerState.currentPage == 1) {
                coroutineScope.launch { pagerState.animateScrollToPage(0) }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 12.dp, bottom = 10.dp)
            ) {
                // Top Header Bar: Status | Swipeable Player/Notes Toggle | Up Next
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = CarPlayerColors.Surface,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = if (ep.downloadStatus == DownloadStatus.DOWNLOADED) "OFFLINE" else "STREAM",
                            color = if (ep.downloadStatus == DownloadStatus.DOWNLOADED) {
                                CarPlayerColors.DownloadedGreen
                            } else {
                                CarPlayerColors.Accent
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    // Player <-> Notes pill indicator (supports both swipe and tap)
                    Surface(
                        color = CarPlayerColors.Surface,
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(modifier = Modifier.padding(3.dp)) {
                            listOf("Player", "Notes").forEachIndexed { idx, label ->
                                val selected = pagerState.currentPage == idx
                                Surface(
                                    onClick = {
                                        coroutineScope.launch { pagerState.animateScrollToPage(idx) }
                                    },
                                    color = if (selected) CarPlayerColors.SurfaceElevated else Color.Transparent,
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) CarPlayerColors.TextPrimary else CarPlayerColors.TextSecondary,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        color = CarPlayerColors.Surface,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.clickable { showQueueSheet = true }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = "Up Next Queue",
                                tint = CarPlayerColors.Accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "${queue.size}",
                                color = CarPlayerColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Swipeable Pager: Page 0 = Car-First Player, Page 1 = Interactive Show Notes with Timestamps
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) { page ->
                    if (page == 0) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            // Individual Episode Artwork (falls back to show artwork)
                            Box(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                EpisodeArtwork(
                                    model = activeEpisode.effectiveArtworkModel,
                                    contentDescription = ep.title,
                                    size = 260.dp,
                                    cornerRadius = 20.dp,
                                    modifier = Modifier
                                        .widthIn(max = 280.dp)
                                        .aspectRatio(1f)
                                )
                            }

                            // Title + Show (tap or swipe left to view show notes & timestamps)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        coroutineScope.launch { pagerState.animateScrollToPage(1) }
                                    }
                                    .padding(vertical = 4.dp)
                            ) {
                                Text(
                                    text = ep.title,
                                    color = CarPlayerColors.TextPrimary,
                                    fontSize = 21.sp,
                                    lineHeight = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = activeEpisode.podcastTitle,
                                    color = CarPlayerColors.TextSecondary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }

                            Spacer(Modifier.height(8.dp))

                            // Scrubber + Monospace Timestamps
                            Column(modifier = Modifier.fillMaxWidth()) {
                                val progress = (displayedPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                                Slider(
                                    value = progress,
                                    onValueChange = { frac ->
                                        isScrubbing = true
                                        scrubFraction = frac
                                    },
                                    onValueChangeFinished = {
                                        isScrubbing = false
                                        onSeekTo((scrubFraction * durationMs).toLong())
                                    },
                                    colors = SliderDefaults.colors(
                                        thumbColor = CarPlayerColors.Accent,
                                        activeTrackColor = CarPlayerColors.Accent,
                                        inactiveTrackColor = CarPlayerColors.SurfaceElevated
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = PlaybackMath.formatTimestamp(displayedPositionMs),
                                        color = CarPlayerColors.TextPrimary,
                                        fontSize = 14.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    val remainingLabel = if (effectiveSpeed != 1.0f) {
                                        "-${PlaybackMath.formatTimestamp(remainingAdjustedMs)} (${PlaybackMath.formatSpeed(effectiveSpeed)})"
                                    } else {
                                        "-${PlaybackMath.formatTimestamp(remainingRawMs)}"
                                    }
                                    Text(
                                        text = remainingLabel,
                                        color = CarPlayerColors.TextSecondary,
                                        fontSize = 14.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            Spacer(Modifier.height(10.dp))

                            // MASSIVE CAR-FRIENDLY PRIMARY TRANSPORT ROW: -1m | PLAY/PAUSE | +1m
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CarSkipButton(
                                    label = "-1m",
                                    isForward = false,
                                    onClick = onSkipBack60s
                                )

                                Surface(
                                    onClick = onTogglePlayPause,
                                    shape = CircleShape,
                                    color = CarPlayerColors.Accent,
                                    shadowElevation = 8.dp,
                                    modifier = Modifier.size(106.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (playbackState.isBuffering) {
                                            CircularProgressIndicator(
                                                color = CarPlayerColors.OnAccent,
                                                strokeWidth = 4.dp,
                                                modifier = Modifier.size(44.dp)
                                            )
                                        } else {
                                            Icon(
                                                imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                                                tint = CarPlayerColors.OnAccent,
                                                modifier = Modifier.size(58.dp)
                                            )
                                        }
                                    }
                                }

                                CarSkipButton(
                                    label = "+1m",
                                    isForward = true,
                                    onClick = onSkipForward60s
                                )
                            }

                            Spacer(Modifier.height(16.dp))

                            // CAR-FRIENDLY BOTTOM ACTION BAR (Large 60dp targets)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    onClick = { showSpeedSheet = true },
                                    shape = RoundedCornerShape(16.dp),
                                    color = CarPlayerColors.SurfaceElevated,
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .height(60.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(horizontal = 12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Speed,
                                            contentDescription = "Playback speed",
                                            tint = CarPlayerColors.Accent,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = PlaybackMath.formatSpeed(effectiveSpeed),
                                            color = CarPlayerColors.TextPrimary,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (settings.trimSilenceEnabled || settings.volumeBoostEnabled) {
                                            Spacer(Modifier.width(6.dp))
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(CarPlayerColors.DownloadedGreen)
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    onClick = onFinishCurrentAndNext,
                                    shape = RoundedCornerShape(16.dp),
                                    color = CarPlayerColors.SurfaceElevated,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(60.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(horizontal = 12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "Finish episode and play next",
                                            tint = CarPlayerColors.DownloadedGreen,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Done",
                                            color = CarPlayerColors.TextPrimary,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Page 1: Scrollable Episode Show Notes with Clickable Timestamps
                        val timestampCount = remember(ep.description) {
                            PlaybackMath.findTimestamps(ep.description).size
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 20.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = ep.title,
                                color = CarPlayerColors.TextPrimary,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            val dateStr = formatPubDate(ep.pubDateMs)
                            Text(
                                text = listOfNotNull(
                                    activeEpisode.podcastTitle,
                                    dateStr.takeIf { it.isNotEmpty() },
                                    PlaybackMath.formatDurationShort(durationMs).takeIf { it.isNotEmpty() }
                                ).joinToString(" · "),
                                color = CarPlayerColors.TextSecondary,
                                fontSize = 13.sp
                            )
                            if (timestampCount > 0) {
                                Spacer(Modifier.height(8.dp))
                                Surface(
                                    color = CarPlayerColors.SurfaceElevated,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = "Tap any timestamp below to jump right to that point",
                                        color = CarPlayerColors.Accent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            Spacer(Modifier.height(12.dp))
                            HorizontalDivider(color = CarPlayerColors.SurfaceElevated)
                            Spacer(Modifier.height(12.dp))

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                ClickableShowNotesText(
                                    text = ep.description,
                                    textColor = CarPlayerColors.TextPrimary.copy(alpha = 0.92f),
                                    linkColor = CarPlayerColors.Accent,
                                    onTimestampClick = { targetMs ->
                                        onSeekTo(targetMs)
                                    }
                                )
                                Spacer(Modifier.height(16.dp))
                            }

                            // Compact transport strip at bottom of Notes page
                            HorizontalDivider(color = CarPlayerColors.SurfaceElevated)
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = PlaybackMath.formatTimestamp(displayedPositionMs),
                                    color = CarPlayerColors.Accent,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    IconButton(onClick = onSkipBack60s) {
                                        Icon(Icons.Default.FastRewind, "Back 1m", tint = CarPlayerColors.TextPrimary)
                                    }
                                    Surface(
                                        onClick = onTogglePlayPause,
                                        shape = CircleShape,
                                        color = CarPlayerColors.Accent,
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                                                tint = CarPlayerColors.OnAccent,
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }
                                    }
                                    IconButton(onClick = onSkipForward60s) {
                                        Icon(Icons.Default.FastForward, "Forward 1m", tint = CarPlayerColors.TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSpeedSheet) {
        SpeedAndAudioSheet(
            currentSpeed = effectiveSpeed,
            hasPodcastOverride = activeEpisode?.podcastSpeedOverride != null,
            podcastTitle = activeEpisode?.podcastTitle,
            trimSilenceEnabled = settings.trimSilenceEnabled,
            volumeBoostEnabled = settings.volumeBoostEnabled,
            onSpeedChanged = onSetSpeed,
            onTrimSilenceChanged = onSetTrimSilence,
            onVolumeBoostChanged = onSetVolumeBoost,
            onDismiss = { showSpeedSheet = false }
        )
    }

    if (showQueueSheet) {
        UpNextBottomSheet(
            queue = queue,
            activeEpisodeId = activeEpisode?.episode?.id,
            effectiveSpeed = effectiveSpeed,
            onPlay = {
                onPlayQueuedEpisode(it)
                showQueueSheet = false
            },
            onMove = onMoveQueueItem,
            onRemove = onRemoveFromQueue,
            onClear = onClearQueue,
            onDismiss = { showQueueSheet = false }
        )
    }
}

@Composable
private fun CarSkipButton(
    label: String,
    isForward: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = CarPlayerColors.SurfaceElevated,
        modifier = Modifier.size(88.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = if (isForward) Icons.Default.FastForward else Icons.Default.FastRewind,
                contentDescription = if (isForward) "Skip forward 1 minute" else "Skip back 1 minute",
                tint = CarPlayerColors.TextPrimary,
                modifier = Modifier.size(34.dp)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                color = CarPlayerColors.Accent,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun EmptyPlayerState(
    queueCount: Int,
    onPlayFirstQueued: () -> Unit,
    onBrowseShows: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.Podcasts,
            contentDescription = null,
            tint = CarPlayerColors.Accent,
            modifier = Modifier.size(84.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Ready to Listen",
            color = CarPlayerColors.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Subscribe to podcasts or import your Pocket Casts OPML from the Shows tab.",
            color = CarPlayerColors.TextSecondary,
            fontSize = 15.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        if (queueCount > 0) {
            Button(
                onClick = onPlayFirstQueued,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CarPlayerColors.Accent,
                    contentColor = CarPlayerColors.OnAccent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
            ) {
                Text("Play Up Next ($queueCount)", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
        }
        Button(
            onClick = onBrowseShows,
            colors = ButtonDefaults.buttonColors(
                containerColor = CarPlayerColors.SurfaceElevated,
                contentColor = CarPlayerColors.TextPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Text("Go to Shows", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpeedAndAudioSheet(
    currentSpeed: Float,
    hasPodcastOverride: Boolean,
    podcastTitle: String?,
    trimSilenceEnabled: Boolean,
    volumeBoostEnabled: Boolean,
    onSpeedChanged: (Float, Boolean) -> Unit,
    onTrimSilenceChanged: (Boolean) -> Unit,
    onVolumeBoostChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var thisPodcastOnly by remember(hasPodcastOverride) { mutableStateOf(hasPodcastOverride) }
    var speed by remember(currentSpeed) { mutableFloatStateOf(PlaybackMath.normalizeSpeed(currentSpeed)) }

    val applySpeed: (Float) -> Unit = { newSpeed ->
        val norm = PlaybackMath.normalizeSpeed(newSpeed)
        speed = norm
        onSpeedChanged(norm, thisPodcastOnly)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CarPlayerColors.Surface,
        contentColor = CarPlayerColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "Speed & Audio",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = CarPlayerColors.TextPrimary
            )

            if (podcastTitle != null) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilterChip(
                        selected = !thisPodcastOnly,
                        onClick = {
                            thisPodcastOnly = false
                            onSpeedChanged(speed, false)
                        },
                        label = { Text("All podcasts") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CarPlayerColors.Accent,
                            selectedLabelColor = CarPlayerColors.OnAccent,
                            labelColor = CarPlayerColors.TextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = thisPodcastOnly,
                        onClick = {
                            thisPodcastOnly = true
                            onSpeedChanged(speed, true)
                        },
                        label = { Text("This show only", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CarPlayerColors.Accent,
                            selectedLabelColor = CarPlayerColors.OnAccent,
                            labelColor = CarPlayerColors.TextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // Large car-friendly -0.05x / readout / +0.05x
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    onClick = { applySpeed(PlaybackMath.stepSpeed(speed, -1)) },
                    shape = RoundedCornerShape(16.dp),
                    color = CarPlayerColors.SurfaceElevated,
                    modifier = Modifier.size(width = 88.dp, height = 56.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Slower 0.05x", tint = CarPlayerColors.TextPrimary)
                        Spacer(Modifier.width(2.dp))
                        Text("0.05", color = CarPlayerColors.TextPrimary, fontWeight = FontWeight.Bold)
                    }
                }

                Text(
                    text = String.format(java.util.Locale.US, "%.2fx", speed),
                    fontSize = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = CarPlayerColors.Accent,
                    fontFamily = FontFamily.Monospace
                )

                Surface(
                    onClick = { applySpeed(PlaybackMath.stepSpeed(speed, +1)) },
                    shape = RoundedCornerShape(16.dp),
                    color = CarPlayerColors.SurfaceElevated,
                    modifier = Modifier.size(width = 88.dp, height = 56.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Faster 0.05x", tint = CarPlayerColors.TextPrimary)
                        Spacer(Modifier.width(2.dp))
                        Text("0.05", color = CarPlayerColors.TextPrimary, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Snapped 0.05x Slider (0.50x to 3.00x = 50 steps)
            Slider(
                value = speed,
                onValueChange = { raw ->
                    val snapped = PlaybackMath.normalizeSpeed(raw)
                    if (snapped != speed) {
                        applySpeed(snapped)
                    }
                },
                valueRange = PlaybackMath.MIN_SPEED..PlaybackMath.MAX_SPEED,
                steps = ((PlaybackMath.MAX_SPEED - PlaybackMath.MIN_SPEED) / PlaybackMath.SPEED_STEP).roundToInt() - 1,
                colors = SliderDefaults.colors(
                    thumbColor = CarPlayerColors.Accent,
                    activeTrackColor = CarPlayerColors.Accent,
                    inactiveTrackColor = CarPlayerColors.SurfaceElevated
                )
            )

            Spacer(Modifier.height(8.dp))

            // Quick presets
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(1.00f, 1.25f, 1.50f, 1.75f, 2.00f, 2.25f, 2.50f).forEach { preset ->
                    val selected = PlaybackMath.normalizeSpeed(speed) == preset
                    FilterChip(
                        selected = selected,
                        onClick = { applySpeed(preset) },
                        label = {
                            Text(
                                text = PlaybackMath.formatSpeed(preset),
                                fontWeight = FontWeight.Bold
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CarPlayerColors.Accent,
                            selectedLabelColor = CarPlayerColors.OnAccent,
                            labelColor = CarPlayerColors.TextPrimary
                        )
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = CarPlayerColors.SurfaceElevated)
            Spacer(Modifier.height(12.dp))

            // Trim Silence
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.GraphicEq, contentDescription = null, tint = CarPlayerColors.Accent)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Trim Silence", fontWeight = FontWeight.SemiBold, color = CarPlayerColors.TextPrimary)
                        Text(
                            "Skips dead air automatically",
                            fontSize = 13.sp,
                            color = CarPlayerColors.TextSecondary
                        )
                    }
                }
                Switch(checked = trimSilenceEnabled, onCheckedChange = onTrimSilenceChanged)
            }

            Spacer(Modifier.height(12.dp))

            // Volume Boost
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = CarPlayerColors.Accent)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Volume Boost", fontWeight = FontWeight.SemiBold, color = CarPlayerColors.TextPrimary)
                        Text(
                            "Boosts voices over road noise",
                            fontSize = 13.sp,
                            color = CarPlayerColors.TextSecondary
                        )
                    }
                }
                Switch(checked = volumeBoostEnabled, onCheckedChange = onVolumeBoostChanged)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpNextBottomSheet(
    queue: List<EpisodeWithPodcast>,
    activeEpisodeId: Long?,
    effectiveSpeed: Float,
    onPlay: (Long) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (Long) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val totalRawMs = queue.sumOf { it.remainingMs }
    val totalAdjustedMs = PlaybackMath.adjustForSpeed(totalRawMs, effectiveSpeed)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CarPlayerColors.Surface,
        contentColor = CarPlayerColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Up Next", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = CarPlayerColors.TextPrimary)
                    val summary = buildString {
                        append("${queue.size} episode${if (queue.size == 1) "" else "s"}")
                        if (totalRawMs > 0L) {
                            append(" · ${PlaybackMath.formatDurationShort(totalRawMs)}")
                            if (effectiveSpeed != 1.0f) {
                                append(" (${PlaybackMath.formatDurationShort(totalAdjustedMs)} at ${PlaybackMath.formatSpeed(effectiveSpeed)})")
                            }
                        }
                    }
                    Text(summary, fontSize = 13.sp, color = CarPlayerColors.TextSecondary)
                }
                if (queue.size > 1) {
                    TextButton(onClick = onClear) {
                        Text("Clear", color = CarPlayerColors.Danger)
                    }
                }
            }

            HorizontalDivider(color = CarPlayerColors.SurfaceElevated)

            if (queue.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Queue is empty", color = CarPlayerColors.TextSecondary)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    itemsIndexed(queue, key = { _, it -> it.episode.id }) { idx, item ->
                        val isPlaying = item.episode.id == activeEpisodeId
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isPlaying) CarPlayerColors.SurfaceElevated else Color.Transparent)
                                .clickable { onPlay(item.episode.id) }
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            EpisodeArtwork(
                                model = item.effectiveArtworkModel,
                                contentDescription = item.episode.title,
                                size = 46.dp,
                                cornerRadius = 8.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.episode.title,
                                    color = if (isPlaying) CarPlayerColors.Accent else CarPlayerColors.TextPrimary,
                                    fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${item.podcastTitle} · ${PlaybackMath.formatDurationShort(item.remainingMs)}",
                                    color = CarPlayerColors.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (idx > 0) {
                                IconButton(onClick = { onMove(idx, idx - 1) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Default.ArrowUpward, "Move up", tint = CarPlayerColors.TextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (idx < queue.lastIndex) {
                                IconButton(onClick = { onMove(idx, idx + 1) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Default.ArrowDownward, "Move down", tint = CarPlayerColors.TextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                            IconButton(onClick = { onRemove(item.episode.id) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.Close, "Remove", tint = CarPlayerColors.TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MiniPlayerBar(
    episode: EpisodeWithPodcast,
    isPlaying: Boolean,
    onOpenPlayer: () -> Unit,
    onSkipBack60s: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipForward60s: () -> Unit
) {
    Surface(
        color = CarPlayerColors.Surface,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenPlayer)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            EpisodeArtwork(
                model = episode.effectiveArtworkModel,
                contentDescription = episode.episode.title,
                size = 48.dp,
                cornerRadius = 8.dp
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = episode.episode.title,
                    color = CarPlayerColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = episode.podcastTitle,
                    color = CarPlayerColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onSkipBack60s, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Default.FastRewind, "Back 1m", tint = CarPlayerColors.TextPrimary)
            }
            Surface(
                onClick = onTogglePlayPause,
                shape = CircleShape,
                color = CarPlayerColors.Accent,
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = CarPlayerColors.OnAccent,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            IconButton(onClick = onSkipForward60s, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Default.FastForward, "Forward 1m", tint = CarPlayerColors.TextPrimary)
            }
        }
    }
}
