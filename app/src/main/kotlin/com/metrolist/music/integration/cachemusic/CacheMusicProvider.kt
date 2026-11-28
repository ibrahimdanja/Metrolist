/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.integration.cachemusic

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.BaseColumns
import com.metrolist.music.integration.cachemusic.CacheMusicContract.PATH_ARTWORK
import com.metrolist.music.integration.cachemusic.CacheMusicContract.PATH_AUDIO
import com.metrolist.music.integration.cachemusic.CacheMusicContract.PATH_STORAGE
import com.metrolist.music.integration.cachemusic.CacheMusicContract.PATH_TRACKS
import com.metrolist.music.integration.cachemusic.CacheMusicContract.StorageColumns
import com.metrolist.music.integration.cachemusic.CacheMusicContract.TrackColumns
import dagger.hilt.android.EntryPointAccessors
import java.io.FileNotFoundException

/**
 * Secure ContentProvider exposing MetroList completed downloads and complete streaming-cache
 * entries to CacheMusic without duplicating files or exposing internal databases directly.
 */
class CacheMusicProvider : ContentProvider() {
    private val entryPoint: CacheMusicEntryPoint by lazy {
        val appContext = requireNotNull(context?.applicationContext) { "Provider context missing" }
        EntryPointAccessors.fromApplication(appContext, CacheMusicEntryPoint::class.java)
    }

    private val uriMatcher: UriMatcher by lazy {
        val pkg = requireNotNull(context?.packageName) { "Provider package missing" }
        val authority = CacheMusicContract.authorityForPackage(pkg)
        UriMatcher(UriMatcher.NO_MATCH).apply {
            addURI(authority, PATH_TRACKS, CODE_TRACKS)
            addURI(authority, "$PATH_TRACKS/*", CODE_TRACK_ITEM)
            addURI(authority, "$PATH_AUDIO/*", CODE_AUDIO_ITEM)
            addURI(authority, "$PATH_ARTWORK/*", CODE_ARTWORK_ITEM)
            addURI(authority, PATH_STORAGE, CODE_STORAGE)
        }
    }

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? =
        when (uriMatcher.match(uri)) {
            CODE_TRACKS -> "vnd.android.cursor.dir/vnd.metrolist.cachemusic.track"
            CODE_TRACK_ITEM -> "vnd.android.cursor.item/vnd.metrolist.cachemusic.track"
            CODE_AUDIO_ITEM -> {
                val songId = uri.lastPathSegment
                if (!songId.isNullOrBlank()) {
                    runCatching { entryPoint.audioAccessManager().getEntry(songId)?.mimeType }.getOrNull()
                        ?: "audio/mp4"
                } else {
                    "audio/mp4"
                }
            }
            CODE_ARTWORK_ITEM -> "image/jpeg"
            CODE_STORAGE -> "vnd.android.cursor.item/vnd.metrolist.cachemusic.storage"
            else -> null
        }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        entryPoint.accessPermissionManager().requireAuthorizedCaller(callingPackage)
        val pkg = requireNotNull(context?.packageName)
        val authority = CacheMusicContract.authorityForPackage(pkg)

        return when (uriMatcher.match(uri)) {
            CODE_TRACKS -> {
                val completeOnly = uri.getQueryParameter(CacheMusicContract.QUERY_PARAM_COMPLETE_ONLY) == "1"
                val sourceFilter = uri.getQueryParameter(CacheMusicContract.QUERY_PARAM_SOURCE)
                val entries =
                    entryPoint.audioAccessManager().listEntries(
                        completeOnly = completeOnly,
                        sourceFilter = sourceFilter,
                    )
                buildTracksCursor(authority, entries, projection)
            }

            CODE_TRACK_ITEM -> {
                val songId = uri.lastPathSegment?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("Missing songId in $uri")
                val entry = entryPoint.audioAccessManager().getEntry(songId)
                buildTracksCursor(authority, listOfNotNull(entry), projection)
            }

            CODE_STORAGE -> {
                val summary = entryPoint.audioAccessManager().getStorageSummary()
                buildStorageCursor(summary, projection)
            }

            else -> throw IllegalArgumentException("Unsupported query URI: $uri")
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        entryPoint.accessPermissionManager().requireAuthorizedCaller(callingPackage)
        if (mode != "r" && mode != "rw" && !mode.startsWith("r")) {
            throw SecurityException("Read-only mode required, received $mode")
        }
        return when (uriMatcher.match(uri)) {
            CODE_AUDIO_ITEM -> {
                val songId = uri.lastPathSegment?.takeIf { it.isNotBlank() }
                    ?: throw FileNotFoundException("Missing songId in $uri")
                val sourceParam = uri.getQueryParameter(CacheMusicContract.QUERY_PARAM_SOURCE)
                val preferredSource =
                    sourceParam?.let { raw ->
                        runCatching { AudioSourceKind.valueOf(raw.uppercase()) }.getOrNull()
                    }
                entryPoint.audioFileResolver().openAudioFileDescriptor(songId, preferredSource)
            }

            CODE_ARTWORK_ITEM -> {
                val songId = uri.lastPathSegment?.takeIf { it.isNotBlank() }
                    ?: throw FileNotFoundException("Missing songId in $uri")
                val explicitUrl = uri.getQueryParameter(CacheMusicContract.QUERY_PARAM_ARTWORK_URL)
                entryPoint.audioFileResolver().openLocalArtworkDescriptor(songId, explicitUrl)
            }

            else -> throw FileNotFoundException("Unsupported openFile URI: $uri")
        }
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
        entryPoint.accessPermissionManager().requireAuthorizedCaller(callingPackage)
        val pfd = openFile(uri, mode)
        val length =
            if (uriMatcher.match(uri) == CODE_AUDIO_ITEM) {
                val songId = uri.lastPathSegment
                val sourceParam = uri.getQueryParameter(CacheMusicContract.QUERY_PARAM_SOURCE)
                val preferred =
                    sourceParam?.let { runCatching { AudioSourceKind.valueOf(it.uppercase()) }.getOrNull() }
                if (!songId.isNullOrBlank()) {
                    entryPoint.audioFileResolver().resolvePlayableAudio(songId, preferred)?.contentLength
                        ?: AssetFileDescriptor.UNKNOWN_LENGTH
                } else {
                    AssetFileDescriptor.UNKNOWN_LENGTH
                }
            } else {
                AssetFileDescriptor.UNKNOWN_LENGTH
            }
        return AssetFileDescriptor(pfd, 0L, length)
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        entryPoint.accessPermissionManager().requireAuthorizedCaller(callingPackage)
        return when (method) {
            CacheMusicContract.METHOD_VERIFY_INTEGRITY -> {
                val songId = arg?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("songId argument required")
                val entry = entryPoint.audioAccessManager().verifyIntegrity(songId)
                Bundle().apply {
                    putString(
                        CacheMusicContract.EXTRA_CLASSIFICATION,
                        (entry?.classification ?: AudioClassification.MISSING).name,
                    )
                    putString(
                        CacheMusicContract.EXTRA_SOURCE_KIND,
                        (entry?.sourceKind ?: AudioSourceKind.NONE).name,
                    )
                    putBoolean(CacheMusicContract.EXTRA_IS_PLAYABLE, entry?.classification?.isPlayable == true)
                    putLong(CacheMusicContract.EXTRA_CONTENT_LENGTH, entry?.contentLength ?: 0L)
                    putLong(CacheMusicContract.EXTRA_CACHED_BYTES, entry?.cachedBytes ?: 0L)
                    putInt(CacheMusicContract.EXTRA_SPAN_COUNT, entry?.spanCount ?: 0)
                    putBoolean(
                        CacheMusicContract.EXTRA_HAS_ACTIVE_LEASE,
                        entryPoint.readerLeaseManager().isLeased(songId),
                    )
                }
            }

            CacheMusicContract.METHOD_OPEN_LEASE -> {
                val songId = arg?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("songId argument required")
                val requestedKind =
                    extras?.getString(CacheMusicContract.EXTRA_SOURCE_KIND)
                        ?.let { runCatching { AudioSourceKind.valueOf(it) }.getOrNull() }
                        ?: AudioSourceKind.PLAYER_CACHE
                val lease = entryPoint.readerLeaseManager().acquire(songId, requestedKind)
                Bundle().apply {
                    putString(CacheMusicContract.EXTRA_LEASE_ID, lease.leaseId)
                    putLong(CacheMusicContract.EXTRA_EXPIRES_AT_MS, lease.expiresAtMs)
                }
            }

            CacheMusicContract.METHOD_RELEASE_LEASE -> {
                val leaseId = arg?.takeIf { it.isNotBlank() } ?: ""
                val released = leaseId.isNotBlank() && entryPoint.readerLeaseManager().release(leaseId)
                Bundle().apply {
                    putBoolean("released", released)
                }
            }

            CacheMusicContract.METHOD_GET_SYNC_STATUS -> {
                val summary = entryPoint.audioAccessManager().getStorageSummary()
                Bundle().apply {
                    putLong(CacheMusicContract.EXTRA_REVISION, summary.revision)
                    putLong(CacheMusicContract.EXTRA_LAST_UPDATED_MS, summary.lastUpdatedMs)
                    putInt(CacheMusicContract.EXTRA_COMPLETED_DOWNLOAD_COUNT, summary.completedDownloadCount)
                    putInt(CacheMusicContract.EXTRA_COMPLETE_STREAM_CACHE_COUNT, summary.completeStreamCacheCount)
                    putInt(CacheMusicContract.EXTRA_PARTIAL_STREAM_CACHE_COUNT, summary.partialStreamCacheCount)
                    putInt(CacheMusicContract.EXTRA_MISSING_COUNT, summary.missingCount)
                    putInt(CacheMusicContract.EXTRA_INVALID_COUNT, summary.invalidCount)
                    putInt(CacheMusicContract.EXTRA_ACTIVE_LEASE_COUNT, summary.activeLeaseCount)
                    putLong(CacheMusicContract.EXTRA_DOWNLOAD_CACHE_BYTES, summary.downloadCacheBytes)
                    putLong(CacheMusicContract.EXTRA_PLAYER_CACHE_BYTES, summary.playerCacheBytes)
                }
            }

            CacheMusicContract.METHOD_DELETE_AUDIO -> {
                val songId = arg?.takeIf { it.isNotBlank() }
                    ?: throw IllegalArgumentException("songId argument required")
                val targetScope = extras?.getString(CacheMusicContract.EXTRA_TARGET_SCOPE)
                    ?: CacheMusicContract.SCOPE_PLAYER_CACHE
                val confirmed = extras?.getBoolean(CacheMusicContract.EXTRA_CONFIRMED, false) == true
                val outcome = entryPoint.audioAccessManager().deleteAudio(songId, targetScope, confirmed)
                Bundle().apply {
                    putBoolean(CacheMusicContract.EXTRA_DELETED, outcome.deleted)
                    outcome.denyReason?.let { putString(CacheMusicContract.EXTRA_DENY_REASON, it) }
                }
            }

            else -> throw IllegalArgumentException("Unsupported provider method: $method")
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        entryPoint.accessPermissionManager().requireAuthorizedCaller(callingPackage)
        throw UnsupportedOperationException("Insert is not supported on CacheMusicProvider")
    }

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int {
        entryPoint.accessPermissionManager().requireAuthorizedCaller(callingPackage)
        throw UnsupportedOperationException("Update is not supported on CacheMusicProvider")
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        entryPoint.accessPermissionManager().requireAuthorizedCaller(callingPackage)
        if (uriMatcher.match(uri) != CODE_TRACK_ITEM) {
            throw UnsupportedOperationException("Delete requires a specific track URI: $uri")
        }
        val songId = uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: return 0
        val confirmed = uri.getQueryParameter(CacheMusicContract.EXTRA_CONFIRMED) == "1"
        val scope = uri.getQueryParameter(CacheMusicContract.EXTRA_TARGET_SCOPE) ?: CacheMusicContract.SCOPE_PLAYER_CACHE
        val outcome = entryPoint.audioAccessManager().deleteAudio(songId, scope, confirmed)
        return if (outcome.deleted) 1 else 0
    }

    private fun buildTracksCursor(
        authority: String,
        entries: List<IndexedAudioEntry>,
        requestedProjection: Array<out String>?,
    ): MatrixCursor {
        val columns =
            if (requestedProjection.isNullOrEmpty()) {
                TrackColumns.ALL
            } else {
                requestedProjection.filter { it in TrackColumns.ALL }.ifEmpty { TrackColumns.ALL.toList() }.toTypedArray()
            }
        val cursor = MatrixCursor(columns, entries.size)
        entries.forEachIndexed { index, entry ->
            val audioUri = CacheMusicContract.audioUri(authority, entry.songId, entry.sourceKind).toString()
            val artworkUri =
                if (entry.hasLocalArtwork) {
                    CacheMusicContract.artworkUri(authority, entry.songId, entry.thumbnailUrl).toString()
                } else {
                    null
                }
            val row = Array<Any?>(columns.size) { colIndex ->
                when (columns[colIndex]) {
                    BaseColumns._ID -> index.toLong() + 1L
                    TrackColumns.SONG_ID -> entry.songId
                    TrackColumns.TITLE -> entry.title
                    TrackColumns.ARTIST_NAMES -> entry.artistNames
                    TrackColumns.ARTIST_IDS -> entry.artistIds
                    TrackColumns.ARTIST_JSON -> entry.artistJson
                    TrackColumns.ALBUM_ID -> entry.albumId
                    TrackColumns.ALBUM_TITLE -> entry.albumTitle
                    TrackColumns.ALBUM_YEAR -> entry.albumYear
                    TrackColumns.ALBUM_THUMBNAIL_URL -> entry.albumThumbnailUrl
                    TrackColumns.THUMBNAIL_URL -> entry.thumbnailUrl
                    TrackColumns.DURATION_SEC -> entry.durationSec
                    TrackColumns.EXPLICIT -> if (entry.explicit) 1 else 0
                    TrackColumns.IS_VIDEO -> if (entry.isVideo) 1 else 0
                    TrackColumns.IS_EPISODE -> if (entry.isEpisode) 1 else 0
                    TrackColumns.CLASSIFICATION -> entry.classification.name
                    TrackColumns.SOURCE_KIND -> entry.sourceKind.name
                    TrackColumns.IS_PLAYABLE -> if (entry.classification.isPlayable) 1 else 0
                    TrackColumns.CONTENT_LENGTH -> entry.contentLength
                    TrackColumns.CACHED_BYTES -> entry.cachedBytes
                    TrackColumns.SPAN_COUNT -> entry.spanCount
                    TrackColumns.MIME_TYPE -> entry.mimeType
                    TrackColumns.CODECS -> entry.codecs
                    TrackColumns.BITRATE -> entry.bitrate
                    TrackColumns.SAMPLE_RATE -> entry.sampleRate
                    TrackColumns.LOUDNESS_DB -> entry.loudnessDb
                    TrackColumns.PERCEPTUAL_LOUDNESS_DB -> entry.perceptualLoudnessDb
                    TrackColumns.DATE_ADDED_MS -> entry.dateAddedMs
                    TrackColumns.LAST_MODIFIED_MS -> entry.lastModifiedMs
                    TrackColumns.AUDIO_URI -> audioUri
                    TrackColumns.LOCAL_ARTWORK_URI -> artworkUri
                    else -> null
                }
            }
            cursor.addRow(row)
        }
        cursor.setNotificationUri(context?.contentResolver, CacheMusicContract.tracksUri(authority))
        return cursor
    }

    private fun buildStorageCursor(
        summary: StorageSummary,
        requestedProjection: Array<out String>?,
    ): MatrixCursor {
        val columns =
            if (requestedProjection.isNullOrEmpty()) {
                StorageColumns.ALL
            } else {
                requestedProjection.filter { it in StorageColumns.ALL }.ifEmpty { StorageColumns.ALL.toList() }.toTypedArray()
            }
        val cursor = MatrixCursor(columns, 1)
        val row = Array<Any?>(columns.size) { colIndex ->
            when (columns[colIndex]) {
                BaseColumns._ID -> 1L
                StorageColumns.COMPLETED_DOWNLOAD_COUNT -> summary.completedDownloadCount
                StorageColumns.COMPLETE_STREAM_CACHE_COUNT -> summary.completeStreamCacheCount
                StorageColumns.PARTIAL_STREAM_CACHE_COUNT -> summary.partialStreamCacheCount
                StorageColumns.MISSING_COUNT -> summary.missingCount
                StorageColumns.INVALID_COUNT -> summary.invalidCount
                StorageColumns.DOWNLOAD_CACHE_BYTES -> summary.downloadCacheBytes
                StorageColumns.PLAYER_CACHE_BYTES -> summary.playerCacheBytes
                StorageColumns.ACTIVE_LEASE_COUNT -> summary.activeLeaseCount
                StorageColumns.REVISION -> summary.revision
                StorageColumns.LAST_UPDATED_MS -> summary.lastUpdatedMs
                else -> null
            }
        }
        cursor.addRow(row)
        return cursor
    }

    private companion object {
        const val CODE_TRACKS = 1
        const val CODE_TRACK_ITEM = 2
        const val CODE_AUDIO_ITEM = 3
        const val CODE_ARTWORK_ITEM = 4
        const val CODE_STORAGE = 5
    }
}
