/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.integration.cachemusic

import android.net.Uri
import android.provider.BaseColumns

/**
 * Shared contract defining the secure cross-application ContentProvider interface
 * exposed by MetroList for CacheMusic.
 */
object CacheMusicContract {
    const val AUTHORITY_RELEASE = "com.metrolist.music.cachemusic.provider"
    const val AUTHORITY_DEBUG = "com.metrolist.music.debug.cachemusic.provider"
    const val AUTHORITY_SUFFIX = ".cachemusic.provider"

    const val PERMISSION_RELEASE = "com.metrolist.music.permission.READ_CACHEMUSIC_AUDIO"
    const val PERMISSION_DEBUG = "com.metrolist.music.debug.permission.READ_CACHEMUSIC_AUDIO"
    const val PERMISSION_SUFFIX = ".permission.READ_CACHEMUSIC_AUDIO"

    const val PATH_TRACKS = "tracks"
    const val PATH_AUDIO = "audio"
    const val PATH_ARTWORK = "artwork"
    const val PATH_STORAGE = "storage"

    const val QUERY_PARAM_SOURCE = "source"
    const val QUERY_PARAM_COMPLETE_ONLY = "completeOnly"
    const val QUERY_PARAM_ARTWORK_URL = "url"

    const val METHOD_VERIFY_INTEGRITY = "verify_integrity"
    const val METHOD_OPEN_LEASE = "open_lease"
    const val METHOD_RELEASE_LEASE = "release_lease"
    const val METHOD_GET_SYNC_STATUS = "get_sync_status"
    const val METHOD_DELETE_AUDIO = "delete_audio"

    const val EXTRA_SOURCE_KIND = "source_kind"
    const val EXTRA_LEASE_ID = "lease_id"
    const val EXTRA_EXPIRES_AT_MS = "expires_at_ms"
    const val EXTRA_CLASSIFICATION = "classification"
    const val EXTRA_IS_PLAYABLE = "is_playable"
    const val EXTRA_CONTENT_LENGTH = "content_length"
    const val EXTRA_CACHED_BYTES = "cached_bytes"
    const val EXTRA_SPAN_COUNT = "span_count"
    const val EXTRA_HAS_ACTIVE_LEASE = "has_active_lease"
    const val EXTRA_REVISION = "revision"
    const val EXTRA_LAST_UPDATED_MS = "last_updated_ms"
    const val EXTRA_COMPLETED_DOWNLOAD_COUNT = "completed_download_count"
    const val EXTRA_COMPLETE_STREAM_CACHE_COUNT = "complete_stream_cache_count"
    const val EXTRA_PARTIAL_STREAM_CACHE_COUNT = "partial_stream_cache_count"
    const val EXTRA_MISSING_COUNT = "missing_count"
    const val EXTRA_INVALID_COUNT = "invalid_count"
    const val EXTRA_ACTIVE_LEASE_COUNT = "active_lease_count"
    const val EXTRA_DOWNLOAD_CACHE_BYTES = "download_cache_bytes"
    const val EXTRA_PLAYER_CACHE_BYTES = "player_cache_bytes"
    const val EXTRA_TARGET_SCOPE = "target_scope"
    const val EXTRA_CONFIRMED = "confirmed"
    const val EXTRA_DELETED = "deleted"
    const val EXTRA_DENY_REASON = "deny_reason"

    const val SCOPE_DOWNLOAD_CACHE = "DOWNLOAD_CACHE"
    const val SCOPE_PLAYER_CACHE = "PLAYER_CACHE"
    const val SCOPE_ALL = "ALL"

    fun authorityForPackage(packageName: String): String = "$packageName$AUTHORITY_SUFFIX"

    fun permissionForPackage(packageName: String): String = "$packageName$PERMISSION_SUFFIX"

    fun tracksUri(authority: String): Uri =
        Uri.parse("content://$authority/$PATH_TRACKS")

    fun trackUri(authority: String, songId: String): Uri =
        Uri.parse("content://$authority/$PATH_TRACKS/${Uri.encode(songId)}")

    fun audioUri(authority: String, songId: String, sourceKind: AudioSourceKind? = null): Uri {
        val builder = Uri.parse("content://$authority/$PATH_AUDIO/${Uri.encode(songId)}").buildUpon()
        if (sourceKind != null && sourceKind != AudioSourceKind.NONE) {
            builder.appendQueryParameter(QUERY_PARAM_SOURCE, sourceKind.name)
        }
        return builder.build()
    }

    fun artworkUri(authority: String, songId: String, artworkUrl: String? = null): Uri {
        val builder = Uri.parse("content://$authority/$PATH_ARTWORK/${Uri.encode(songId)}").buildUpon()
        if (!artworkUrl.isNullOrBlank()) {
            builder.appendQueryParameter(QUERY_PARAM_ARTWORK_URL, artworkUrl)
        }
        return builder.build()
    }

    fun storageUri(authority: String): Uri =
        Uri.parse("content://$authority/$PATH_STORAGE")

    object TrackColumns : BaseColumns {
        const val SONG_ID = "song_id"
        const val TITLE = "title"
        const val ARTIST_NAMES = "artist_names"
        const val ARTIST_IDS = "artist_ids"
        const val ARTIST_JSON = "artist_json"
        const val ALBUM_ID = "album_id"
        const val ALBUM_TITLE = "album_title"
        const val ALBUM_YEAR = "album_year"
        const val ALBUM_THUMBNAIL_URL = "album_thumbnail_url"
        const val THUMBNAIL_URL = "thumbnail_url"
        const val DURATION_SEC = "duration_sec"
        const val EXPLICIT = "explicit"
        const val IS_VIDEO = "is_video"
        const val IS_EPISODE = "is_episode"
        const val CLASSIFICATION = "classification"
        const val SOURCE_KIND = "source_kind"
        const val IS_PLAYABLE = "is_playable"
        const val CONTENT_LENGTH = "content_length"
        const val CACHED_BYTES = "cached_bytes"
        const val SPAN_COUNT = "span_count"
        const val MIME_TYPE = "mime_type"
        const val CODECS = "codecs"
        const val BITRATE = "bitrate"
        const val SAMPLE_RATE = "sample_rate"
        const val LOUDNESS_DB = "loudness_db"
        const val PERCEPTUAL_LOUDNESS_DB = "perceptual_loudness_db"
        const val DATE_ADDED_MS = "date_added_ms"
        const val LAST_MODIFIED_MS = "last_modified_ms"
        const val AUDIO_URI = "audio_uri"
        const val LOCAL_ARTWORK_URI = "local_artwork_uri"

        val ALL = arrayOf(
            BaseColumns._ID,
            SONG_ID,
            TITLE,
            ARTIST_NAMES,
            ARTIST_IDS,
            ARTIST_JSON,
            ALBUM_ID,
            ALBUM_TITLE,
            ALBUM_YEAR,
            ALBUM_THUMBNAIL_URL,
            THUMBNAIL_URL,
            DURATION_SEC,
            EXPLICIT,
            IS_VIDEO,
            IS_EPISODE,
            CLASSIFICATION,
            SOURCE_KIND,
            IS_PLAYABLE,
            CONTENT_LENGTH,
            CACHED_BYTES,
            SPAN_COUNT,
            MIME_TYPE,
            CODECS,
            BITRATE,
            SAMPLE_RATE,
            LOUDNESS_DB,
            PERCEPTUAL_LOUDNESS_DB,
            DATE_ADDED_MS,
            LAST_MODIFIED_MS,
            AUDIO_URI,
            LOCAL_ARTWORK_URI,
        )
    }

    object StorageColumns : BaseColumns {
        const val COMPLETED_DOWNLOAD_COUNT = "completed_download_count"
        const val COMPLETE_STREAM_CACHE_COUNT = "complete_stream_cache_count"
        const val PARTIAL_STREAM_CACHE_COUNT = "partial_stream_cache_count"
        const val MISSING_COUNT = "missing_count"
        const val INVALID_COUNT = "invalid_count"
        const val DOWNLOAD_CACHE_BYTES = "download_cache_bytes"
        const val PLAYER_CACHE_BYTES = "player_cache_bytes"
        const val ACTIVE_LEASE_COUNT = "active_lease_count"
        const val REVISION = "revision"
        const val LAST_UPDATED_MS = "last_updated_ms"

        val ALL = arrayOf(
            BaseColumns._ID,
            COMPLETED_DOWNLOAD_COUNT,
            COMPLETE_STREAM_CACHE_COUNT,
            PARTIAL_STREAM_CACHE_COUNT,
            MISSING_COUNT,
            INVALID_COUNT,
            DOWNLOAD_CACHE_BYTES,
            PLAYER_CACHE_BYTES,
            ACTIVE_LEASE_COUNT,
            REVISION,
            LAST_UPDATED_MS,
        )
    }
}

enum class AudioClassification {
    COMPLETED_DOWNLOAD,
    COMPLETE_STREAM_CACHE,
    PARTIAL_STREAM_CACHE,
    MISSING,
    INVALID,
    ;

    val isPlayable: Boolean
        get() = this == COMPLETED_DOWNLOAD || this == COMPLETE_STREAM_CACHE
}

enum class AudioSourceKind {
    DOWNLOAD_CACHE,
    PLAYER_CACHE,
    NONE,
}
