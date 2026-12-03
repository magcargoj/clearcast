package io.github.magcargoj.clearcast.ui.shows

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.magcargoj.clearcast.data.network.PodcastSearchResult
import io.github.magcargoj.clearcast.ui.OpmlImportState
import io.github.magcargoj.clearcast.ui.components.EpisodeArtwork

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddPodcastSheet(
    searchResults: List<PodcastSearchResult>,
    subscribedFeedUrls: Set<String>,
    isSearching: Boolean,
    subscribingFeedUrl: String?,
    opmlState: OpmlImportState,
    onSearch: (String) -> Unit,
    onSubscribeUrl: (String, Boolean) -> Unit,
    onPickOpmlFile: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var rssUrl by remember { mutableStateOf("") }
    var downloadLatestOnSubscribe by remember { mutableStateOf(true) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 380.dp, max = 620.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "Add Podcasts",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )

            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Search") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("RSS URL") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("OPML Import") })
            }

            when (selectedTab) {
                0 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Search podcasts...") },
                                leadingIcon = { Icon(Icons.Default.Search, null) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { onSearch(searchQuery) }),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { onSearch(searchQuery) },
                                enabled = searchQuery.isNotBlank() && !isSearching
                            ) {
                                Text("Go")
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        if (isSearching) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        } else {
                            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                                itemsIndexed(searchResults, key = { idx, item -> "${idx}_${item.feedUrl}" }) { _, result ->
                                    val isSubscribed = result.feedUrl in subscribedFeedUrls
                                    val isBusy = subscribingFeedUrl == result.feedUrl
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp)
                                    ) {
                                        EpisodeArtwork(
                                            model = result.artworkUrl,
                                            contentDescription = result.title,
                                            size = 52.dp,
                                            cornerRadius = 8.dp
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = result.title,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = result.author,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Button(
                                            onClick = { onSubscribeUrl(result.feedUrl, true) },
                                            enabled = !isSubscribed && !isBusy
                                        ) {
                                            when {
                                                isBusy -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                                isSubscribed -> Icon(Icons.Default.Check, "Subscribed", modifier = Modifier.size(18.dp))
                                                else -> Icon(Icons.Default.Add, "Subscribe", modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                    HorizontalDivider(thickness = 0.5.dp)
                                }
                            }
                        }
                    }
                }

                1 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Paste any public or private (Patreon, Memberful) RSS feed URL:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = rssUrl,
                            onValueChange = { rssUrl = it },
                            placeholder = { Text("https://feeds.example.com/podcast.xml") },
                            leadingIcon = { Icon(Icons.Default.Link, null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = downloadLatestOnSubscribe,
                                onCheckedChange = { downloadLatestOnSubscribe = it }
                            )
                            Text("Download newest episode right away")
                        }
                        Button(
                            onClick = { onSubscribeUrl(rssUrl.trim(), downloadLatestOnSubscribe) },
                            enabled = rssUrl.isNotBlank() && subscribingFeedUrl == null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                        ) {
                            if (subscribingFeedUrl != null) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Subscribing...")
                            } else {
                                Text("Subscribe")
                            }
                        }
                    }
                }

                2 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "Import from Pocket Casts",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "In Pocket Casts, open Profile → Settings → Import & export → Export podcasts to save your OPML file, then select it below.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Button(
                            onClick = onPickOpmlFile,
                            enabled = !opmlState.isImporting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                        ) {
                            Icon(Icons.Default.FileUpload, null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (opmlState.isImporting) "Importing..." else "Choose OPML File")
                        }

                        if (opmlState.isImporting) {
                            val progress = if (opmlState.total > 0) {
                                opmlState.completed.toFloat() / opmlState.total.toFloat()
                            } else {
                                0f
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "Syncing feeds: ${opmlState.completed} / ${opmlState.total}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (opmlState.summary != null) {
                            val s = opmlState.summary
                            Text(
                                text = "Done! Added ${s.newlySubscribed} new shows (${s.alreadySubscribed} already subscribed, ${s.failedCount} failed).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}
