package io.github.magcargoj.clearcast

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.magcargoj.clearcast.ui.ClearCastViewModel
import io.github.magcargoj.clearcast.ui.components.EpisodeDetailSheet
import io.github.magcargoj.clearcast.ui.episodes.EpisodesScreen
import io.github.magcargoj.clearcast.ui.player.MiniPlayerBar
import io.github.magcargoj.clearcast.ui.player.NowPlayingScreen
import io.github.magcargoj.clearcast.ui.settings.SettingsSheet
import io.github.magcargoj.clearcast.ui.shows.AddPodcastSheet
import io.github.magcargoj.clearcast.ui.shows.ShowDetailScreen
import io.github.magcargoj.clearcast.ui.shows.ShowsScreen
import io.github.magcargoj.clearcast.ui.theme.ClearCastTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            }
        }

        setContent {
            ClearCastTheme {
                ClearCastRoot()
            }
        }
    }
}

@Composable
private fun ClearCastRoot(vm: ClearCastViewModel = viewModel()) {
    val settings by vm.settings.collectAsState()
    val podcasts by vm.podcasts.collectAsState()
    val allEpisodes by vm.allEpisodes.collectAsState()
    val queue by vm.queue.collectAsState()
    val playbackState by vm.playbackState.collectAsState()
    val activeEpisode by vm.activeEpisode.collectAsState()
    val searchResults by vm.searchResults.collectAsState()
    val isSearching by vm.isSearching.collectAsState()
    val isRefreshing by vm.isRefreshing.collectAsState()
    val subscribingFeedUrl by vm.subscribingFeedUrl.collectAsState()
    val opmlState by vm.opmlState.collectAsState()
    val storageBytes by vm.storageBytes.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0=Player, 1=Episodes, 2=Shows
    var selectedShowId by rememberSaveable { mutableStateOf<Long?>(null) }
    var inspectEpisodeId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showAddSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    val tabBackStack = remember { mutableListOf<Int>() }

    val navigateToTab: (Int) -> Unit = { targetTab ->
        if (targetTab != selectedTab) {
            tabBackStack.remove(selectedTab)
            tabBackStack.add(selectedTab)
            selectedTab = targetTab
        }
    }

    // Gesture back navigation: pop Show Detail -> previous tab instead of dismissing the app
    BackHandler(enabled = (selectedTab == 2 && selectedShowId != null) || tabBackStack.isNotEmpty()) {
        when {
            selectedTab == 2 && selectedShowId != null -> {
                selectedShowId = null
            }
            tabBackStack.isNotEmpty() -> {
                selectedTab = tabBackStack.removeAt(tabBackStack.lastIndex)
            }
        }
    }

    val view = LocalView.current
    val systemDark = isSystemInDarkTheme()
    LaunchedEffect(selectedTab, systemDark) {
        val window = (view.context as? ComponentActivity)?.window ?: return@LaunchedEffect
        // Player tab always uses the dark car-first background -> use light (white) status bar icons
        val useDarkStatusBarIcons = (selectedTab != 0) && !systemDark
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars =
            useDarkStatusBarIcons
    }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        vm.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val opmlOpenLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.importOpmlFromUri(uri)
        }
    }

    val opmlExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/x-opml")
    ) { uri ->
        if (uri != null) {
            vm.exportOpmlToUri(uri)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column {
                val currentEp = activeEpisode
                if (selectedTab != 0 && currentEp != null) {
                    MiniPlayerBar(
                        episode = currentEp,
                        isPlaying = playbackState.isPlaying,
                        onOpenPlayer = { navigateToTab(0) },
                        onSkipBack60s = vm::skipBack60s,
                        onTogglePlayPause = vm::togglePlayPause,
                        onSkipForward60s = vm::skipForward60s
                    )
                }

                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { navigateToTab(0) },
                        icon = { Icon(Icons.Default.PlayCircle, contentDescription = "Player") },
                        label = { Text("Player") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { navigateToTab(1) },
                        icon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Episodes") },
                        label = { Text("Episodes") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = {
                            if (selectedTab == 2) selectedShowId = null
                            navigateToTab(2)
                        },
                        icon = { Icon(Icons.Default.Podcasts, contentDescription = "Shows") },
                        label = { Text("Shows") }
                    )
                }
            }
        }
    ) { innerPadding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)

        when (selectedTab) {
            0 -> NowPlayingScreen(
                activeEpisode = activeEpisode,
                playbackState = playbackState,
                queue = queue,
                settings = settings,
                onTogglePlayPause = vm::togglePlayPause,
                onSkipBack60s = vm::skipBack60s,
                onSkipForward60s = vm::skipForward60s,
                onSeekTo = vm::seekTo,
                onSetSpeed = vm::setSpeed,
                onSetTrimSilence = vm::setTrimSilence,
                onSetVolumeBoost = vm::setVolumeBoost,
                onFinishCurrentAndNext = vm::finishCurrentEpisodeAndPlayNext,
                onPlayQueuedEpisode = vm::playEpisode,
                onMoveQueueItem = vm::moveQueueItem,
                onRemoveFromQueue = vm::removeFromQueue,
                onClearQueue = vm::clearQueue,
                onInspectEpisode = { inspectEpisodeId = it },
                onBrowseShows = { navigateToTab(2) },
                modifier = contentModifier
            )

            1 -> EpisodesScreen(
                allEpisodes = allEpisodes,
                queue = queue,
                podcasts = podcasts,
                activeEpisodeId = activeEpisode?.episode?.id,
                settings = settings,
                isRefreshing = isRefreshing,
                onRefreshAll = vm::refreshAllFeeds,
                onSetSort = vm::setSort,
                onInspectEpisode = { inspectEpisodeId = it },
                onPlayEpisode = {
                    vm.playEpisode(it)
                    navigateToTab(0)
                },
                onDownloadEpisode = vm::downloadEpisode,
                onCancelDownload = vm::cancelDownload,
                onDeleteDownload = vm::deleteDownload,
                onPlayNext = vm::playNext,
                onAddToQueueEnd = vm::addToQueueEnd,
                onTogglePlayed = { id, markPlayed ->
                    if (markPlayed) vm.markEpisodePlayed(id) else vm.markEpisodeUnplayed(id)
                },
                onQueueSorted = vm::queueSortedEpisodes,
                onMoveQueueItem = vm::moveQueueItem,
                onRemoveFromQueue = vm::removeFromQueue,
                onClearQueue = vm::clearQueue,
                modifier = contentModifier
            )

            2 -> {
                val selectedShow = selectedShowId?.let { id ->
                    podcasts.firstOrNull { it.podcast.id == id }?.podcast
                }
                if (selectedShow != null) {
                    val showEpisodes = remember(allEpisodes, selectedShow.id) {
                        allEpisodes.filter { it.episode.podcastId == selectedShow.id }
                    }
                    ShowDetailScreen(
                        podcast = selectedShow,
                        episodes = showEpisodes,
                        activeEpisodeId = activeEpisode?.episode?.id,
                        isRefreshing = isRefreshing,
                        onBack = { selectedShowId = null },
                        onRefreshPodcast = { vm.refreshSinglePodcast(selectedShow.id) },
                        onSetAutoDownload = { vm.setPodcastAutoDownload(selectedShow.id, it) },
                        onUnsubscribe = {
                            vm.unsubscribe(selectedShow.id) { selectedShowId = null }
                        },
                        onInspectEpisode = { inspectEpisodeId = it },
                        onPlayEpisode = {
                            vm.playEpisode(it)
                            navigateToTab(0)
                        },
                        onDownloadEpisode = vm::downloadEpisode,
                        onCancelDownload = vm::cancelDownload,
                        onDeleteDownload = vm::deleteDownload,
                        onPlayNext = vm::playNext,
                        onAddToQueueEnd = vm::addToQueueEnd,
                        onTogglePlayed = { id, markPlayed ->
                            if (markPlayed) vm.markEpisodePlayed(id) else vm.markEpisodeUnplayed(id)
                        },
                        onQueueSorted = vm::queueSortedEpisodes,
                        modifier = contentModifier
                    )
                } else {
                    ShowsScreen(
                        podcasts = podcasts,
                        isRefreshing = isRefreshing,
                        onPodcastClick = { selectedShowId = it },
                        onAddPodcastClick = { showAddSheet = true },
                        onRefreshAllClick = vm::refreshAllFeeds,
                        onSettingsClick = {
                            vm.refreshStorageUsage()
                            showSettingsSheet = true
                        },
                        modifier = contentModifier
                    )
                }
            }
        }
    }

    val inspectedEpisode = inspectEpisodeId?.let { id ->
        allEpisodes.firstOrNull { it.episode.id == id }
    }
    if (inspectedEpisode != null) {
        val epId = inspectedEpisode.episode.id
        EpisodeDetailSheet(
            item = inspectedEpisode,
            isCurrentlyPlaying = epId == activeEpisode?.episode?.id,
            onPlay = {
                if (epId != activeEpisode?.episode?.id) {
                    vm.playEpisode(epId)
                }
                navigateToTab(0)
            },
            onSeekToTimestamp = if (epId == activeEpisode?.episode?.id) {
                { ms ->
                    vm.seekTo(ms)
                    navigateToTab(0)
                }
            } else null,
            onDownload = { vm.downloadEpisode(epId) },
            onCancelDownload = { vm.cancelDownload(epId) },
            onDeleteDownload = { vm.deleteDownload(epId) },
            onPlayNext = { vm.playNext(epId) },
            onAddToQueue = { vm.addToQueueEnd(epId) },
            onRemoveFromQueue = { vm.removeFromQueue(epId) },
            onTogglePlayed = {
                if (inspectedEpisode.episode.isPlayed) vm.markEpisodeUnplayed(epId)
                else vm.markEpisodePlayed(epId)
            },
            onDismiss = { inspectEpisodeId = null }
        )
    }

    if (showAddSheet) {
        AddPodcastSheet(
            searchResults = searchResults,
            subscribedFeedUrls = remember(podcasts) { podcasts.map { it.podcast.feedUrl }.toSet() },
            isSearching = isSearching,
            subscribingFeedUrl = subscribingFeedUrl,
            opmlState = opmlState,
            onSearch = vm::searchPodcasts,
            onSubscribeUrl = { url, dlLatest ->
                vm.subscribeByUrl(url, dlLatest)
            },
            onPickOpmlFile = {
                opmlOpenLauncher.launch(arrayOf("*/*"))
            },
            onDismiss = { showAddSheet = false }
        )
    }

    if (showSettingsSheet) {
        SettingsSheet(
            settings = settings,
            storageBytes = storageBytes,
            onSetAutoDownload = vm::setAutoDownloadNewEpisodes,
            onSetWifiOnly = vm::setDownloadOnWifiOnly,
            onSetAutoDelete = vm::setAutoDeleteAfterListening,
            onSetSteeringWheelSeeksMinute = vm::setSteeringWheelSeeksMinute,
            onRefreshNow = vm::refreshAllFeeds,
            onExportOpml = { opmlExportLauncher.launch("clearcast_subscriptions.opml") },
            onDismiss = { showSettingsSheet = false }
        )
    }
}
