package io.github.magcargoj.clearcast.ui.shows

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import io.github.magcargoj.clearcast.data.db.PodcastEntity
import io.github.magcargoj.clearcast.domain.PlaybackMath
import io.github.magcargoj.clearcast.domain.SortDirection
import io.github.magcargoj.clearcast.domain.SortField
import io.github.magcargoj.clearcast.ui.components.EpisodeArtwork
import io.github.magcargoj.clearcast.ui.components.EpisodeRowCard
import io.github.magcargoj.clearcast.ui.theme.CarPlayerColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShowDetailScreen(
    podcast: PodcastEntity,
    episodes: List<EpisodeWithPodcast>,
    activeEpisodeId: Long?,
    isRefreshing: Boolean,
    onBack: () -> Unit,
    onRefreshPodcast: () -> Unit,
    onSetAutoDownload: (Boolean) -> Unit,
    onUnsubscribe: () -> Unit,
    onInspectEpisode: (Long) -> Unit,
    onPlayEpisode: (Long) -> Unit,
    onDownloadEpisode: (Long) -> Unit,
    onCancelDownload: (Long) -> Unit,
    onDeleteDownload: (Long) -> Unit,
    onPlayNext: (Long) -> Unit,
    onAddToQueueEnd: (Long) -> Unit,
    onTogglePlayed: (Long, Boolean) -> Unit,
    onQueueSorted: (List<EpisodeWithPodcast>, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var hidePlayed by remember { mutableStateOf(false) }
    var sortField by remember { mutableStateOf(SortField.PUB_DATE) }
    var sortDirection by remember { mutableStateOf(SortDirection.DESC) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var queueMenuExpanded by remember { mutableStateOf(false) }
    var showUnsubscribeDialog by remember { mutableStateOf(false) }

    val filteredSorted = remember(episodes, searchQuery, hidePlayed, sortField, sortDirection) {
        val q = searchQuery.trim().lowercase()
        val filtered = episodes.filter { item ->
            val matchesPlayed = !hidePlayed || !item.episode.isPlayed
            val matchesQuery = q.isEmpty() ||
                item.episode.title.lowercase().contains(q) ||
                item.episode.description.lowercase().contains(q)
            matchesPlayed && matchesQuery
        }
        PlaybackMath.sortEpisodes(filtered, sortField, sortDirection)
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = podcast.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Bold
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(onClick = onRefreshPodcast, enabled = !isRefreshing) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh show")
                }
                IconButton(onClick = { showUnsubscribeDialog = true }) {
                    Icon(Icons.Default.Delete, contentDescription = "Unsubscribe")
                }
            }
        )

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item(key = "header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EpisodeArtwork(
                            model = podcast.imageUrl,
                            contentDescription = podcast.title,
                            size = 84.dp,
                            cornerRadius = 14.dp
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = podcast.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (podcast.author.isNotBlank()) {
                                Text(
                                    text = podcast.author,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            val speedNote = podcast.playbackSpeedOverride?.let {
                                " · Custom speed ${PlaybackMath.formatSpeed(it)}"
                            }.orEmpty()
                            Text(
                                text = "${episodes.size} episodes$speedNote",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    // Auto-download toggle for this show
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-download new episodes", fontWeight = FontWeight.Medium)
                            Text(
                                "Past episodes below stay available for manual download",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = podcast.autoDownload, onCheckedChange = onSetAutoDownload)
                    }

                    Spacer(Modifier.height(10.dp))

                    // Search past episodes
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search ${episodes.size} episodes...") },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(Modifier.height(8.dp))

                    // Sort + Unplayed filter + Queue Sorted
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            FilterChip(
                                selected = true,
                                onClick = { sortMenuExpanded = true },
                                label = {
                                    val arrow = if (sortDirection == SortDirection.DESC) "↓" else "↑"
                                    Text("${sortField.label} $arrow")
                                },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, null, modifier = Modifier.size(16.dp)) }
                            )
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false }
                            ) {
                                listOf(
                                    Triple(SortField.PUB_DATE, SortDirection.DESC, "Date (Newest first)"),
                                    Triple(SortField.PUB_DATE, SortDirection.ASC, "Date (Oldest first)"),
                                    Triple(SortField.DURATION, SortDirection.ASC, "Length (Shortest first)"),
                                    Triple(SortField.DURATION, SortDirection.DESC, "Length (Longest first)"),
                                    Triple(SortField.TITLE, SortDirection.ASC, "Title (A → Z)")
                                ).forEach { (field, dir, label) ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        onClick = {
                                            sortField = field
                                            sortDirection = dir
                                            sortMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        FilterChip(
                            selected = hidePlayed,
                            onClick = { hidePlayed = !hidePlayed },
                            label = { Text("Unplayed") }
                        )

                        Spacer(Modifier.weight(1f))

                        if (filteredSorted.isNotEmpty()) {
                            Box {
                                Button(
                                    onClick = { queueMenuExpanded = true },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.QueueMusic, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Queue")
                                }
                                DropdownMenu(
                                    expanded = queueMenuExpanded,
                                    onDismissRequest = { queueMenuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Replace Queue (${filteredSorted.size})") },
                                        leadingIcon = { Icon(Icons.Default.PlayArrow, null) },
                                        onClick = {
                                            queueMenuExpanded = false
                                            onQueueSorted(filteredSorted, true)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Append to Queue (${filteredSorted.size})") },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null) },
                                        onClick = {
                                            queueMenuExpanded = false
                                            onQueueSorted(filteredSorted, false)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                HorizontalDivider()
            }

            items(filteredSorted, key = { it.episode.id }) { item ->
                EpisodeRowCard(
                    item = item,
                    isCurrentlyPlaying = item.episode.id == activeEpisodeId,
                    showPodcastTitle = false,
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

    if (showUnsubscribeDialog) {
        AlertDialog(
            onDismissRequest = { showUnsubscribeDialog = false },
            title = { Text("Unsubscribe?") },
            text = {
                Text("Remove \"${podcast.title}\" and delete any downloaded episodes for this show?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUnsubscribeDialog = false
                        onUnsubscribe()
                    }
                ) {
                    Text("Unsubscribe", color = CarPlayerColors.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnsubscribeDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
