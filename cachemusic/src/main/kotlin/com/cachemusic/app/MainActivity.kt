package com.cachemusic.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.annotation.DrawableRes
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.cachemusic.app.data.db.SongEntity
import com.cachemusic.app.ui.components.MiniPlayerBar
import com.cachemusic.app.ui.components.NowPlayingScreen
import com.cachemusic.app.ui.screens.HomeScreen
import com.cachemusic.app.ui.screens.LibraryScreen
import com.cachemusic.app.ui.screens.PlaylistsScreen
import com.cachemusic.app.ui.screens.SearchScreen
import com.cachemusic.app.ui.screens.SettingsScreen
import com.cachemusic.app.ui.screens.StorageDashboardScreen
import com.cachemusic.app.ui.theme.CacheMusicTheme
import com.cachemusic.app.ui.viewmodel.CacheMusicViewModel
import dagger.hilt.android.AndroidEntryPoint

private enum class AppDestination(val label: String, @DrawableRes val iconRes: Int) {
    HOME("Home", R.drawable.ic_home),
    LIBRARY("Library", R.drawable.ic_library_music),
    PLAYLISTS("Playlists", R.drawable.ic_queue_music),
    SEARCH("Search", R.drawable.ic_search),
    SETTINGS("Settings", R.drawable.ic_settings),
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: CacheMusicViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by viewModel.settings.collectAsState()
            CacheMusicTheme(themeMode = settings.themeMode) {
                CacheMusicRootScreen(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun CacheMusicRootScreen(viewModel: CacheMusicViewModel) {
    val allSongs by viewModel.allSongs.collectAsState()
    val filteredSongs by viewModel.filteredSongs.collectAsState()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsState()
    val recentlyAdded by viewModel.recentlyAdded.collectAsState()
    val favorites by viewModel.favoriteSongs.collectAsState()
    val albums by viewModel.albums.collectAsState()
    val artists by viewModel.artists.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val history by viewModel.playbackHistory.collectAsState()
    val syncState by viewModel.syncState.collectAsState()
    val syncProgress by viewModel.syncProgress.collectAsState()
    val artworkStatus by viewModel.artworkStatus.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val playback by viewModel.playbackState.collectAsState()
    val activeFilter by viewModel.libraryFilter.collectAsState()
    val sortOrder by viewModel.sortOrder.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val searchSongs by viewModel.searchResultsSongs.collectAsState()
    val searchAlbums by viewModel.searchResultsAlbums.collectAsState()
    val searchArtists by viewModel.searchResultsArtists.collectAsState()
    val statusBanner by viewModel.statusBanner.collectAsState()

    var destination by remember { mutableStateOf(AppDestination.HOME) }
    var showStorageDashboard by remember { mutableStateOf(false) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var addToPlaylistSong by remember { mutableStateOf<SongEntity?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val activeNotice = statusBanner ?: playback.errorMessage
    LaunchedEffect(activeNotice) {
        if (!activeNotice.isNullOrBlank()) {
            snackbarHostState.showSnackbar(activeNotice)
            viewModel.clearBanner()
        }
    }

    if (showStorageDashboard) {
        BackHandler { showStorageDashboard = false }
    }
    if (showNowPlaying) {
        BackHandler { showNowPlaying = false }
    }

    if (addToPlaylistSong != null) {
        val song = addToPlaylistSong!!
        AlertDialog(
            onDismissRequest = { addToPlaylistSong = null },
            title = { Text("Add to Playlist") },
            text = {
                if (playlists.isEmpty()) {
                    Text("No playlists yet. Create one in the Playlists tab.")
                } else {
                    LazyColumn {
                        items(playlists, key = { it.playlist.playlistId }) { pl ->
                            Text(
                                text = "${pl.playlist.name} (${pl.songCount})",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.addSongToPlaylist(pl.playlist.playlistId, song.songId)
                                        addToPlaylistSong = null
                                    }
                                    .padding(vertical = 12.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { addToPlaylistSong = null }) { Text("Close") }
            },
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail && !showNowPlaying) {
                    Column {
                        MiniPlayerBar(
                            playback = playback,
                            allowRemoteArtwork = settings.artworkSyncEnabled,
                            onExpand = { showNowPlaying = true },
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSkipNext = viewModel::skipNext,
                        )
                        NavigationBar {
                            AppDestination.entries.forEach { dest ->
                                NavigationBarItem(
                                    selected = destination == dest && !showStorageDashboard,
                                    onClick = {
                                        showStorageDashboard = false
                                        destination = dest
                                    },
                                    icon = { Icon(painterResource(dest.iconRes), contentDescription = dest.label) },
                                    label = { Text(dest.label) },
                                    modifier = Modifier.testTag("nav_${dest.name.lowercase()}"),
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail && !showNowPlaying) {
                    NavigationRail {
                        AppDestination.entries.forEach { dest ->
                            NavigationRailItem(
                                selected = destination == dest && !showStorageDashboard,
                                onClick = {
                                    showStorageDashboard = false
                                    destination = dest
                                },
                                icon = { Icon(painterResource(dest.iconRes), contentDescription = dest.label) },
                                label = { Text(dest.label) },
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        if (showStorageDashboard) {
                            StorageDashboardScreen(
                                allSongs = allSongs,
                                syncState = syncState,
                                artworkStatus = artworkStatus,
                                allowRemoteArtwork = settings.artworkSyncEnabled,
                                onBack = { showStorageDashboard = false },
                                onSyncNow = { viewModel.triggerManualSync(force = true) },
                                onClearArtworkCache = viewModel::clearArtworkCache,
                                onDeleteMetroListAudio = viewModel::deleteMetroListAudio,
                                onPlaySong = viewModel::playSong,
                            )
                        } else {
                            when (destination) {
                                AppDestination.HOME -> HomeScreen(
                                    allSongs = allSongs,
                                    recentlyPlayed = recentlyPlayed,
                                    recentlyAdded = recentlyAdded,
                                    syncState = syncState,
                                    syncProgress = syncProgress,
                                    metroListInstalled = viewModel.isMetroListInstalled(),
                                    allowRemoteArtwork = settings.artworkSyncEnabled,
                                    onSyncNow = { viewModel.triggerManualSync(force = true) },
                                    onPlaySong = viewModel::playSong,
                                    onOpenStorageDashboard = { showStorageDashboard = true },
                                )

                                AppDestination.LIBRARY -> LibraryScreen(
                                    songs = filteredSongs,
                                    albums = albums,
                                    artists = artists,
                                    activeFilter = activeFilter,
                                    sortOrder = sortOrder,
                                    allowRemoteArtwork = settings.artworkSyncEnabled,
                                    onFilterSelected = viewModel::setLibraryFilter,
                                    onSortSelected = viewModel::setSortOrder,
                                    onPlaySong = viewModel::playSong,
                                    onToggleFavorite = viewModel::toggleFavorite,
                                    onAddToPlaylist = { addToPlaylistSong = it },
                                    observeAlbumSongs = viewModel::observeSongsForAlbum,
                                    observeArtistSongs = viewModel::observeSongsForArtist,
                                )

                                AppDestination.PLAYLISTS -> PlaylistsScreen(
                                    playlists = playlists,
                                    favorites = favorites,
                                    history = history,
                                    allowRemoteArtwork = settings.artworkSyncEnabled,
                                    observePlaylistSongs = viewModel::observeSongsInPlaylist,
                                    onCreatePlaylist = viewModel::createPlaylist,
                                    onDeletePlaylist = viewModel::deletePlaylist,
                                    onRemoveSongFromPlaylist = viewModel::removeSongFromPlaylist,
                                    onPlaySong = viewModel::playSong,
                                )

                                AppDestination.SEARCH -> SearchScreen(
                                    query = searchQuery,
                                    songs = searchSongs,
                                    albums = searchAlbums,
                                    artists = searchArtists,
                                    allowRemoteArtwork = settings.artworkSyncEnabled,
                                    onQueryChange = viewModel::setSearchQuery,
                                    onPlaySong = viewModel::playSong,
                                )

                                AppDestination.SETTINGS -> SettingsScreen(
                                    settings = settings,
                                    artworkStatus = artworkStatus,
                                    requiredAudioPermission = viewModel.requiredAudioPermission(),
                                    hasAudioPermission = viewModel.hasAudioPermission(),
                                    metroListInstalled = viewModel.isMetroListInstalled(),
                                    onArtworkSyncToggle = viewModel::setArtworkSyncEnabled,
                                    onSyncAlbumCoversToggle = viewModel::setSyncAlbumCovers,
                                    onSyncArtistImagesToggle = viewModel::setSyncArtistImages,
                                    onSyncMissingOnlyToggle = viewModel::setSyncMissingArtworkOnly,
                                    onScanMediaStoreToggle = viewModel::setScanMediaStoreEnabled,
                                    onOfflineOnlyToggle = viewModel::setOfflineOnlyAudio,
                                    onThemeModeChange = viewModel::setThemeMode,
                                    onManualArtworkSync = viewModel::syncArtworkNow,
                                    onClearArtworkCache = viewModel::clearArtworkCache,
                                    onManualLibrarySync = { viewModel.triggerManualSync(force = true) },
                                    onOpenStorageDashboard = { showStorageDashboard = true },
                                )
                            }
                        }
                    }

                    if (useRail && !showNowPlaying) {
                        MiniPlayerBar(
                            playback = playback,
                            allowRemoteArtwork = settings.artworkSyncEnabled,
                            onExpand = { showNowPlaying = true },
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSkipNext = viewModel::skipNext,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = showNowPlaying && playback.currentSong != null,
                enter = slideInVertically { it },
                exit = slideOutVertically { it },
            ) {
                NowPlayingScreen(
                    playback = playback,
                    allowRemoteArtwork = settings.artworkSyncEnabled,
                    onCollapse = { showNowPlaying = false },
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onSeek = viewModel::seekTo,
                    onSkipNext = viewModel::skipNext,
                    onSkipPrevious = viewModel::skipPrevious,
                    onToggleShuffle = viewModel::toggleShuffle,
                    onCycleRepeat = viewModel::cycleRepeatMode,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onAddToPlaylist = { addToPlaylistSong = it },
                    onSelectQueueIndex = viewModel::skipToQueueIndex,
                    modifier = Modifier.padding(innerPadding),
                )
            }
        }
    }
}
