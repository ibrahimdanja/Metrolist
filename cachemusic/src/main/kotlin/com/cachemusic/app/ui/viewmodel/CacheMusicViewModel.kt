package com.cachemusic.app.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cachemusic.app.data.db.AlbumEntity
import com.cachemusic.app.data.db.ArtistEntity
import com.cachemusic.app.data.db.CacheMusicDao
import com.cachemusic.app.data.db.PlaybackHistoryEntity
import com.cachemusic.app.data.db.PlaylistEntity
import com.cachemusic.app.data.db.PlaylistSongCrossRef
import com.cachemusic.app.data.db.PlaylistWithCount
import com.cachemusic.app.data.db.SongEntity
import com.cachemusic.app.data.db.SyncStateEntity
import com.cachemusic.app.data.model.AudioSourceType
import com.cachemusic.app.data.model.AvailabilityStatus
import com.cachemusic.app.data.model.LibraryFilter
import com.cachemusic.app.data.model.SortOrder
import com.cachemusic.app.data.settings.CacheMusicSettings
import com.cachemusic.app.data.settings.CacheMusicSettingsRepository
import com.cachemusic.app.data.sync.ArtworkSyncManager
import com.cachemusic.app.data.sync.ArtworkSyncStatus
import com.cachemusic.app.data.sync.MediaStoreAudioScanner
import com.cachemusic.app.data.sync.MetroListProviderClient
import com.cachemusic.app.data.sync.SyncEngine
import com.cachemusic.app.data.sync.SyncProgressState
import com.cachemusic.app.playback.PlaybackController
import com.cachemusic.app.playback.PlaybackUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class CacheMusicViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: CacheMusicDao,
    private val syncEngine: SyncEngine,
    private val artworkSyncManager: ArtworkSyncManager,
    private val settingsRepository: CacheMusicSettingsRepository,
    private val playbackController: PlaybackController,
    private val providerClient: MetroListProviderClient,
    private val mediaStoreScanner: MediaStoreAudioScanner,
) : ViewModel() {
    val playbackState: StateFlow<PlaybackUiState> = playbackController.state
    val syncProgress: StateFlow<SyncProgressState> = syncEngine.progress
    val artworkStatus: StateFlow<ArtworkSyncStatus> = artworkSyncManager.status

    val settings: StateFlow<CacheMusicSettings> =
        settingsRepository.settings.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            CacheMusicSettings(),
        )

    val syncState: StateFlow<SyncStateEntity?> =
        dao.observeSyncState().stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            null,
        )

    private val _libraryFilter = MutableStateFlow(LibraryFilter.AVAILABLE_OFFLINE)
    val libraryFilter: StateFlow<LibraryFilter> = _libraryFilter.asStateFlow()

    private val _sortOrder = MutableStateFlow(SortOrder.RECENTLY_ADDED)
    val sortOrder: StateFlow<SortOrder> = _sortOrder.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    val allSongs: StateFlow<List<SongEntity>> =
        dao.observeAllSongs().stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            emptyList(),
        )

    val filteredSongs: StateFlow<List<SongEntity>> =
        combine(dao.observeAllSongs(), _libraryFilter, _sortOrder) { songs, filter, sort ->
            val filtered =
                when (filter) {
                    LibraryFilter.ALL -> songs
                    LibraryFilter.DOWNLOADED -> songs.filter {
                        it.availabilityStatus == AvailabilityStatus.AVAILABLE &&
                            it.preferredSourceType == AudioSourceType.COMPLETED_DOWNLOAD
                    }
                    LibraryFilter.CACHED -> songs.filter {
                        it.availabilityStatus == AvailabilityStatus.AVAILABLE &&
                            it.preferredSourceType == AudioSourceType.COMPLETE_STREAM_CACHE
                    }
                    LibraryFilter.DEVICE -> songs.filter {
                        it.availabilityStatus == AvailabilityStatus.AVAILABLE &&
                            it.preferredSourceType == AudioSourceType.MEDIA_STORE
                    }
                    LibraryFilter.AVAILABLE_OFFLINE -> songs.filter {
                        it.availabilityStatus == AvailabilityStatus.AVAILABLE
                    }
                    LibraryFilter.PARTIAL_OR_UNAVAILABLE -> songs.filter {
                        it.availabilityStatus != AvailabilityStatus.AVAILABLE
                    }
                }
            when (sort) {
                SortOrder.RECENTLY_ADDED -> filtered.sortedByDescending { it.dateAddedMs }
                SortOrder.TITLE -> filtered.sortedBy { it.title.lowercase() }
                SortOrder.ARTIST -> filtered.sortedBy { it.artistNames.lowercase() }
                SortOrder.DURATION -> filtered.sortedByDescending { it.durationSec }
                SortOrder.MOST_PLAYED -> filtered.sortedByDescending { it.playCount }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentlyPlayed: StateFlow<List<SongEntity>> =
        dao.observeRecentlyPlayed(10).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentlyAdded: StateFlow<List<SongEntity>> =
        dao.observeRecentlyAdded(12).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteSongs: StateFlow<List<SongEntity>> =
        dao.observeFavorites().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val albums: StateFlow<List<AlbumEntity>> =
        dao.observeAlbums().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val artists: StateFlow<List<ArtistEntity>> =
        dao.observeArtists().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlists: StateFlow<List<PlaylistWithCount>> =
        dao.observePlaylists().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playbackHistory: StateFlow<List<PlaybackHistoryEntity>> =
        dao.observePlaybackHistory(40).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val searchResultsSongs: StateFlow<List<SongEntity>> =
        _searchQuery
            .flatMapLatest { q ->
                if (q.isBlank()) flowOf(emptyList()) else dao.searchSongs(q.trim())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val searchResultsAlbums: StateFlow<List<AlbumEntity>> =
        _searchQuery
            .flatMapLatest { q ->
                if (q.isBlank()) flowOf(emptyList()) else dao.searchAlbums(q.trim())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val searchResultsArtists: StateFlow<List<ArtistEntity>> =
        _searchQuery
            .flatMapLatest { q ->
                if (q.isBlank()) flowOf(emptyList()) else dao.searchArtists(q.trim())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            artworkSyncManager.refreshStats()
        }
    }

    fun observeSongsForAlbum(albumId: String): Flow<List<SongEntity>> = dao.observeSongsForAlbum(albumId)

    fun observeSongsForArtist(artistId: String): Flow<List<SongEntity>> = dao.observeSongsForArtist(artistId)

    fun observeSongsInPlaylist(playlistId: String): Flow<List<SongEntity>> = dao.observeSongsInPlaylist(playlistId)

    fun setLibraryFilter(filter: LibraryFilter) {
        _libraryFilter.value = filter
    }

    fun setSortOrder(sort: SortOrder) {
        _sortOrder.value = sort
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearBanner() {
        _statusBanner.value = null
        playbackController.clearError()
    }

    fun triggerManualSync(force: Boolean = true) {
        viewModelScope.launch {
            val result = syncEngine.syncNow(force = force)
            if (result.isFailure) {
                _statusBanner.value = result.exceptionOrNull()?.message ?: "Unable to connect to MetroList"
            }
        }
    }

    fun playSong(song: SongEntity, queue: List<SongEntity>) {
        if (song.availabilityStatus != AvailabilityStatus.AVAILABLE) {
            _statusBanner.value = "Track is incomplete or unavailable offline"
            return
        }
        val playableQueue = queue.filter { it.availabilityStatus == AvailabilityStatus.AVAILABLE }
        playbackController.playSong(song, playableQueue.ifEmpty { listOf(song) })
    }

    fun togglePlayPause() = playbackController.togglePlayPause()

    fun seekTo(positionMs: Long) = playbackController.seekTo(positionMs)

    fun skipNext() = playbackController.skipNext()

    fun skipPrevious() = playbackController.skipPrevious()

    fun toggleShuffle() = playbackController.toggleShuffle()

    fun cycleRepeatMode() = playbackController.cycleRepeatMode()

    fun skipToQueueIndex(index: Int) = playbackController.skipToQueueIndex(index)

    fun toggleFavorite(song: SongEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.setFavorite(song.songId, !song.isFavorite)
        }
    }

    fun createPlaylist(name: String, description: String = "") {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            dao.upsertPlaylist(
                PlaylistEntity(
                    playlistId = UUID.randomUUID().toString(),
                    name = trimmed,
                    description = description.trim(),
                    createdAtMs = now,
                    updatedAtMs = now,
                ),
            )
        }
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            dao.renamePlaylist(playlistId, trimmed, System.currentTimeMillis())
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deletePlaylist(playlistId)
        }
    }

    fun addSongToPlaylist(playlistId: String, songId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val pos = dao.nextPlaylistPosition(playlistId)
            dao.upsertPlaylistSong(
                PlaylistSongCrossRef(
                    playlistId = playlistId,
                    songId = songId,
                    position = pos,
                    addedAtMs = System.currentTimeMillis(),
                ),
            )
            _statusBanner.value = "Added to playlist"
        }
    }

    fun removeSongFromPlaylist(playlistId: String, songId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.removeSongFromPlaylist(playlistId, songId)
        }
    }

    fun deleteMetroListAudio(song: SongEntity, targetScope: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val authority = providerClient.resolveProviderAuthority()
            if (authority == null) {
                _statusBanner.value = "MetroList provider unavailable"
                return@launch
            }
            val result = providerClient.deleteAudio(authority, song.songId, targetScope, confirmed = true)
            result.onSuccess { res ->
                if (res.deleted) {
                    _statusBanner.value = "Removed MetroList audio for ${song.title}"
                    syncEngine.syncNow(force = true)
                } else {
                    _statusBanner.value =
                        when (res.denyReason) {
                            "active_reader_lease" -> "Cannot delete while track is actively playing"
                            else -> "Could not remove audio (${res.denyReason ?: "unknown"})"
                        }
                }
            }.onFailure { err ->
                _statusBanner.value = err.message ?: "Delete failed"
            }
        }
    }

    // Settings & Artwork Controls
    fun setArtworkSyncEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setArtworkSyncEnabled(enabled) }
    }

    fun setSyncAlbumCovers(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setSyncAlbumCovers(enabled) }
    }

    fun setSyncArtistImages(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setSyncArtistImages(enabled) }
    }

    fun setSyncMissingArtworkOnly(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setSyncMissingArtworkOnly(enabled) }
    }

    fun setScanMediaStoreEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setScanMediaStoreEnabled(enabled)
            if (enabled) syncEngine.syncNow(force = true)
        }
    }

    fun setOfflineOnlyAudio(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setOfflineOnlyAudio(enabled) }
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun syncArtworkNow() {
        viewModelScope.launch {
            val count = artworkSyncManager.syncArtwork(manualTrigger = true)
            _statusBanner.value = "Updated $count artwork items"
        }
    }

    fun clearArtworkCache() {
        viewModelScope.launch {
            artworkSyncManager.clearArtworkCache()
            _statusBanner.value = "Cleared local artwork cache"
        }
    }

    fun requiredAudioPermission(): String = mediaStoreScanner.requiredPermission()

    fun hasAudioPermission(): Boolean = mediaStoreScanner.hasAudioPermission()

    fun isMetroListInstalled(): Boolean = providerClient.resolveProviderAuthority() != null
}
