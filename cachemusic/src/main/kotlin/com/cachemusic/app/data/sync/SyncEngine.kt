package com.cachemusic.app.data.sync

import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.room.withTransaction
import com.cachemusic.app.data.db.AlbumEntity
import com.cachemusic.app.data.db.ArtistEntity
import com.cachemusic.app.data.db.AudioSourceEntity
import com.cachemusic.app.data.db.CacheMusicDao
import com.cachemusic.app.data.db.CacheMusicDatabase
import com.cachemusic.app.data.db.SongArtistCrossRef
import com.cachemusic.app.data.db.SongEntity
import com.cachemusic.app.data.db.SyncStateEntity
import com.cachemusic.app.data.model.AudioSourceType
import com.cachemusic.app.data.model.AvailabilityStatus
import com.cachemusic.app.data.settings.CacheMusicSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

data class SyncProgressState(
    val isSyncing: Boolean = false,
    val lastResultMessage: String? = null,
)

/**
 * Coordinates incremental metadata and availability synchronization from MetroList's
 * ContentProvider and optional device MediaStore without deleting user history or playlists
 * on transient sync failures.
 */
@Singleton
class SyncEngine @Inject constructor(
    private val database: CacheMusicDatabase,
    private val dao: CacheMusicDao,
    private val providerClient: MetroListProviderClient,
    private val mediaStoreScanner: MediaStoreAudioScanner,
    private val audioSourceResolver: AudioSourceResolver,
    private val settingsRepository: CacheMusicSettingsRepository,
) {
    private val syncMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _progress = MutableStateFlow(SyncProgressState())
    val progress: StateFlow<SyncProgressState> = _progress.asStateFlow()

    private var activeObserver: ContentObserver? = null
    private var debounceJob: Job? = null

    fun startObservingProvider() {
        val authority = providerClient.resolveProviderAuthority() ?: return
        if (activeObserver != null) return

        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean, uri: Uri?) {
                    scheduleDebouncedSync()
                }
            }
        activeObserver = observer
        providerClient.registerObserver(authority, observer)
    }

    fun stopObservingProvider() {
        activeObserver?.let {
            providerClient.unregisterObserver(it)
            activeObserver = null
        }
        debounceJob?.cancel()
        debounceJob = null
    }

    private fun scheduleDebouncedSync() {
        debounceJob?.cancel()
        debounceJob =
            scope.launch {
                delay(650L)
                syncNow(force = false)
            }
    }

    suspend fun syncNow(force: Boolean = false): Result<SyncStateEntity> =
        syncMutex.withLock {
            _progress.value = _progress.value.copy(isSyncing = true)
            try {
                val settings = settingsRepository.settings.first()
                val existingState = dao.getSyncState()
                val authority = providerClient.resolveProviderAuthority()

                val providerSnapshot =
                    if (authority != null) {
                        providerClient.fetchStorageSnapshot(authority).getOrNull()
                    } else {
                        null
                    }

                val revisionUnchanged =
                    !force &&
                        authority != null &&
                        providerSnapshot != null &&
                        existingState != null &&
                        existingState.providerAuthority == authority &&
                        existingState.lastRevision == providerSnapshot.revision &&
                        existingState.lastSyncStatus == "SUCCESS" &&
                        !settings.scanMediaStoreEnabled

                if (revisionUnchanged) {
                    val refreshed =
                        existingState.copy(lastSyncMs = System.currentTimeMillis())
                    dao.upsertSyncState(refreshed)
                    _progress.value = SyncProgressState(isSyncing = false, lastResultMessage = "Up to date")
                    return@withLock Result.success(refreshed)
                }

                val providerResult =
                    if (authority != null) {
                        providerClient.fetchTracks(authority)
                    } else {
                        Result.failure(IllegalStateException("MetroList provider not installed or unreachable"))
                    }

                val mediaStoreTracks =
                    if (settings.scanMediaStoreEnabled) {
                        mediaStoreScanner.scanSharedAudio()
                    } else {
                        emptyList()
                    }

                // If provider failed and we have no MediaStore data, preserve existing DB cleanly.
                if (providerResult.isFailure && !settings.scanMediaStoreEnabled) {
                    val errorMsg = providerResult.exceptionOrNull()?.message ?: "Provider sync failed"
                    val failedState =
                        (existingState ?: SyncStateEntity()).copy(
                            providerAuthority = authority,
                            lastSyncMs = System.currentTimeMillis(),
                            lastSyncStatus = "ERROR",
                            lastErrorMessage = errorMsg,
                        )
                    dao.upsertSyncState(failedState)
                    _progress.value = SyncProgressState(isSyncing = false, lastResultMessage = errorMsg)
                    return@withLock Result.failure(providerResult.exceptionOrNull()!!)
                }

                val providerTracks = providerResult.getOrDefault(emptyList())
                val mergedState =
                    reconcileDatabase(
                        authority = authority,
                        providerTracks = providerTracks,
                        providerSnapshot = providerSnapshot,
                        mediaStoreTracks = mediaStoreTracks,
                        scanMediaStoreEnabled = settings.scanMediaStoreEnabled,
                        providerSucceeded = providerResult.isSuccess,
                        providerError = providerResult.exceptionOrNull()?.message,
                    )
                _progress.value =
                    SyncProgressState(
                        isSyncing = false,
                        lastResultMessage = "Synced ${mergedState.completedDownloadsCount + mergedState.completeStreamCacheCount + mergedState.mediaStoreCount} offline tracks",
                    )
                Result.success(mergedState)
            } catch (t: Throwable) {
                val existing = dao.getSyncState() ?: SyncStateEntity()
                val errState =
                    existing.copy(
                        lastSyncMs = System.currentTimeMillis(),
                        lastSyncStatus = "ERROR",
                        lastErrorMessage = t.message ?: "Sync failed",
                    )
                runCatching { dao.upsertSyncState(errState) }
                _progress.value = SyncProgressState(isSyncing = false, lastResultMessage = t.message)
                Result.failure(t)
            }
        }

    private suspend fun reconcileDatabase(
        authority: String?,
        providerTracks: List<ProviderTrackRecord>,
        providerSnapshot: ProviderStorageSnapshot?,
        mediaStoreTracks: List<MediaStoreTrack>,
        scanMediaStoreEnabled: Boolean,
        providerSucceeded: Boolean,
        providerError: String?,
    ): SyncStateEntity {
        val now = System.currentTimeMillis()
        val existingSongs = dao.getAllSongsOnce().associateBy { it.songId }
        val sourcesBySongId = LinkedHashMap<String, MutableList<AudioSourceEntity>>()
        val candidateMeta = LinkedHashMap<String, SongEntity>()
        val artistMap = LinkedHashMap<String, ArtistEntity>()
        val songArtistRefs = mutableListOf<SongArtistCrossRef>()
        val albumAccumulators = LinkedHashMap<String, MutableList<SongEntity>>()

        // 1. Ingest MetroList entries (preserving existing play stats & favorites)
        for (record in providerTracks) {
            val sourceType = AudioSourceType.fromProvider(record.classification)
            val prev = existingSongs[record.songId]
            val song =
                SongEntity(
                    songId = record.songId,
                    title = record.title,
                    artistNames = record.artistNames,
                    albumId = record.albumId,
                    albumTitle = record.albumTitle,
                    albumYear = record.albumYear,
                    durationSec = record.durationSec,
                    explicit = record.explicit,
                    thumbnailUrl = record.thumbnailUrl ?: prev?.thumbnailUrl,
                    localArtworkUri = record.localArtworkUri ?: prev?.localArtworkUri,
                    cachedArtworkPath = prev?.cachedArtworkPath,
                    preferredSourceType = sourceType,
                    availabilityStatus =
                        when {
                            record.isPlayable && sourceType.isPlayableOffline -> AvailabilityStatus.AVAILABLE
                            sourceType == AudioSourceType.PARTIAL_STREAM_CACHE -> AvailabilityStatus.PARTIAL
                            else -> AvailabilityStatus.UNAVAILABLE
                        },
                    audioUri = record.audioUri.takeIf { record.isPlayable && AudioSourceResolver.isSafeLocalUri(it) },
                    contentLength = record.contentLength,
                    cachedBytes = record.cachedBytes,
                    mimeType = record.mimeType,
                    bitrate = record.bitrate,
                    sampleRate = record.sampleRate,
                    loudnessDb = record.loudnessDb,
                    dateAddedMs = record.dateAddedMs.takeIf { it > 0L } ?: prev?.dateAddedMs ?: now,
                    lastModifiedMs = record.lastModifiedMs.takeIf { it > 0L } ?: now,
                    lastPlayedMs = prev?.lastPlayedMs ?: 0L,
                    playCount = prev?.playCount ?: 0,
                    isFavorite = prev?.isFavorite ?: false,
                )
            candidateMeta[record.songId] = song

            if (AudioSourceResolver.isSafeLocalUri(record.audioUri)) {
                sourcesBySongId.getOrPut(record.songId) { mutableListOf() }.add(
                    AudioSourceEntity(
                        id = "${record.songId}:${sourceType.name}",
                        songId = record.songId,
                        sourceType = sourceType,
                        uri = record.audioUri,
                        classification = record.classification,
                        isPlayable = record.isPlayable && sourceType.isPlayableOffline,
                        contentLength = record.contentLength,
                        cachedBytes = record.cachedBytes,
                        mimeType = record.mimeType,
                        bitrate = record.bitrate,
                        sampleRate = record.sampleRate,
                        lastVerifiedMs = now,
                    ),
                )
            }

            if (record.artists.isNotEmpty()) {
                record.artists.forEachIndexed { idx, artist ->
                    val existingArtist = artistMap[artist.id]
                    artistMap[artist.id] =
                        ArtistEntity(
                            artistId = artist.id,
                            name = artist.name,
                            thumbnailUrl = artist.thumbnailUrl ?: existingArtist?.thumbnailUrl,
                            cachedArtworkPath = existingArtist?.cachedArtworkPath,
                            songCount = (existingArtist?.songCount ?: 0) + 1,
                        )
                    songArtistRefs.add(
                        SongArtistCrossRef(
                            songId = record.songId,
                            artistId = artist.id,
                            position = idx,
                        ),
                    )
                }
            } else {
                val fallbackArtistId = "local_artist_${record.artistNames.lowercase().hashCode()}"
                val existingArtist = artistMap[fallbackArtistId]
                artistMap[fallbackArtistId] =
                    ArtistEntity(
                        artistId = fallbackArtistId,
                        name = record.artistNames,
                        songCount = (existingArtist?.songCount ?: 0) + 1,
                    )
                songArtistRefs.add(
                    SongArtistCrossRef(
                        songId = record.songId,
                        artistId = fallbackArtistId,
                        position = 0,
                    ),
                )
            }

            if (!record.albumId.isNullOrBlank() && !record.albumTitle.isNullOrBlank()) {
                albumAccumulators.getOrPut(record.albumId) { mutableListOf() }.add(song)
            }
        }

        // 2. Ingest optional MediaStore tracks (lowest source priority #3)
        for (ms in mediaStoreTracks) {
            val prev = existingSongs[ms.songId]
            val song =
                candidateMeta[ms.songId] ?: SongEntity(
                    songId = ms.songId,
                    title = ms.title,
                    artistNames = ms.artistName,
                    albumId = ms.albumId,
                    albumTitle = ms.albumTitle,
                    durationSec = ms.durationSec,
                    thumbnailUrl = ms.artworkUri,
                    localArtworkUri = ms.artworkUri,
                    cachedArtworkPath = prev?.cachedArtworkPath,
                    preferredSourceType = AudioSourceType.MEDIA_STORE,
                    availabilityStatus = AvailabilityStatus.AVAILABLE,
                    audioUri = ms.contentUri,
                    contentLength = ms.sizeBytes,
                    cachedBytes = ms.sizeBytes,
                    mimeType = ms.mimeType,
                    dateAddedMs = ms.dateAddedMs.takeIf { it > 0L } ?: prev?.dateAddedMs ?: now,
                    lastModifiedMs = now,
                    lastPlayedMs = prev?.lastPlayedMs ?: 0L,
                    playCount = prev?.playCount ?: 0,
                    isFavorite = prev?.isFavorite ?: false,
                )
            candidateMeta[ms.songId] = song
            sourcesBySongId.getOrPut(ms.songId) { mutableListOf() }.add(
                AudioSourceEntity(
                    id = "${ms.songId}:${AudioSourceType.MEDIA_STORE.name}",
                    songId = ms.songId,
                    sourceType = AudioSourceType.MEDIA_STORE,
                    uri = ms.contentUri,
                    classification = "MEDIA_STORE",
                    isPlayable = true,
                    contentLength = ms.sizeBytes,
                    cachedBytes = ms.sizeBytes,
                    mimeType = ms.mimeType,
                    bitrate = null,
                    sampleRate = null,
                    lastVerifiedMs = now,
                ),
            )
            if (!ms.albumId.isNullOrBlank() && !ms.albumTitle.isNullOrBlank()) {
                albumAccumulators.getOrPut(ms.albumId) { mutableListOf() }.add(song)
            }
        }

        // 3. Reconcile songs that vanished from MetroList (preserve metadata/history, mark UNAVAILABLE unless still in MediaStore)
        val reconciledSongs = mutableListOf<SongEntity>()
        val reconciledSources = mutableListOf<AudioSourceEntity>()

        for ((songId, song) in candidateMeta) {
            val sources = sourcesBySongId[songId].orEmpty()
            reconciledSources.addAll(sources)
            val bestSource = audioSourceResolver.electPreferredSource(sources)
            if (bestSource != null) {
                reconciledSongs.add(
                    song.copy(
                        preferredSourceType = bestSource.sourceType,
                        availabilityStatus = AvailabilityStatus.AVAILABLE,
                        audioUri = bestSource.uri,
                        contentLength = bestSource.contentLength,
                        cachedBytes = bestSource.cachedBytes,
                        mimeType = bestSource.mimeType ?: song.mimeType,
                    ),
                )
            } else {
                val hasPartial = sources.any { it.sourceType == AudioSourceType.PARTIAL_STREAM_CACHE }
                reconciledSongs.add(
                    song.copy(
                        preferredSourceType =
                            if (hasPartial) AudioSourceType.PARTIAL_STREAM_CACHE else AudioSourceType.NONE,
                        availabilityStatus =
                            if (hasPartial) AvailabilityStatus.PARTIAL else AvailabilityStatus.UNAVAILABLE,
                        audioUri = null,
                    ),
                )
            }
        }

        if (providerSucceeded) {
            for ((songId, prev) in existingSongs) {
                if (songId !in candidateMeta) {
                    val isMediaStoreEntry = songId.startsWith("ms_")
                    if (!isMediaStoreEntry || scanMediaStoreEnabled) {
                        reconciledSongs.add(
                            prev.copy(
                                preferredSourceType = AudioSourceType.NONE,
                                availabilityStatus = AvailabilityStatus.UNAVAILABLE,
                                audioUri = null,
                                lastModifiedMs = now,
                            ),
                        )
                    }
                }
            }
        }

        val albums =
            albumAccumulators.map { (albumId, songs) ->
                val first = songs.first()
                AlbumEntity(
                    albumId = albumId,
                    title = first.albumTitle ?: "Unknown Album",
                    artistNames = first.artistNames,
                    year = first.albumYear,
                    thumbnailUrl = songs.firstNotNullOfOrNull { it.thumbnailUrl ?: it.localArtworkUri },
                    songCount = songs.distinctBy { it.songId }.size,
                    totalDurationSec = songs.distinctBy { it.songId }.sumOf { it.durationSec.coerceAtLeast(0) },
                )
            }

        val syncState =
            SyncStateEntity(
                id = 1,
                providerAuthority = authority,
                lastRevision = providerSnapshot?.revision ?: 0L,
                lastSyncMs = now,
                lastSyncStatus = if (providerSucceeded) "SUCCESS" else "PARTIAL",
                lastErrorMessage = providerError,
                completedDownloadsCount = reconciledSongs.count {
                    it.availabilityStatus == AvailabilityStatus.AVAILABLE &&
                        it.preferredSourceType == AudioSourceType.COMPLETED_DOWNLOAD
                },
                completeStreamCacheCount = reconciledSongs.count {
                    it.availabilityStatus == AvailabilityStatus.AVAILABLE &&
                        it.preferredSourceType == AudioSourceType.COMPLETE_STREAM_CACHE
                },
                partialStreamCacheCount =
                    providerSnapshot?.partialStreamCacheCount
                        ?: reconciledSongs.count { it.availabilityStatus == AvailabilityStatus.PARTIAL },
                mediaStoreCount = reconciledSongs.count {
                    it.availabilityStatus == AvailabilityStatus.AVAILABLE &&
                        it.preferredSourceType == AudioSourceType.MEDIA_STORE
                },
                unavailableCount = reconciledSongs.count { it.availabilityStatus == AvailabilityStatus.UNAVAILABLE },
                downloadCacheBytes = providerSnapshot?.downloadCacheBytes ?: 0L,
                playerCacheBytes = providerSnapshot?.playerCacheBytes ?: 0L,
            )

        database.withTransaction {
            val staleSourceTypes = mutableListOf<AudioSourceType>()
            if (providerSucceeded) {
                staleSourceTypes.add(AudioSourceType.COMPLETED_DOWNLOAD)
                staleSourceTypes.add(AudioSourceType.COMPLETE_STREAM_CACHE)
                staleSourceTypes.add(AudioSourceType.PARTIAL_STREAM_CACHE)
                staleSourceTypes.add(AudioSourceType.NONE)
            }
            if (scanMediaStoreEnabled) {
                staleSourceTypes.add(AudioSourceType.MEDIA_STORE)
            }
            if (staleSourceTypes.isNotEmpty()) {
                dao.deleteSourcesByTypes(staleSourceTypes)
            }
            dao.upsertSongs(reconciledSongs)
            dao.upsertAudioSources(reconciledSources)
            dao.upsertArtists(artistMap.values.toList())
            dao.upsertSongArtistRefs(songArtistRefs)
            dao.upsertAlbums(albums)
            dao.upsertSyncState(syncState)
        }

        return syncState
    }
}
