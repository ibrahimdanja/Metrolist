/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.integration.cachemusic

import android.content.Context
import android.os.Build
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.DownloadService
import coil3.imageLoader
import com.metrolist.music.db.MusicDatabase
import com.metrolist.music.db.entities.Song
import com.metrolist.music.di.DownloadCache
import com.metrolist.music.di.PlayerCache
import com.metrolist.music.playback.ExoDownloadService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton

data class IndexedAudioEntry(
    val songId: String,
    val title: String,
    val artistNames: String,
    val artistIds: String,
    val artistJson: String,
    val albumId: String?,
    val albumTitle: String?,
    val albumYear: Int?,
    val albumThumbnailUrl: String?,
    val thumbnailUrl: String?,
    val durationSec: Int,
    val explicit: Boolean,
    val isVideo: Boolean,
    val isEpisode: Boolean,
    val classification: AudioClassification,
    val sourceKind: AudioSourceKind,
    val contentLength: Long,
    val cachedBytes: Long,
    val spanCount: Int,
    val mimeType: String?,
    val codecs: String?,
    val bitrate: Int?,
    val sampleRate: Int?,
    val loudnessDb: Double?,
    val perceptualLoudnessDb: Double?,
    val dateAddedMs: Long,
    val lastModifiedMs: Long,
    val hasLocalArtwork: Boolean,
)

data class StorageSummary(
    val completedDownloadCount: Int,
    val completeStreamCacheCount: Int,
    val partialStreamCacheCount: Int,
    val missingCount: Int,
    val invalidCount: Int,
    val downloadCacheBytes: Long,
    val playerCacheBytes: Long,
    val activeLeaseCount: Int,
    val revision: Long,
    val lastUpdatedMs: Long,
)

data class DeletionOutcome(
    val deleted: Boolean,
    val denyReason: String? = null,
)

/**
 * Coordinates discovery, classification, deduplication, and authorized deletion across
 * MetroList's download store, streaming cache, and Room metadata database.
 */
@Singleton
class AudioAccessManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val downloadRepository: DownloadRepository,
    private val cacheIndexRepository: CacheIndexRepository,
    @DownloadCache private val downloadCache: Cache,
    @PlayerCache private val playerCache: Cache,
    private val readerLeaseManager: ReaderLeaseManager,
    private val cacheChangeNotifier: CacheChangeNotifier,
) {
    fun listEntries(
        completeOnly: Boolean = false,
        sourceFilter: String? = null,
    ): List<IndexedAudioEntry> {
        val songsById = loadSongsIndex()
        val downloads = downloadRepository.listDownloads { id -> songsById[id] }
        val playerCacheKeys = cacheIndexRepository.getCachedKeys()

        val allIds = LinkedHashSet<String>()
        allIds.addAll(downloads.keys)
        allIds.addAll(playerCacheKeys)
        // Include songs flagged in Room as downloaded/cached so MISSING/INVALID states are visible in diagnostics.
        songsById.values.forEach { song ->
            if (song.song.isDownloaded || song.song.dateDownload != null || song.song.isCached) {
                allIds.add(song.song.id)
            }
        }

        val results = ArrayList<IndexedAudioEntry>(allIds.size)
        for (songId in allIds) {
            val song = songsById[songId]
            val downloadRecord = downloads[songId]
            val playerInspection =
                if (songId in playerCacheKeys) {
                    cacheIndexRepository.inspectSong(songId, song)
                } else {
                    null
                }

            val entry = buildEntry(songId, song, downloadRecord, playerInspection) ?: continue
            if (completeOnly && !entry.classification.isPlayable) continue
            if (!matchesSourceFilter(entry, sourceFilter)) continue
            results.add(entry)
        }

        return results.sortedWith(
            compareByDescending<IndexedAudioEntry> { it.classification == AudioClassification.COMPLETED_DOWNLOAD }
                .thenByDescending { it.classification == AudioClassification.COMPLETE_STREAM_CACHE }
                .thenByDescending { it.lastModifiedMs }
                .thenBy { it.title.lowercase() },
        )
    }

    fun getEntry(songId: String): IndexedAudioEntry? {
        val song = cacheIndexRepository.loadSongMetadata(songId)
        val downloadRecord = downloadRepository.inspectDownload(songId, song)
        val playerInspection =
            if (songId in cacheIndexRepository.getCachedKeys()) {
                cacheIndexRepository.inspectSong(songId, song)
            } else {
                null
            }
        return buildEntry(songId, song, downloadRecord, playerInspection)
    }

    fun getStorageSummary(): StorageSummary {
        val entries = listEntries(completeOnly = false, sourceFilter = null)
        return StorageSummary(
            completedDownloadCount = entries.count { it.classification == AudioClassification.COMPLETED_DOWNLOAD },
            completeStreamCacheCount = entries.count { it.classification == AudioClassification.COMPLETE_STREAM_CACHE },
            partialStreamCacheCount = entries.count { it.classification == AudioClassification.PARTIAL_STREAM_CACHE },
            missingCount = entries.count { it.classification == AudioClassification.MISSING },
            invalidCount = entries.count { it.classification == AudioClassification.INVALID },
            downloadCacheBytes = downloadRepository.cacheSpaceBytes(),
            playerCacheBytes = cacheIndexRepository.cacheSpaceBytes(),
            activeLeaseCount = readerLeaseManager.activeLeaseCount(),
            revision = cacheChangeNotifier.currentRevision(),
            lastUpdatedMs = cacheChangeNotifier.lastUpdatedMs,
        )
    }

    fun verifyIntegrity(songId: String): IndexedAudioEntry? = getEntry(songId)

    /**
     * Removes a track's cached/downloaded bytes ONLY on explicit confirmed user action and
     * refuses deletion while an active [ReaderLeaseManager] lease holds the track.
     */
    fun deleteAudio(
        songId: String,
        targetScope: String,
        confirmed: Boolean,
    ): DeletionOutcome {
        if (!confirmed) {
            return DeletionOutcome(deleted = false, denyReason = "explicit_confirmation_required")
        }

        val scopeNormalized = targetScope.uppercase()
        val checkSource =
            when (scopeNormalized) {
                CacheMusicContract.SCOPE_DOWNLOAD_CACHE -> AudioSourceKind.DOWNLOAD_CACHE
                CacheMusicContract.SCOPE_PLAYER_CACHE -> AudioSourceKind.PLAYER_CACHE
                else -> null
            }
        if (readerLeaseManager.isLeased(songId, checkSource)) {
            return DeletionOutcome(deleted = false, denyReason = "active_reader_lease")
        }

        var deletedAny = false
        if (scopeNormalized == CacheMusicContract.SCOPE_DOWNLOAD_CACHE ||
            scopeNormalized == CacheMusicContract.SCOPE_ALL
        ) {
            runCatching {
                DownloadService.sendRemoveDownload(
                    context,
                    ExoDownloadService::class.java,
                    songId,
                    false,
                )
            }
            runCatching {
                downloadCache.removeResource(songId)
                deletedAny = true
            }
            runCatching {
                database.updateDownloadedInfo(songId, false, null)
            }
        }

        if (scopeNormalized == CacheMusicContract.SCOPE_PLAYER_CACHE ||
            scopeNormalized == CacheMusicContract.SCOPE_ALL
        ) {
            runCatching {
                playerCache.removeResource(songId)
                deletedAny = true
            }
            runCatching {
                database.getSongByIdBlocking(songId)?.let { existing ->
                    if (!existing.song.isDownloaded) {
                        database.query {
                            update(existing.song.copy(dateDownload = null, isCached = false))
                        }
                    }
                }
            }
        }

        if (deletedAny) {
            cacheChangeNotifier.notifyTrackChanged(songId)
        }
        return DeletionOutcome(deleted = deletedAny, denyReason = if (deletedAny) null else "nothing_to_delete")
    }

    private fun buildEntry(
        songId: String,
        song: Song?,
        downloadRecord: DownloadRecord?,
        playerInspection: SpanInspection?,
    ): IndexedAudioEntry? {
        val dlInspection = downloadRecord?.inspection
        val (classification, sourceKind, chosenInspection) =
            when {
                dlInspection?.classification == AudioClassification.COMPLETED_DOWNLOAD ->
                    Triple(AudioClassification.COMPLETED_DOWNLOAD, AudioSourceKind.DOWNLOAD_CACHE, dlInspection)

                playerInspection?.classification == AudioClassification.COMPLETE_STREAM_CACHE ->
                    Triple(AudioClassification.COMPLETE_STREAM_CACHE, AudioSourceKind.PLAYER_CACHE, playerInspection)

                dlInspection?.classification == AudioClassification.PARTIAL_STREAM_CACHE ->
                    Triple(AudioClassification.PARTIAL_STREAM_CACHE, AudioSourceKind.DOWNLOAD_CACHE, dlInspection)

                playerInspection?.classification == AudioClassification.PARTIAL_STREAM_CACHE ->
                    Triple(AudioClassification.PARTIAL_STREAM_CACHE, AudioSourceKind.PLAYER_CACHE, playerInspection)

                dlInspection?.classification == AudioClassification.INVALID ->
                    Triple(AudioClassification.INVALID, AudioSourceKind.DOWNLOAD_CACHE, dlInspection)

                playerInspection?.classification == AudioClassification.INVALID ->
                    Triple(AudioClassification.INVALID, AudioSourceKind.PLAYER_CACHE, playerInspection)

                song != null && (song.song.isDownloaded || song.song.dateDownload != null || song.song.isCached) ->
                    Triple(
                        AudioClassification.MISSING,
                        if (song.song.isDownloaded) AudioSourceKind.DOWNLOAD_CACHE else AudioSourceKind.PLAYER_CACHE,
                        SpanInspection(
                            classification = AudioClassification.MISSING,
                            contentLength = song.format?.contentLength ?: 0L,
                            cachedBytes = 0L,
                            validSpans = emptyList(),
                            hasCorruptSpan = false,
                        ),
                    )

                else -> return null
            }

        val orderedArtists = song?.orderedArtists.orEmpty()
        val artistNames = orderedArtists.joinToString(", ") { it.name }.ifBlank { "Unknown Artist" }
        val artistIds = orderedArtists.joinToString(",") { it.id }
        val artistJson = buildArtistJson(orderedArtists)
        val format = song?.format
        val dateAddedMs =
            song?.song?.dateDownload?.toInstant(ZoneOffset.UTC)?.toEpochMilli()
                ?: downloadRecord?.startTimeMs?.takeIf { it > 0L }
                ?: chosenInspection.validSpans.maxOfOrNull { it.lastTouchTimestamp }?.takeIf { it > 0L }
                ?: 0L
        val lastModifiedMs =
            maxOf(
                downloadRecord?.updateTimeMs ?: 0L,
                chosenInspection.validSpans.maxOfOrNull { it.lastTouchTimestamp } ?: 0L,
                dateAddedMs,
            )

        val thumbUrl = song?.song?.thumbnailUrl ?: song?.album?.thumbnailUrl
        val hasLocalArt = hasLocalCoilArtwork(thumbUrl, song?.album?.thumbnailUrl)

        return IndexedAudioEntry(
            songId = songId,
            title = song?.song?.title?.takeIf { it.isNotBlank() } ?: songId,
            artistNames = artistNames,
            artistIds = artistIds,
            artistJson = artistJson,
            albumId = song?.album?.id ?: song?.song?.albumId,
            albumTitle = song?.album?.title ?: song?.song?.albumName,
            albumYear = song?.album?.year ?: song?.song?.year,
            albumThumbnailUrl = song?.album?.thumbnailUrl,
            thumbnailUrl = thumbUrl,
            durationSec = song?.song?.duration ?: -1,
            explicit = song?.song?.explicit ?: false,
            isVideo = song?.song?.isVideo ?: false,
            isEpisode = song?.song?.isEpisode ?: false,
            classification = classification,
            sourceKind = sourceKind,
            contentLength = chosenInspection.contentLength,
            cachedBytes = chosenInspection.cachedBytes,
            spanCount = chosenInspection.validSpans.size,
            mimeType = format?.mimeType ?: inferMimeTypeFromCache(songId, sourceKind),
            codecs = format?.codecs,
            bitrate = format?.bitrate,
            sampleRate = format?.sampleRate,
            loudnessDb = format?.loudnessDb,
            perceptualLoudnessDb = format?.perceptualLoudnessDb,
            dateAddedMs = dateAddedMs,
            lastModifiedMs = lastModifiedMs,
            hasLocalArtwork = hasLocalArt,
        )
    }

    private fun inferMimeTypeFromCache(songId: String, sourceKind: AudioSourceKind): String {
        if (sourceKind == AudioSourceKind.NONE) return "audio/mp4"
        return "audio/mp4"
    }

    private fun hasLocalCoilArtwork(songThumb: String?, albumThumb: String?): Boolean {
        val diskCache = runCatching { context.imageLoader.diskCache }.getOrNull() ?: return false
        val urls = listOfNotNull(songThumb, albumThumb).filter { it.isNotBlank() }
        for (url in urls) {
            val found = runCatching {
                diskCache.openSnapshot(url)?.use { true } ?: false
            }.getOrDefault(false)
            if (found) return true
        }
        return false
    }

    private fun loadSongsIndex(): Map<String, Song> {
        val list = runCatching {
            runBlocking { database.allSongs().first() }
        }.getOrDefault(emptyList())
        return list.associateBy { it.song.id }
    }

    private fun matchesSourceFilter(entry: IndexedAudioEntry, sourceFilter: String?): Boolean {
        if (sourceFilter.isNullOrBlank() || sourceFilter.equals("all", ignoreCase = true)) return true
        return when (sourceFilter.lowercase()) {
            "completed_download", "download_cache" ->
                entry.classification == AudioClassification.COMPLETED_DOWNLOAD
            "complete_stream_cache", "player_cache" ->
                entry.classification == AudioClassification.COMPLETE_STREAM_CACHE
            "partial", "partial_stream_cache" ->
                entry.classification == AudioClassification.PARTIAL_STREAM_CACHE
            else -> true
        }
    }

    private fun buildArtistJson(artists: List<com.metrolist.music.db.entities.ArtistEntity>): String {
        val array = JSONArray()
        artists.forEach { artist ->
            array.put(
                JSONObject().apply {
                    put("id", artist.id)
                    put("name", artist.name)
                    if (!artist.thumbnailUrl.isNullOrBlank()) {
                        put("thumbnailUrl", artist.thumbnailUrl)
                    }
                },
            )
        }
        return array.toString()
    }
}
