package io.github.magcargoj.clearcast.ui.episodes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.magcargoj.clearcast.data.db.EpisodeWithPodcast
import io.github.magcargoj.clearcast.data.db.PodcastWithStats
import io.github.magcargoj.clearcast.data.prefs.UserSettings
import io.github.magcargoj.clearcast.domain.EpisodeFilter
import io.github.magcargoj.clearcast.domain.PlaybackMath
import io.github.magcargoj.clearcast.domain.SortDirection
import io.github.magcargoj.clearcast.domain.SortField

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EpisodesScreen(
    allEpisodes: List<EpisodeWithPodcast>,
    queue: List<EpisodeWithPodcast>,
    podcasts: List<PodcastWithStats>,
    activeEpisodeId: Long?,
    settings: UserSettings,
    isRefreshing: Boolean,
    onRefreshAll: () -> Unit,
    onSetSort: (SortField, SortDirection) -> Unit,
    onInspectEpisode: (Long) -> Unit,
    onPlayEpisode: (Long) -> Unit,
    onDownloadEpisode: (Long) -> Unit,
    onCancelDownload: (Long) -> Unit,
    onDeleteDownload: (Long) -> Unit,
    onPlayNext: (Long) -> Unit,
    onAddToQueueEnd: (Long) -> Unit,
    onTogglePlayed: (Long, Boolean) -> Unit,
    onQueueSorted: (List<EpisodeWithPodcast>, Boolean) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveFromQueue: (Long) -> Unit,
    onClearQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFilter by remember { mutableStateOf(EpisodeFilter.QUEUE) }
    var selectedPodcastId by remember { mutableStateOf<Long?>(null) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var podcastMenuExpanded by remember { mutableStateOf(false) }
    var queueActionMenuExpanded by remember { mutableStateOf(false) }

    val displayedEpisodes = remember(
        allEpisodes,
        queue,
        selectedFilter,
        selectedPodcastId,
        settings.episodeSortField,
        settings.episodeSortDirection
    ) {
        if (selectedFilter == EpisodeFilter.QUEUE) {
            queue
        } else {
            val filtered = PlaybackMath.filterEpisodes(allEpisodes, selectedFilter, selectedPodcastId)
            PlaybackMath.sortEpisodes(filtered, settings.episodeSortField, settings.episodeSortDirection)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = if (selectedFilter == EpisodeFilter.QUEUE) "Up Next" else "Episodes",
                    fontWeight = FontWeight.Bold
                )
            },
            actions = {
                IconButton(onClick = onRefreshAll, enabled = !isRefreshing) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh feeds")
                }
            }
        )

        // 4-way Filter Selector: Queue | Saved | Unplayed | All
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            val filters = EpisodeFilter.entries
            filters.forEachIndexed { index, filter ->
                SegmentedButton(
                    selected = selectedFilter == filter,
                    onClick = { selectedFilter = filter },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = filters.size),
                    icon = {},
                    label = {
                        val label = when (filter) {
                            EpisodeFilter.QUEUE -> "Queue"
                            EpisodeFilter.DOWNLOADED -> "Saved"
                            EpisodeFilter.UNPLAYED -> "Unplayed"
                            EpisodeFilter.ALL -> "All"
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }

        if (selectedFilter == EpisodeFilter.QUEUE) {
            // Queue Summary Header
            val totalRawMs = queue.sumOf { it.remainingMs }
            val speed = settings.globalPlaybackSpeed
            val totalAdjMs = PlaybackMath.adjustForSpeed(totalRawMs, speed)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val summary = buildString {
                        append("${queue.size} episode${if (queue.size == 1) "" else "s"}")
                        if (totalRawMs > 0L) {
                            append(" · ${PlaybackMath.formatDurationShort(totalRawMs)} left")
                            if (speed != 1.0f) {
                                append(" (${PlaybackMath.formatDurationShort(totalAdjMs)} at ${PlaybackMath.formatSpeed(speed)})")
                            }
                        }
                    }
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (queue.isNotEmpty()) {
                    TextButton(onClick = onClearQueue) {
                        Icon(Icons.Default.DeleteSweep, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
            }
        } else {
            // Sort, Show Filter, and One-Tap Queue Sorted Toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Sort Dropdown Chip
                Box {
                    FilterChip(
                        selected = true,
                        onClick = { sortMenuExpanded = true },
                        label = {
                            val dirArrow = if (settings.episodeSortDirection == SortDirection.DESC) "↓" else "↑"
                            Text("${settings.episodeSortField.label} $dirArrow", maxLines = 1)
                        },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, null, modifier = Modifier.size(16.dp)) }
                    )
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false }
                    ) {
                        SortField.entries.forEach { field ->
                            DropdownMenuItem(
                                text = {
                                    val descLabel = when (field) {
                                        SortField.PUB_DATE -> "Date (Newest first)"
                                        SortField.DURATION -> "Length (Longest first)"
                                        SortField.PODCAST_NAME -> "Show (Z → A)"
                                        SortField.TITLE -> "Title (Z → A)"
                                        SortField.DOWNLOAD_DATE -> "Downloaded (Recent first)"
                                    }
                                    Text(descLabel)
                                },
                                onClick = {
                                    sortMenuExpanded = false
                                    onSetSort(field, SortDirection.DESC)
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    val ascLabel = when (field) {
                                        SortField.PUB_DATE -> "Date (Oldest first)"
                                        SortField.DURATION -> "Length (Shortest first)"
                                        SortField.PODCAST_NAME -> "Show (A → Z)"
                                        SortField.TITLE -> "Title (A → Z)"
                                        SortField.DOWNLOAD_DATE -> "Downloaded (Oldest first)"
                                    }
                                    Text(ascLabel)
                                },
                                onClick = {
                                    sortMenuExpanded = false
                                    onSetSort(field, SortDirection.ASC)
                                }
                            )
                        }
                    }
                }

                // Podcast Filter Chip
                Box {
                    val selectedShowName = podcasts.firstOrNull { it.podcast.id == selectedPodcastId }?.podcast?.title
                    FilterChip(
                        selected = selectedPodcastId != null,
                        onClick = { podcastMenuExpanded = true },
                        label = {
                            Text(
                                text = selectedShowName ?: "All Shows",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.FilterList, null, modifier = Modifier.size(16.dp)) }
                    )
                    DropdownMenu(
                        expanded = podcastMenuExpanded,
                        onDismissRequest = { podcastMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("All Shows") },
                            onClick = {
                                podcastMenuExpanded = false
                                selectedPodcastId = null
                            }
                        )
                        podcasts.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(p.podcast.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                onClick = {
                                    podcastMenuExpanded = false
                                    selectedPodcastId = p.podcast.id
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.weight(1f))

                // One-Tap Queue Sorted Button
                if (displayedEpisodes.isNotEmpty()) {
                    Box {
                        Button(
                            onClick = { queueActionMenuExpanded = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.QueueMusic, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Queue", maxLines = 1)
                        }
                        DropdownMenu(
                            expanded = queueActionMenuExpanded,
                            onDismissRequest = { queueActionMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Replace Queue (${displayedEpisodes.size})") },
                                leadingIcon = { Icon(Icons.Default.PlayArrow, null) },
                                onClick = {
                                    queueActionMenuExpanded = false
                                    onQueueSorted(displayedEpisodes, true)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Append Sorted to Queue (${displayedEpisodes.size})") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null) },
                                onClick = {
                                    queueActionMenuExpanded = false
                                    onQueueSorted(displayedEpisodes, false)
                                }
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider()

        if (displayedEpisodes.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = when (selectedFilter) {
                            EpisodeFilter.QUEUE -> "Your Up Next queue is empty"
                            EpisodeFilter.DOWNLOADED -> "No downloaded episodes yet"
                            EpisodeFilter.UNPLAYED -> "All caught up!"
                            EpisodeFilter.ALL -> "No episodes yet"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = when (selectedFilter) {
                            EpisodeFilter.QUEUE -> "Sort episodes in Downloaded or Unplayed and tap Queue to load them up."
                            EpisodeFilter.DOWNLOADED -> "New episodes auto-download on Wi-Fi, or tap any show to manually download past episodes."
                            else -> "Subscribe to shows or import your Pocket Casts OPML from the Shows tab."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (selectedFilter == EpisodeFilter.QUEUE) {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                itemsIndexed(displayedEpisodes, key = { _, item -> item.episode.id }) { index, item ->
                    io.github.magcargoj.clearcast.ui.components.EpisodeRowCard(
                        item = item,
                        isCurrentlyPlaying = item.episode.id == activeEpisodeId,
                        onInspect = { onInspectEpisode(item.episode.id) },
                        onPlay = { onPlayEpisode(item.episode.id) },
                        onDownload = { onDownloadEpisode(item.episode.id) },
                        onCancelDownload = { onCancelDownload(item.episode.id) },
                        onDeleteDownload = { onDeleteDownload(item.episode.id) },
                        onPlayNext = { onPlayNext(item.episode.id) },
                        onAddToQueue = { onAddToQueueEnd(item.episode.id) },
                        onTogglePlayed = { onTogglePlayed(item.episode.id, !item.episode.isPlayed) },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (index > 0) {
                                    IconButton(
                                        onClick = { onMoveQueueItem(index, index - 1) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Default.ArrowUpward, "Move up", modifier = Modifier.size(18.dp))
                                    }
                                }
                                if (index < displayedEpisodes.lastIndex) {
                                    IconButton(
                                        onClick = { onMoveQueueItem(index, index + 1) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Default.ArrowDownward, "Move down", modifier = Modifier.size(18.dp))
                                    }
                                }
                                IconButton(
                                    onClick = { onRemoveFromQueue(item.episode.id) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Default.Close, "Remove from queue", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                }
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(displayedEpisodes, key = { it.episode.id }) { item ->
                    io.github.magcargoj.clearcast.ui.components.EpisodeRowCard(
                        item = item,
                        isCurrentlyPlaying = item.episode.id == activeEpisodeId,
                        onInspect = { onInspectEpisode(item.episode.id) },
                        onPlay = { onPlayEpisode(item.episode.id) },
                        onDownload = { onDownloadEpisode(item.episode.id) },
                        onCancelDownload = { onCancelDownload(item.episode.id) },
                        onDeleteDownload = { onDeleteDownload(item.episode.id) },
                        onPlayNext = { onPlayNext(item.episode.id) },
                        onAddToQueue = { onAddToQueueEnd(item.episode.id) },
                        onTogglePlayed = { onTogglePlayed(item.episode.id, !item.episode.isPlayed) }
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                }
            }
        }
    }
}
