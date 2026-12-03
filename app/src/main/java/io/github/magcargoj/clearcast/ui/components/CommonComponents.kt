package io.github.magcargoj.clearcast.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.github.magcargoj.clearcast.data.db.DownloadStatus
import io.github.magcargoj.clearcast.data.db.EpisodeWithPodcast
import io.github.magcargoj.clearcast.domain.PlaybackMath
import io.github.magcargoj.clearcast.ui.theme.CarPlayerColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val shortDateFormat = SimpleDateFormat("MMM d", Locale.US)
private val fullDateFormat = SimpleDateFormat("MMM d, yyyy", Locale.US)

fun formatPubDate(pubDateMs: Long): String {
    if (pubDateMs <= 0L) return ""
    val now = System.currentTimeMillis()
    val oneYearMs = 365L * 24 * 60 * 60 * 1000
    return if (now - pubDateMs < oneYearMs) {
        shortDateFormat.format(Date(pubDateMs)).uppercase(Locale.US)
    } else {
        fullDateFormat.format(Date(pubDateMs)).uppercase(Locale.US)
    }
}

fun formatStorageSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}

@Composable
fun EpisodeArtwork(
    model: Any?,
    contentDescription: String?,
    size: Dp,
    cornerRadius: Dp = 10.dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Podcasts,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.size(size * 0.45f)
        )
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}

@Composable
fun DownloadActionButton(
    status: DownloadStatus,
    progress: Int,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (status) {
        DownloadStatus.NOT_DOWNLOADED -> {
            IconButton(onClick = onDownload, modifier = modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = "Download episode",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING -> {
            Box(
                modifier = modifier
                    .size(44.dp)
                    .clickable(onClick = onCancel),
                contentAlignment = Alignment.Center
            ) {
                if (status == DownloadStatus.DOWNLOADING && progress > 0) {
                    CircularProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier.size(30.dp),
                        strokeWidth = 3.dp
                    )
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(30.dp),
                        strokeWidth = 3.dp
                    )
                }
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Cancel download",
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        DownloadStatus.DOWNLOADED -> {
            IconButton(onClick = onDelete, modifier = modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Default.DownloadDone,
                    contentDescription = "Downloaded (tap to delete)",
                    tint = CarPlayerColors.DownloadedGreen
                )
            }
        }

        DownloadStatus.FAILED -> {
            IconButton(onClick = onDownload, modifier = modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = "Retry download",
                    tint = CarPlayerColors.Danger
                )
            }
        }
    }
}

@Composable
fun EpisodeRowCard(
    item: EpisodeWithPodcast,
    isCurrentlyPlaying: Boolean,
    showPodcastTitle: Boolean = true,
    onInspect: () -> Unit,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteDownload: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onTogglePlayed: () -> Unit,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val ep = item.episode
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = if (isCurrentlyPlaying) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onInspect)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .alpha(if (ep.isPlayed) 0.58f else 1f)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                EpisodeArtwork(
                    model = item.effectiveArtworkModel,
                    contentDescription = ep.title,
                    size = 58.dp,
                    cornerRadius = 10.dp
                )

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val dateText = formatPubDate(ep.pubDateMs)
                        if (dateText.isNotEmpty()) {
                            Text(
                                text = dateText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (showPodcastTitle) {
                            Text(
                                text = "· ${item.podcastTitle}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(Modifier.height(2.dp))

                    Text(
                        text = ep.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isCurrentlyPlaying) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Spacer(Modifier.height(4.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (item.isQueued) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = "In Queue",
                                tint = CarPlayerColors.QueuedBlue,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        if (ep.downloadStatus == DownloadStatus.DOWNLOADED) {
                            Icon(
                                imageVector = Icons.Default.DownloadDone,
                                contentDescription = "Downloaded",
                                tint = CarPlayerColors.DownloadedGreen,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        if (ep.isPlayed) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Played",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }

                        val metaText = when {
                            ep.downloadStatus == DownloadStatus.DOWNLOADING ->
                                "Downloading ${ep.downloadProgress}%"
                            ep.downloadStatus == DownloadStatus.QUEUED ->
                                "Waiting for download..."
                            ep.isPlayed ->
                                "Played"
                            ep.positionMs > 15_000L && ep.durationMs > 0L ->
                                "${PlaybackMath.formatDurationShort(item.remainingMs)} left"
                            ep.durationMs > 0L ->
                                PlaybackMath.formatDurationShort(ep.durationMs)
                            else -> ""
                        }
                        if (metaText.isNotEmpty()) {
                            Text(
                                text = metaText,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isCurrentlyPlaying) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }

                if (trailingContent != null) {
                    trailingContent()
                } else {
                    DownloadActionButton(
                        status = ep.downloadStatus,
                        progress = ep.downloadProgress,
                        onDownload = onDownload,
                        onCancel = onCancelDownload,
                        onDelete = onDeleteDownload
                    )

                    Box {
                        IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "More actions",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Play Now") },
                                leadingIcon = { Icon(Icons.Default.PlayArrow, null) },
                                onClick = { menuExpanded = false; onPlay() }
                            )
                            DropdownMenuItem(
                                text = { Text("Play Next") },
                                leadingIcon = { Icon(Icons.Default.QueuePlayNext, null) },
                                onClick = { menuExpanded = false; onPlayNext() }
                            )
                            DropdownMenuItem(
                                text = { Text("Add to End of Queue") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) },
                                onClick = { menuExpanded = false; onAddToQueue() }
                            )
                            DropdownMenuItem(
                                text = { Text(if (ep.isPlayed) "Mark Unplayed" else "Mark Played") },
                                leadingIcon = {
                                    Icon(
                                        if (ep.isPlayed) Icons.Default.Replay else Icons.Default.CheckCircle,
                                        null
                                    )
                                },
                                onClick = { menuExpanded = false; onTogglePlayed() }
                            )
                            if (ep.downloadStatus == DownloadStatus.DOWNLOADED) {
                                DropdownMenuItem(
                                    text = { Text("Delete Download") },
                                    leadingIcon = { Icon(Icons.Default.DeleteOutline, null) },
                                    onClick = { menuExpanded = false; onDeleteDownload() }
                                )
                            }
                        }
                    }
                }
            }

            if (ep.positionMs > 15_000L && ep.durationMs > 0L && !ep.isPlayed) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { (ep.positionMs.toFloat() / ep.durationMs.toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }
    }
}

@Composable
fun ClickableShowNotesText(
    text: String,
    textColor: Color,
    linkColor: Color,
    onTimestampClick: ((Long) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val displayText = text.ifBlank { "No episode description provided in this podcast's RSS feed." }
    val matches = remember(displayText) { PlaybackMath.findTimestamps(displayText) }

    if (matches.isEmpty() || onTimestampClick == null) {
        Text(
            text = displayText,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
            color = textColor,
            modifier = modifier
        )
    } else {
        val annotated = remember(displayText, matches, linkColor) {
            buildAnnotatedString {
                append(displayText)
                for (m in matches) {
                    addLink(
                        clickable = LinkAnnotation.Clickable(
                            tag = "timestamp_${m.positionMs}",
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    color = linkColor,
                                    fontWeight = FontWeight.Bold,
                                    textDecoration = TextDecoration.Underline
                                )
                            ),
                            linkInteractionListener = {
                                onTimestampClick(m.positionMs)
                            }
                        ),
                        start = m.start,
                        end = m.end
                    )
                }
            }
        }
        Text(
            text = annotated,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
            color = textColor,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpisodeDetailSheet(
    item: EpisodeWithPodcast,
    isCurrentlyPlaying: Boolean,
    onPlay: () -> Unit,
    onSeekToTimestamp: ((Long) -> Unit)? = null,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteDownload: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onRemoveFromQueue: () -> Unit,
    onTogglePlayed: () -> Unit,
    onDismiss: () -> Unit
) {
    val ep = item.episode
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            // Header: Individual Episode Art + Title + Show + Metadata
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier.fillMaxWidth()
            ) {
                EpisodeArtwork(
                    model = item.effectiveArtworkModel,
                    contentDescription = ep.title,
                    size = 84.dp,
                    cornerRadius = 14.dp
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.podcastTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = ep.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    val metaParts = buildList {
                        val date = formatPubDate(ep.pubDateMs)
                        if (date.isNotEmpty()) add(date)
                        if (ep.durationMs > 0L) {
                            if (ep.positionMs > 15_000L && !ep.isPlayed) {
                                add("${PlaybackMath.formatDurationShort(item.remainingMs)} left")
                            } else {
                                add(PlaybackMath.formatDurationShort(ep.durationMs))
                            }
                        }
                        if (ep.fileSizeBytes > 0L) {
                            add(formatStorageSize(ep.fileSizeBytes))
                        }
                    }
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Primary Actions: Play + Download
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        onPlay()
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (isCurrentlyPlaying) "Open Player" else "Play")
                }

                when (ep.downloadStatus) {
                    DownloadStatus.NOT_DOWNLOADED, DownloadStatus.FAILED -> {
                        OutlinedButton(
                            onClick = onDownload,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(Icons.Default.Download, null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (ep.downloadStatus == DownloadStatus.FAILED) "Retry" else "Download")
                        }
                    }

                    DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING -> {
                        OutlinedButton(
                            onClick = onCancelDownload,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            val label = if (ep.downloadStatus == DownloadStatus.DOWNLOADING && ep.downloadProgress > 0) {
                                "${ep.downloadProgress}% · Cancel"
                            } else {
                                "Cancel"
                            }
                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    DownloadStatus.DOWNLOADED -> {
                        OutlinedButton(
                            onClick = onDeleteDownload,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(
                                Icons.Default.DownloadDone,
                                null,
                                tint = CarPlayerColors.DownloadedGreen
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Delete File", maxLines = 1)
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // Secondary Actions: Play Next / Queue + Played toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPlayNext,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.QueuePlayNext, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play Next", maxLines = 1)
                }

                if (item.isQueued) {
                    OutlinedButton(
                        onClick = onRemoveFromQueue,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.RemoveCircleOutline, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Unqueue", maxLines = 1)
                    }
                } else {
                    OutlinedButton(
                        onClick = onAddToQueue,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Queue End", maxLines = 1)
                    }
                }

                IconButton(onClick = onTogglePlayed) {
                    Icon(
                        imageVector = if (ep.isPlayed) Icons.Default.Replay else Icons.Default.CheckCircle,
                        contentDescription = if (ep.isPlayed) "Mark unplayed" else "Mark played",
                        tint = if (ep.isPlayed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))

            // Scrollable Episode Description / Show Notes
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Episode Notes",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                ClickableShowNotesText(
                    text = ep.description,
                    textColor = MaterialTheme.colorScheme.onSurface,
                    linkColor = MaterialTheme.colorScheme.primary,
                    onTimestampClick = if (onSeekToTimestamp != null) {
                        { ms ->
                            onSeekToTimestamp(ms)
                            onDismiss()
                        }
                    } else null
                )
            }
        }
    }
}
