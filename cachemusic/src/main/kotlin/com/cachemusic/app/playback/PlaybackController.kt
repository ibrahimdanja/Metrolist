package com.cachemusic.app.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.cachemusic.app.data.db.CacheMusicDao
import com.cachemusic.app.data.db.PlaybackHistoryEntity
import com.cachemusic.app.data.db.QueueItemEntity
import com.cachemusic.app.data.db.SongEntity
import com.cachemusic.app.data.model.AudioSourceType
import com.cachemusic.app.data.sync.AudioSourceResolver
import com.cachemusic.app.data.sync.MetroListProviderClient
import com.cachemusic.app.data.sync.ResolvedPlaybackSource
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class PlaybackUiState(
    val currentSong: SongEntity? = null,
    val activeSourceType: AudioSourceType = AudioSourceType.NONE,
    val queue: List<SongEntity> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val errorMessage: String? = null,
)

/**
 * Coordinates MediaController connection to [CacheMusicService], queue persistence,
 * active MetroList reader leases, and automatic local source fallback if a cached track
 * disappears mid-session.
 */
@Singleton
class PlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: CacheMusicDao,
    private val sourceResolver: AudioSourceResolver,
    private val providerClient: MetroListProviderClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var positionTickerJob: Job? = null

    private var activeLeaseAuthority: String? = null
    private var activeLeaseId: String? = null
    private val failedSourcesForCurrentSong = HashMap<String, MutableSet<AudioSourceType>>()

    init {
        connectIfNeeded()
        restorePersistedQueue()
    }

    fun connectIfNeeded() {
        if (controllerFuture != null) return
        val token = SessionToken(context, ComponentName(context, CacheMusicService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                val mediaController = runCatching { future.get() }.getOrNull() ?: return@addListener
                controller = mediaController
                attachPlayerListener(mediaController)
                syncFromPlayer(mediaController)
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private fun restorePersistedQueue() {
        scope.launch(Dispatchers.IO) {
            val savedQueue = dao.getQueueOnce()
            if (savedQueue.isEmpty()) return@launch
            val songsById = dao.getAllSongsOnce().associateBy { it.songId }
            val songs = savedQueue.mapNotNull { songsById[it.songId] }
            if (songs.isNotEmpty() && _state.value.queue.isEmpty()) {
                _state.update {
                    it.copy(
                        queue = songs,
                        currentSong = songs.firstOrNull(),
                        currentIndex = 0,
                        activeSourceType = songs.firstOrNull()?.preferredSourceType ?: AudioSourceType.NONE,
                    )
                }
            }
        }
    }

    fun playSong(song: SongEntity, queue: List<SongEntity> = listOf(song)) {
        val normalizedQueue = if (queue.any { it.songId == song.songId }) queue else listOf(song)
        val startIndex = normalizedQueue.indexOfFirst { it.songId == song.songId }.coerceAtLeast(0)
        failedSourcesForCurrentSong.clear()

        scope.launch {
            connectIfNeeded()
            val resolvedEntries = mutableListOf<Pair<SongEntity, ResolvedPlaybackSource>>()
            for (candidate in normalizedQueue) {
                val resolved = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    sourceResolver.resolvePlayableSource(candidate)
                }
                if (resolved != null) {
                    resolvedEntries.add(candidate to resolved)
                }
            }

            if (resolvedEntries.isEmpty()) {
                _state.update {
                    it.copy(errorMessage = "Audio is no longer available offline")
                }
                return@launch
            }

            val resolvedTargetIdx =
                resolvedEntries.indexOfFirst { it.first.songId == song.songId }.coerceAtLeast(0)
            val currentPair = resolvedEntries[resolvedTargetIdx]

            updateActiveLease(currentPair.second)
            val mediaItems = resolvedEntries.map { (s, src) -> toMediaItem(s, src) }

            val mediaController = controller
            if (mediaController != null) {
                mediaController.setMediaItems(mediaItems, resolvedTargetIdx, 0L)
                mediaController.prepare()
                mediaController.play()
            }

            val resolvedSongs = resolvedEntries.map { it.first }
            _state.update {
                it.copy(
                    currentSong = currentPair.first,
                    activeSourceType = currentPair.second.sourceType,
                    queue = resolvedSongs,
                    currentIndex = resolvedTargetIdx,
                    errorMessage = null,
                )
            }
            persistQueueAndHistory(currentPair.first, currentPair.second.sourceType, resolvedEntries)
        }
    }

    fun togglePlayPause() {
        val c = controller
        if (c == null) {
            val current = _state.value.currentSong ?: return
            playSong(current, _state.value.queue.ifEmpty { listOf(current) })
            return
        }
        if (c.mediaItemCount == 0 && _state.value.currentSong != null) {
            val current = _state.value.currentSong!!
            playSong(current, _state.value.queue.ifEmpty { listOf(current) })
            return
        }
        if (c.isPlaying) c.pause() else c.play()
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun skipNext() {
        controller?.let {
            if (it.hasNextMediaItem()) {
                it.seekToNextMediaItem()
                it.play()
            }
        }
    }

    fun skipPrevious() {
        controller?.let {
            if (it.currentPosition > 3_000L) {
                it.seekTo(0L)
            } else if (it.hasPreviousMediaItem()) {
                it.seekToPreviousMediaItem()
                it.play()
            }
        }
    }

    fun toggleShuffle() {
        val c = controller ?: return
        val next = !c.shuffleModeEnabled
        c.shuffleModeEnabled = next
        _state.update { it.copy(shuffleEnabled = next) }
    }

    fun cycleRepeatMode() {
        val c = controller ?: return
        val next =
            when (c.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        c.repeatMode = next
        _state.update { it.copy(repeatMode = next) }
    }

    fun skipToQueueIndex(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount) {
            c.seekToDefaultPosition(index)
            c.play()
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    private fun attachPlayerListener(player: Player) {
        player.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _state.update { it.copy(isPlaying = isPlaying) }
                    if (isPlaying) startPositionTicker() else stopPositionTicker()
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    val songId = mediaItem?.mediaId ?: return
                    val queue = _state.value.queue
                    val song = queue.find { it.songId == songId } ?: return
                    val sourceKindName = mediaItem.mediaMetadata.extras?.getString("source_type")
                    val sourceType =
                        sourceKindName?.let { runCatching { AudioSourceType.valueOf(it) }.getOrNull() }
                            ?: song.preferredSourceType
                    val idx = player.currentMediaItemIndex
                    _state.update {
                        it.copy(
                            currentSong = song,
                            currentIndex = idx,
                            activeSourceType = sourceType,
                            durationMs = player.duration.takeIf { d -> d > 0L } ?: (song.durationSec * 1000L),
                        )
                    }
                    if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                        scope.launch(Dispatchers.IO) {
                            val authority =
                                if (sourceType == AudioSourceType.MEDIA_STORE) null
                                else providerClient.resolveProviderAuthority()
                            updateLeaseDirect(songId, sourceType, authority)
                            dao.recordSongPlay(songId, System.currentTimeMillis())
                            dao.insertPlaybackHistory(
                                PlaybackHistoryEntity(
                                    songId = song.songId,
                                    title = song.title,
                                    artistNames = song.artistNames,
                                    playedAtMs = System.currentTimeMillis(),
                                    sourceType = sourceType,
                                ),
                            )
                        }
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    handlePlaybackError(error)
                }
            },
        )
    }

    private fun handlePlaybackError(error: PlaybackException) {
        val currentSong = _state.value.currentSong ?: return
        val failedType = _state.value.activeSourceType
        val tried = failedSourcesForCurrentSong.getOrPut(currentSong.songId) { mutableSetOf() }
        tried.add(failedType)

        scope.launch {
            val fallback =
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    sourceResolver.resolvePlayableSource(currentSong, excludeTypes = tried)
                }
            if (fallback != null && controller != null) {
                updateActiveLease(fallback)
                val replacementItem = toMediaItem(currentSong, fallback)
                val idx = controller!!.currentMediaItemIndex.coerceAtLeast(0)
                controller!!.replaceMediaItem(idx, replacementItem)
                controller!!.prepare()
                controller!!.play()
                _state.update {
                    it.copy(
                        activeSourceType = fallback.sourceType,
                        errorMessage = null,
                    )
                }
            } else {
                releaseActiveLease()
                _state.update {
                    it.copy(
                        isPlaying = false,
                        errorMessage = error.message ?: "Playback unavailable for ${currentSong.title}",
                    )
                }
            }
        }
    }

    private fun syncFromPlayer(player: Player) {
        _state.update {
            it.copy(
                isPlaying = player.isPlaying,
                shuffleEnabled = player.shuffleModeEnabled,
                repeatMode = player.repeatMode,
                durationMs = player.duration.takeIf { d -> d > 0L } ?: it.durationMs,
                positionMs = player.currentPosition.coerceAtLeast(0L),
            )
        }
        if (player.isPlaying) startPositionTicker()
    }

    private fun startPositionTicker() {
        if (positionTickerJob?.isActive == true) return
        positionTickerJob =
            scope.launch {
                while (isActive) {
                    val p = controller ?: break
                    _state.update {
                        it.copy(
                            positionMs = p.currentPosition.coerceAtLeast(0L),
                            durationMs = p.duration.takeIf { d -> d > 0L } ?: it.durationMs,
                        )
                    }
                    delay(500L)
                }
            }
    }

    private fun stopPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = null
    }

    private fun updateActiveLease(source: ResolvedPlaybackSource) {
        scope.launch(Dispatchers.IO) {
            updateLeaseDirect(source.songId, source.sourceType, source.providerAuthority)
        }
    }

    private fun updateLeaseDirect(songId: String, sourceType: AudioSourceType, authority: String?) {
        releaseLeaseDirect()
        if (authority == null || sourceType == AudioSourceType.MEDIA_STORE) return
        val kind =
            when (sourceType) {
                AudioSourceType.COMPLETED_DOWNLOAD -> "DOWNLOAD_CACHE"
                AudioSourceType.COMPLETE_STREAM_CACHE -> "PLAYER_CACHE"
                else -> return
            }
        val leaseId = providerClient.openLease(authority, songId, kind)
        if (!leaseId.isNullOrBlank()) {
            activeLeaseAuthority = authority
            activeLeaseId = leaseId
        }
    }

    private fun releaseActiveLease() {
        scope.launch(Dispatchers.IO) { releaseLeaseDirect() }
    }

    private fun releaseLeaseDirect() {
        val auth = activeLeaseAuthority
        val id = activeLeaseId
        activeLeaseAuthority = null
        activeLeaseId = null
        if (auth != null && id != null) {
            providerClient.releaseLease(auth, id)
        }
    }

    private fun persistQueueAndHistory(
        song: SongEntity,
        sourceType: AudioSourceType,
        resolvedEntries: List<Pair<SongEntity, ResolvedPlaybackSource>>,
    ) {
        scope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val queueItems =
                resolvedEntries.mapIndexed { index, (item, src) ->
                    QueueItemEntity(
                        position = index,
                        songId = item.songId,
                        title = item.title,
                        artistNames = item.artistNames,
                        albumTitle = item.albumTitle,
                        durationSec = item.durationSec,
                        artworkUri = item.cachedArtworkPath?.let { Uri.fromFile(File(it)).toString() }
                            ?: item.localArtworkUri,
                        audioUri = src.uri,
                        sourceType = src.sourceType,
                    )
                }
            dao.replaceQueue(queueItems)
            dao.recordSongPlay(song.songId, now)
            dao.insertPlaybackHistory(
                PlaybackHistoryEntity(
                    songId = song.songId,
                    title = song.title,
                    artistNames = song.artistNames,
                    playedAtMs = now,
                    sourceType = sourceType,
                ),
            )
        }
    }

    private fun toMediaItem(song: SongEntity, source: ResolvedPlaybackSource): MediaItem {
        val artworkUri =
            song.cachedArtworkPath?.let { File(it) }?.takeIf { it.exists() }?.let { Uri.fromFile(it) }
                ?: song.localArtworkUri?.let { Uri.parse(it) }
        val extras = Bundle().apply { putString("source_type", source.sourceType.name) }
        val metadata =
            MediaMetadata.Builder()
                .setTitle(song.title)
                .setArtist(song.artistNames)
                .setAlbumTitle(song.albumTitle)
                .setArtworkUri(artworkUri)
                .setExtras(extras)
                .build()
        return MediaItem.Builder()
            .setMediaId(song.songId)
            .setUri(Uri.parse(source.uri))
            .setMediaMetadata(metadata)
            .build()
    }
}
