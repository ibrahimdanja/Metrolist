package com.cachemusic.app.data.sync

import android.content.Context
import android.net.Uri
import com.cachemusic.app.data.db.ArtworkCacheEntity
import com.cachemusic.app.data.db.CacheMusicDao
import com.cachemusic.app.data.model.ArtworkStatus
import com.cachemusic.app.data.settings.CacheMusicSettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class ArtworkSyncStatus(
    val isSyncing: Boolean = false,
    val cachedCount: Int = 0,
    val totalBytes: Long = 0L,
    val lastMessage: String? = null,
)

/**
 * Optional, strictly user-controlled artwork synchronization manager.
 *
 * - Never triggers remote network requests automatically when playback starts if disabled.
 * - Prioritizes MetroList's locally cached artwork ContentProvider FD first (zero network).
 * - Stores compressed covers inside `filesDir/artwork_cache` with clear user cache controls.
 */
@Singleton
class ArtworkSyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: CacheMusicDao,
    private val settingsRepository: CacheMusicSettingsRepository,
) {
    private val artworkDir: File by lazy {
        File(context.filesDir, "artwork_cache").apply { mkdirs() }
    }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private val _status = MutableStateFlow(ArtworkSyncStatus())
    val status: StateFlow<ArtworkSyncStatus> = _status.asStateFlow()

    suspend fun refreshStats() = withContext(Dispatchers.IO) {
        val files = artworkDir.listFiles().orEmpty().filter { it.isFile }
        _status.value =
            _status.value.copy(
                cachedCount = files.size,
                totalBytes = files.sumOf { it.length() },
            )
    }

    /**
     * Imports locally available artwork from MetroList's provider (always safe, zero internet)
     * and optionally fetches remote covers ONLY if [allowRemoteNetwork] / user setting enables it.
     */
    suspend fun syncArtwork(manualTrigger: Boolean): Int = withContext(Dispatchers.IO) {
        val settings = settingsRepository.settings.first()
        if (!manualTrigger && !settings.artworkSyncEnabled) {
            return@withContext 0
        }

        _status.value = _status.value.copy(isSyncing = true, lastMessage = "Syncing artwork...")
        var syncedCount = 0

        try {
            val songs =
                if (settings.syncMissingArtworkOnly) {
                    dao.getSongsMissingArtwork()
                } else {
                    dao.getAllSongsOnce()
                }

            for (song in songs) {
                val targetFile = File(artworkDir, "song_${safeKey(song.songId)}.img")
                if (settings.syncMissingArtworkOnly && targetFile.exists() && targetFile.length() > 0L) {
                    if (song.cachedArtworkPath == null) {
                        dao.updateSongCachedArtwork(song.songId, targetFile.absolutePath)
                    }
                    continue
                }

                // 1. Always try local MetroList / MediaStore artwork URI first (no internet).
                val copiedLocal = copyFromContentUri(song.localArtworkUri, targetFile)
                if (copiedLocal) {
                    dao.updateSongCachedArtwork(song.songId, targetFile.absolutePath)
                    dao.upsertArtworkCache(
                        ArtworkCacheEntity(
                            cacheKey = "song:${song.songId}",
                            entityType = "SONG",
                            remoteUrl = song.thumbnailUrl,
                            localFilePath = targetFile.absolutePath,
                            status = ArtworkStatus.LOCAL_METROLIST,
                            byteSize = targetFile.length(),
                            updatedAtMs = System.currentTimeMillis(),
                        ),
                    )
                    syncedCount++
                    continue
                }

                // 2. Fetch remote image ONLY if Artwork Sync is explicitly enabled by user.
                if (settings.artworkSyncEnabled && settings.syncAlbumCovers && !song.thumbnailUrl.isNullOrBlank()) {
                    if (downloadToFile(song.thumbnailUrl, targetFile)) {
                        dao.updateSongCachedArtwork(song.songId, targetFile.absolutePath)
                        dao.upsertArtworkCache(
                            ArtworkCacheEntity(
                                cacheKey = "song:${song.songId}",
                                entityType = "SONG",
                                remoteUrl = song.thumbnailUrl,
                                localFilePath = targetFile.absolutePath,
                                status = ArtworkStatus.SYNCED,
                                byteSize = targetFile.length(),
                                updatedAtMs = System.currentTimeMillis(),
                            ),
                        )
                        syncedCount++
                    }
                }
            }

            if (settings.artworkSyncEnabled && settings.syncAlbumCovers) {
                val albums = dao.getAlbumsMissingArtwork()
                for (album in albums) {
                    val url = album.thumbnailUrl ?: continue
                    val targetFile = File(artworkDir, "album_${safeKey(album.albumId)}.img")
                    val fetched =
                        (targetFile.exists() && targetFile.length() > 0L) ||
                            copyFromContentUri(url, targetFile) ||
                            downloadToFile(url, targetFile)
                    if (fetched) {
                        dao.updateAlbumCachedArtwork(album.albumId, targetFile.absolutePath)
                        syncedCount++
                    }
                }
            }

            if (settings.artworkSyncEnabled && settings.syncArtistImages) {
                val artists = dao.getArtistsMissingArtwork()
                for (artist in artists) {
                    val url = artist.thumbnailUrl ?: continue
                    val targetFile = File(artworkDir, "artist_${safeKey(artist.artistId)}.img")
                    if ((targetFile.exists() && targetFile.length() > 0L) || downloadToFile(url, targetFile)) {
                        dao.updateArtistCachedArtwork(artist.artistId, targetFile.absolutePath)
                        syncedCount++
                    }
                }
            }

            settingsRepository.updateLastArtworkSyncMs(System.currentTimeMillis())
        } finally {
            val files = artworkDir.listFiles().orEmpty().filter { it.isFile }
            _status.value =
                ArtworkSyncStatus(
                    isSyncing = false,
                    cachedCount = files.size,
                    totalBytes = files.sumOf { it.length() },
                    lastMessage = "Artwork sync complete ($syncedCount updated)",
                )
        }
        syncedCount
    }

    suspend fun clearArtworkCache() = withContext(Dispatchers.IO) {
        artworkDir.listFiles()?.forEach { runCatching { it.delete() } }
        dao.clearAllSongArtworkPaths()
        dao.clearAllAlbumArtworkPaths()
        dao.clearAllArtistArtworkPaths()
        dao.clearArtworkCacheTable()
        _status.value = ArtworkSyncStatus(isSyncing = false, cachedCount = 0, totalBytes = 0L, lastMessage = "Artwork cache cleared")
    }

    private fun copyFromContentUri(rawUri: String?, dest: File): Boolean {
        if (rawUri.isNullOrBlank()) return false
        val uri = Uri.parse(rawUri)
        if (uri.scheme != "content" && uri.scheme != "file") return false
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val temp = File(artworkDir, "${dest.name}.tmp")
                temp.outputStream().use { output -> input.copyTo(output, bufferSize = 8192) }
                if (temp.length() > 0L) {
                    temp.renameTo(dest)
                } else {
                    temp.delete()
                    false
                }
            } ?: false
        }.getOrDefault(false)
    }

    private fun downloadToFile(url: String, dest: File): Boolean {
        if (!url.startsWith("https://") && !url.startsWith("http://")) return false
        return runCatching {
            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use false
                val body = response.body ?: return@use false
                val temp = File(artworkDir, "${dest.name}.tmp")
                body.byteStream().use { input ->
                    temp.outputStream().use { output -> input.copyTo(output, bufferSize = 8192) }
                }
                if (temp.length() in 1L..MAX_ARTWORK_FILE_BYTES) {
                    temp.renameTo(dest)
                } else {
                    temp.delete()
                    false
                }
            }
        }.getOrDefault(false)
    }

    private fun safeKey(raw: String): String = raw.replace(Regex("[^A-Za-z0-9._-]"), "_")

    private companion object {
        const val MAX_ARTWORK_FILE_BYTES = 2 * 1024 * 1024L
    }
}
