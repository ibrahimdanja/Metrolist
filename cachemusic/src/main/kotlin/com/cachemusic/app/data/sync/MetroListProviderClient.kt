package com.cachemusic.app.data.sync

import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import javax.inject.Inject
import javax.inject.Singleton

data class ProviderArtistRef(
    val id: String,
    val name: String,
    val thumbnailUrl: String?,
)

data class ProviderTrackRecord(
    val songId: String,
    val title: String,
    val artistNames: String,
    val artists: List<ProviderArtistRef>,
    val albumId: String?,
    val albumTitle: String?,
    val albumYear: Int?,
    val albumThumbnailUrl: String?,
    val thumbnailUrl: String?,
    val durationSec: Int,
    val explicit: Boolean,
    val isVideo: Boolean,
    val isEpisode: Boolean,
    val classification: String,
    val sourceKind: String,
    val isPlayable: Boolean,
    val contentLength: Long,
    val cachedBytes: Long,
    val spanCount: Int,
    val mimeType: String?,
    val codecs: String?,
    val bitrate: Int?,
    val sampleRate: Int?,
    val loudnessDb: Double?,
    val dateAddedMs: Long,
    val lastModifiedMs: Long,
    val audioUri: String,
    val localArtworkUri: String?,
)

data class ProviderStorageSnapshot(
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

data class ProviderIntegrityResult(
    val classification: String,
    val sourceKind: String,
    val isPlayable: Boolean,
    val contentLength: Long,
    val cachedBytes: Long,
    val spanCount: Int,
    val hasActiveLease: Boolean,
)

data class ProviderDeleteResult(
    val deleted: Boolean,
    val denyReason: String?,
)

/**
 * Discovers MetroList's exported CacheMusicProvider and performs authorized queries,
 * integrity verification, lease operations, and user-confirmed audio deletions.
 */
@Singleton
class MetroListProviderClient @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    companion object {
        val CANDIDATE_AUTHORITIES = listOf(
            "com.metrolist.music.debug.cachemusic.provider",
            "com.metrolist.music.cachemusic.provider",
        )
        const val METHOD_VERIFY_INTEGRITY = "verify_integrity"
        const val METHOD_OPEN_LEASE = "open_lease"
        const val METHOD_RELEASE_LEASE = "release_lease"
        const val METHOD_GET_SYNC_STATUS = "get_sync_status"
        const val METHOD_DELETE_AUDIO = "delete_audio"
    }

    fun resolveProviderAuthority(): String? {
        val pm = context.packageManager
        for (authority in CANDIDATE_AUTHORITIES) {
            val info =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runCatching {
                        pm.resolveContentProvider(authority, PackageManager.ComponentInfoFlags.of(0L))
                    }.getOrNull()
                } else {
                    @Suppress("DEPRECATION")
                    runCatching { pm.resolveContentProvider(authority, 0) }.getOrNull()
                }
            if (info != null) {
                return authority
            }
        }
        return null
    }

    fun tracksUri(authority: String): Uri = Uri.parse("content://$authority/tracks")

    fun storageUri(authority: String): Uri = Uri.parse("content://$authority/storage")

    fun rootAuthorityUri(authority: String): Uri = Uri.parse("content://$authority")

    fun registerObserver(authority: String, observer: ContentObserver) {
        runCatching {
            context.contentResolver.registerContentObserver(tracksUri(authority), true, observer)
        }
    }

    fun unregisterObserver(observer: ContentObserver) {
        runCatching {
            context.contentResolver.unregisterContentObserver(observer)
        }
    }

    fun fetchStorageSnapshot(authority: String): Result<ProviderStorageSnapshot> = runCatching {
        val bundle =
            context.contentResolver.call(
                rootAuthorityUri(authority),
                METHOD_GET_SYNC_STATUS,
                null,
                null,
            )
        if (bundle != null) {
            return@runCatching ProviderStorageSnapshot(
                completedDownloadCount = bundle.getInt("completed_download_count"),
                completeStreamCacheCount = bundle.getInt("complete_stream_cache_count"),
                partialStreamCacheCount = bundle.getInt("partial_stream_cache_count"),
                missingCount = bundle.getInt("missing_count"),
                invalidCount = bundle.getInt("invalid_count"),
                downloadCacheBytes = bundle.getLong("download_cache_bytes"),
                playerCacheBytes = bundle.getLong("player_cache_bytes"),
                activeLeaseCount = bundle.getInt("active_lease_count"),
                revision = bundle.getLong("revision"),
                lastUpdatedMs = bundle.getLong("last_updated_ms"),
            )
        }
        error("MetroList provider returned null sync status")
    }

    fun fetchTracks(authority: String): Result<List<ProviderTrackRecord>> = runCatching {
        val results = mutableListOf<ProviderTrackRecord>()
        context.contentResolver.query(tracksUri(authority), null, null, null, null)?.use { cursor ->
            val songIdIdx = cursor.getColumnIndexOrThrow("song_id")
            val titleIdx = cursor.getColumnIndexOrThrow("title")
            val artistNamesIdx = cursor.getColumnIndexOrThrow("artist_names")
            val artistJsonIdx = cursor.getColumnIndex("artist_json")
            val albumIdIdx = cursor.getColumnIndex("album_id")
            val albumTitleIdx = cursor.getColumnIndex("album_title")
            val albumYearIdx = cursor.getColumnIndex("album_year")
            val albumThumbIdx = cursor.getColumnIndex("album_thumbnail_url")
            val thumbIdx = cursor.getColumnIndex("thumbnail_url")
            val durationIdx = cursor.getColumnIndex("duration_sec")
            val explicitIdx = cursor.getColumnIndex("explicit")
            val videoIdx = cursor.getColumnIndex("is_video")
            val episodeIdx = cursor.getColumnIndex("is_episode")
            val classIdx = cursor.getColumnIndexOrThrow("classification")
            val sourceIdx = cursor.getColumnIndexOrThrow("source_kind")
            val playableIdx = cursor.getColumnIndexOrThrow("is_playable")
            val contentLenIdx = cursor.getColumnIndexOrThrow("content_length")
            val cachedBytesIdx = cursor.getColumnIndexOrThrow("cached_bytes")
            val spanCountIdx = cursor.getColumnIndex("span_count")
            val mimeIdx = cursor.getColumnIndex("mime_type")
            val codecsIdx = cursor.getColumnIndex("codecs")
            val bitrateIdx = cursor.getColumnIndex("bitrate")
            val sampleRateIdx = cursor.getColumnIndex("sample_rate")
            val loudnessIdx = cursor.getColumnIndex("loudness_db")
            val dateAddedIdx = cursor.getColumnIndex("date_added_ms")
            val lastModIdx = cursor.getColumnIndex("last_modified_ms")
            val audioUriIdx = cursor.getColumnIndexOrThrow("audio_uri")
            val localArtIdx = cursor.getColumnIndex("local_artwork_uri")

            while (cursor.moveToNext()) {
                val songId = cursor.getString(songIdIdx) ?: continue
                val artistJson = if (artistJsonIdx >= 0) cursor.getString(artistJsonIdx) else null
                results.add(
                    ProviderTrackRecord(
                        songId = songId,
                        title = cursor.getString(titleIdx) ?: songId,
                        artistNames = cursor.getString(artistNamesIdx) ?: "Unknown Artist",
                        artists = parseArtistJson(artistJson),
                        albumId = albumIdIdx.takeIf { it >= 0 }?.let { cursor.getString(it) },
                        albumTitle = albumTitleIdx.takeIf { it >= 0 }?.let { cursor.getString(it) },
                        albumYear = albumYearIdx.takeIf { it >= 0 && !cursor.isNull(it) }?.let { cursor.getInt(it) },
                        albumThumbnailUrl = albumThumbIdx.takeIf { it >= 0 }?.let { cursor.getString(it) },
                        thumbnailUrl = thumbIdx.takeIf { it >= 0 }?.let { cursor.getString(it) },
                        durationSec = durationIdx.takeIf { it >= 0 && !cursor.isNull(it) }?.let { cursor.getInt(it) } ?: 0,
                        explicit = explicitIdx >= 0 && cursor.getInt(explicitIdx) == 1,
                        isVideo = videoIdx >= 0 && cursor.getInt(videoIdx) == 1,
                        isEpisode = episodeIdx >= 0 && cursor.getInt(episodeIdx) == 1,
                        classification = cursor.getString(classIdx) ?: "MISSING",
                        sourceKind = cursor.getString(sourceIdx) ?: "NONE",
                        isPlayable = cursor.getInt(playableIdx) == 1,
                        contentLength = cursor.getLong(contentLenIdx),
                        cachedBytes = cursor.getLong(cachedBytesIdx),
                        spanCount = spanCountIdx.takeIf { it >= 0 && !cursor.isNull(it) }?.let { cursor.getInt(it) } ?: 0,
                        mimeType = mimeIdx.takeIf { it >= 0 }?.let { cursor.getString(it) },
                        codecs = codecsIdx.takeIf { it >= 0 }?.let { cursor.getString(it) },
                        bitrate = bitrateIdx.takeIf { it >= 0 && !cursor.isNull(it) }?.let { cursor.getInt(it) },
                        sampleRate = sampleRateIdx.takeIf { it >= 0 && !cursor.isNull(it) }?.let { cursor.getInt(it) },
                        loudnessDb = loudnessIdx.takeIf { it >= 0 && !cursor.isNull(it) }?.let { cursor.getDouble(it) },
                        dateAddedMs = dateAddedIdx.takeIf { it >= 0 }?.let { cursor.getLong(it) } ?: 0L,
                        lastModifiedMs = lastModIdx.takeIf { it >= 0 }?.let { cursor.getLong(it) } ?: 0L,
                        audioUri = cursor.getString(audioUriIdx) ?: "",
                        localArtworkUri = localArtIdx.takeIf { it >= 0 }?.let { cursor.getString(it) },
                    ),
                )
            }
        } ?: error("Null cursor from MetroList provider")
        results
    }

    fun verifyIntegrity(authority: String, songId: String): Result<ProviderIntegrityResult> = runCatching {
        val bundle =
            context.contentResolver.call(
                rootAuthorityUri(authority),
                METHOD_VERIFY_INTEGRITY,
                songId,
                null,
            ) ?: error("Null integrity bundle")
        ProviderIntegrityResult(
            classification = bundle.getString("classification") ?: "MISSING",
            sourceKind = bundle.getString("source_kind") ?: "NONE",
            isPlayable = bundle.getBoolean("is_playable", false),
            contentLength = bundle.getLong("content_length", 0L),
            cachedBytes = bundle.getLong("cached_bytes", 0L),
            spanCount = bundle.getInt("span_count", 0),
            hasActiveLease = bundle.getBoolean("has_active_lease", false),
        )
    }

    fun openLease(authority: String, songId: String, sourceKind: String): String? = runCatching {
        val extras = Bundle().apply { putString("source_kind", sourceKind) }
        context.contentResolver.call(
            rootAuthorityUri(authority),
            METHOD_OPEN_LEASE,
            songId,
            extras,
        )?.getString("lease_id")
    }.getOrNull()

    fun releaseLease(authority: String, leaseId: String) {
        if (leaseId.isBlank()) return
        runCatching {
            context.contentResolver.call(
                rootAuthorityUri(authority),
                METHOD_RELEASE_LEASE,
                leaseId,
                null,
            )
        }
    }

    fun deleteAudio(
        authority: String,
        songId: String,
        targetScope: String,
        confirmed: Boolean = true,
    ): Result<ProviderDeleteResult> = runCatching {
        val extras =
            Bundle().apply {
                putString("target_scope", targetScope)
                putBoolean("confirmed", confirmed)
            }
        val bundle =
            context.contentResolver.call(
                rootAuthorityUri(authority),
                METHOD_DELETE_AUDIO,
                songId,
                extras,
            ) ?: error("Null delete response")
        ProviderDeleteResult(
            deleted = bundle.getBoolean("deleted", false),
            denyReason = bundle.getString("deny_reason"),
        )
    }

    private fun parseArtistJson(raw: String?): List<ProviderArtistRef> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            List(array.length()) { index ->
                val obj = array.getJSONObject(index)
                ProviderArtistRef(
                    id = obj.optString("id"),
                    name = obj.optString("name"),
                    thumbnailUrl = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                )
            }.filter { it.id.isNotBlank() && it.name.isNotBlank() }
        }.getOrDefault(emptyList())
    }
}
