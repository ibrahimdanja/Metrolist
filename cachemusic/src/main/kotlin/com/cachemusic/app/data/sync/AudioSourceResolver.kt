package com.cachemusic.app.data.sync

import android.content.Context
import android.net.Uri
import com.cachemusic.app.data.db.AudioSourceEntity
import com.cachemusic.app.data.db.CacheMusicDao
import com.cachemusic.app.data.db.SongEntity
import com.cachemusic.app.data.model.AudioSourceType
import com.cachemusic.app.data.model.AvailabilityStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class ResolvedPlaybackSource(
    val songId: String,
    val uri: String,
    val sourceType: AudioSourceType,
    val providerAuthority: String?,
    val mimeType: String?,
)

/**
 * Resolves the highest-priority local/offline audio source for a song:
 * 1. COMPLETED_DOWNLOAD (MetroList download cache)
 * 2. COMPLETE_STREAM_CACHE (MetroList streaming cache)
 * 3. MEDIA_STORE (device shared storage, if permitted)
 *
 * Strictly enforces offline-only playback (no HTTP/HTTPS fallback URLs ever emitted).
 */
@Singleton
class AudioSourceResolver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: CacheMusicDao,
    private val providerClient: MetroListProviderClient,
) {
    fun electPreferredSource(sources: List<AudioSourceEntity>): AudioSourceEntity? =
        sources
            .filter { it.isPlayable && it.sourceType.isPlayableOffline && isSafeLocalUri(it.uri) }
            .minByOrNull { it.sourceType.priority }

    suspend fun resolvePlayableSource(
        song: SongEntity,
        excludeTypes: Set<AudioSourceType> = emptySet(),
    ): ResolvedPlaybackSource? {
        val sources =
            dao.getSourcesForSong(song.songId)
                .filter { it.isPlayable && it.sourceType.isPlayableOffline && it.sourceType !in excludeTypes }
                .sortedBy { it.sourceType.priority }

        val authority = providerClient.resolveProviderAuthority()
        for (source in sources) {
            if (!isSafeLocalUri(source.uri)) continue
            if (isSourceCurrentlyValid(source, authority)) {
                return ResolvedPlaybackSource(
                    songId = song.songId,
                    uri = source.uri,
                    sourceType = source.sourceType,
                    providerAuthority = if (source.sourceType == AudioSourceType.MEDIA_STORE) null else authority,
                    mimeType = source.mimeType,
                )
            }
        }

        // No playable offline source remains; mark song unavailable in local DB without deleting user history/playlists.
        dao.updateSongAvailability(
            songId = song.songId,
            status = AvailabilityStatus.UNAVAILABLE,
            sourceType = AudioSourceType.NONE,
            audioUri = null,
        )
        return null
    }

    private fun isSourceCurrentlyValid(source: AudioSourceEntity, authority: String?): Boolean {
        if (source.sourceType == AudioSourceType.MEDIA_STORE) {
            return runCatching {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(source.uri), "r")?.use { true } ?: false
            }.getOrDefault(false)
        }
        if (authority == null) return false
        val integrity = providerClient.verifyIntegrity(authority, source.songId).getOrNull() ?: return false
        if (!integrity.isPlayable) return false
        return when (source.sourceType) {
            AudioSourceType.COMPLETED_DOWNLOAD -> integrity.classification == "COMPLETED_DOWNLOAD"
            AudioSourceType.COMPLETE_STREAM_CACHE ->
                integrity.classification == "COMPLETE_STREAM_CACHE" ||
                    integrity.classification == "COMPLETED_DOWNLOAD"
            else -> false
        }
    }

    companion object {
        fun isSafeLocalUri(rawUri: String?): Boolean {
            if (rawUri.isNullOrBlank()) return false
            val scheme = Uri.parse(rawUri).scheme?.lowercase() ?: return false
            return scheme == "content" || scheme == "file"
        }
    }
}
