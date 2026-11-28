package com.cachemusic.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.cachemusic.app.data.model.ArtworkStatus
import com.cachemusic.app.data.model.AudioSourceType
import com.cachemusic.app.data.model.AvailabilityStatus

@Entity(
    tableName = "songs",
    indices = [
        Index(value = ["title"]),
        Index(value = ["album_id"]),
        Index(value = ["preferred_source_type"]),
        Index(value = ["availability_status"]),
        Index(value = ["date_added_ms"]),
        Index(value = ["last_played_ms"]),
    ],
)
data class SongEntity(
    @PrimaryKey
    @ColumnInfo(name = "song_id")
    val songId: String,
    val title: String,
    @ColumnInfo(name = "artist_names")
    val artistNames: String,
    @ColumnInfo(name = "album_id")
    val albumId: String? = null,
    @ColumnInfo(name = "album_title")
    val albumTitle: String? = null,
    @ColumnInfo(name = "album_year")
    val albumYear: Int? = null,
    @ColumnInfo(name = "duration_sec")
    val durationSec: Int = 0,
    val explicit: Boolean = false,
    @ColumnInfo(name = "thumbnail_url")
    val thumbnailUrl: String? = null,
    @ColumnInfo(name = "local_artwork_uri")
    val localArtworkUri: String? = null,
    @ColumnInfo(name = "cached_artwork_path")
    val cachedArtworkPath: String? = null,
    @ColumnInfo(name = "preferred_source_type")
    val preferredSourceType: AudioSourceType = AudioSourceType.NONE,
    @ColumnInfo(name = "availability_status")
    val availabilityStatus: AvailabilityStatus = AvailabilityStatus.UNAVAILABLE,
    @ColumnInfo(name = "audio_uri")
    val audioUri: String? = null,
    @ColumnInfo(name = "content_length")
    val contentLength: Long = 0L,
    @ColumnInfo(name = "cached_bytes")
    val cachedBytes: Long = 0L,
    @ColumnInfo(name = "mime_type")
    val mimeType: String? = null,
    val bitrate: Int? = null,
    @ColumnInfo(name = "sample_rate")
    val sampleRate: Int? = null,
    @ColumnInfo(name = "loudness_db")
    val loudnessDb: Double? = null,
    @ColumnInfo(name = "date_added_ms")
    val dateAddedMs: Long = 0L,
    @ColumnInfo(name = "last_modified_ms")
    val lastModifiedMs: Long = 0L,
    @ColumnInfo(name = "last_played_ms")
    val lastPlayedMs: Long = 0L,
    @ColumnInfo(name = "play_count")
    val playCount: Int = 0,
    @ColumnInfo(name = "is_favorite")
    val isFavorite: Boolean = false,
)

@Entity(
    tableName = "audio_sources",
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["song_id"],
            childColumns = ["song_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["song_id"]),
        Index(value = ["source_type"]),
    ],
)
data class AudioSourceEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "song_id")
    val songId: String,
    @ColumnInfo(name = "source_type")
    val sourceType: AudioSourceType,
    val uri: String,
    val classification: String,
    @ColumnInfo(name = "is_playable")
    val isPlayable: Boolean,
    @ColumnInfo(name = "content_length")
    val contentLength: Long,
    @ColumnInfo(name = "cached_bytes")
    val cachedBytes: Long,
    @ColumnInfo(name = "mime_type")
    val mimeType: String?,
    val bitrate: Int?,
    @ColumnInfo(name = "sample_rate")
    val sampleRate: Int?,
    @ColumnInfo(name = "last_verified_ms")
    val lastVerifiedMs: Long,
)

@Entity(
    tableName = "artists",
    indices = [Index(value = ["name"])],
)
data class ArtistEntity(
    @PrimaryKey
    @ColumnInfo(name = "artist_id")
    val artistId: String,
    val name: String,
    @ColumnInfo(name = "thumbnail_url")
    val thumbnailUrl: String? = null,
    @ColumnInfo(name = "cached_artwork_path")
    val cachedArtworkPath: String? = null,
    @ColumnInfo(name = "song_count")
    val songCount: Int = 0,
)

@Entity(
    tableName = "song_artist_cross_ref",
    primaryKeys = ["song_id", "artist_id"],
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["song_id"],
            childColumns = ["song_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ArtistEntity::class,
            parentColumns = ["artist_id"],
            childColumns = ["artist_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["artist_id"]),
    ],
)
data class SongArtistCrossRef(
    @ColumnInfo(name = "song_id")
    val songId: String,
    @ColumnInfo(name = "artist_id")
    val artistId: String,
    val position: Int = 0,
)

@Entity(
    tableName = "albums",
    indices = [Index(value = ["title"])],
)
data class AlbumEntity(
    @PrimaryKey
    @ColumnInfo(name = "album_id")
    val albumId: String,
    val title: String,
    @ColumnInfo(name = "artist_names")
    val artistNames: String,
    val year: Int? = null,
    @ColumnInfo(name = "thumbnail_url")
    val thumbnailUrl: String? = null,
    @ColumnInfo(name = "cached_artwork_path")
    val cachedArtworkPath: String? = null,
    @ColumnInfo(name = "song_count")
    val songCount: Int = 0,
    @ColumnInfo(name = "total_duration_sec")
    val totalDurationSec: Int = 0,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey
    @ColumnInfo(name = "playlist_id")
    val playlistId: String,
    val name: String,
    val description: String = "",
    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long,
)

@Entity(
    tableName = "playlist_song_cross_ref",
    primaryKeys = ["playlist_id", "song_id"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["playlist_id"],
            childColumns = ["playlist_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["song_id"],
            childColumns = ["song_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["song_id"]),
        Index(value = ["playlist_id", "position"]),
    ],
)
data class PlaylistSongCrossRef(
    @ColumnInfo(name = "playlist_id")
    val playlistId: String,
    @ColumnInfo(name = "song_id")
    val songId: String,
    val position: Int,
    @ColumnInfo(name = "added_at_ms")
    val addedAtMs: Long,
)

@Entity(
    tableName = "playback_history",
    indices = [
        Index(value = ["song_id"]),
        Index(value = ["played_at_ms"]),
    ],
)
data class PlaybackHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "song_id")
    val songId: String,
    val title: String,
    @ColumnInfo(name = "artist_names")
    val artistNames: String,
    @ColumnInfo(name = "played_at_ms")
    val playedAtMs: Long,
    @ColumnInfo(name = "source_type")
    val sourceType: AudioSourceType,
)

@Entity(tableName = "playback_queue")
data class QueueItemEntity(
    @PrimaryKey
    val position: Int,
    @ColumnInfo(name = "song_id")
    val songId: String,
    val title: String,
    @ColumnInfo(name = "artist_names")
    val artistNames: String,
    @ColumnInfo(name = "album_title")
    val albumTitle: String? = null,
    @ColumnInfo(name = "duration_sec")
    val durationSec: Int = 0,
    @ColumnInfo(name = "artwork_uri")
    val artworkUri: String? = null,
    @ColumnInfo(name = "audio_uri")
    val audioUri: String? = null,
    @ColumnInfo(name = "source_type")
    val sourceType: AudioSourceType = AudioSourceType.NONE,
)

@Entity(tableName = "artwork_cache")
data class ArtworkCacheEntity(
    @PrimaryKey
    @ColumnInfo(name = "cache_key")
    val cacheKey: String,
    @ColumnInfo(name = "entity_type")
    val entityType: String,
    @ColumnInfo(name = "remote_url")
    val remoteUrl: String? = null,
    @ColumnInfo(name = "local_file_path")
    val localFilePath: String? = null,
    val status: ArtworkStatus = ArtworkStatus.NONE,
    @ColumnInfo(name = "byte_size")
    val byteSize: Long = 0L,
    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long = 0L,
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey
    val id: Int = 1,
    @ColumnInfo(name = "provider_authority")
    val providerAuthority: String? = null,
    @ColumnInfo(name = "last_revision")
    val lastRevision: Long = 0L,
    @ColumnInfo(name = "last_sync_ms")
    val lastSyncMs: Long = 0L,
    @ColumnInfo(name = "last_sync_status")
    val lastSyncStatus: String = "NEVER",
    @ColumnInfo(name = "last_error_message")
    val lastErrorMessage: String? = null,
    @ColumnInfo(name = "completed_downloads_count")
    val completedDownloadsCount: Int = 0,
    @ColumnInfo(name = "complete_stream_cache_count")
    val completeStreamCacheCount: Int = 0,
    @ColumnInfo(name = "partial_stream_cache_count")
    val partialStreamCacheCount: Int = 0,
    @ColumnInfo(name = "media_store_count")
    val mediaStoreCount: Int = 0,
    @ColumnInfo(name = "unavailable_count")
    val unavailableCount: Int = 0,
    @ColumnInfo(name = "download_cache_bytes")
    val downloadCacheBytes: Long = 0L,
    @ColumnInfo(name = "player_cache_bytes")
    val playerCacheBytes: Long = 0L,
)

data class SongWithSources(
    @Embedded val song: SongEntity,
    @Relation(
        parentColumn = "song_id",
        entityColumn = "song_id",
    )
    val sources: List<AudioSourceEntity> = emptyList(),
)

data class PlaylistWithCount(
    @Embedded val playlist: PlaylistEntity,
    @ColumnInfo(name = "song_count")
    val songCount: Int,
)

data class PlaylistWithSongs(
    @Embedded val playlist: PlaylistEntity,
    @Relation(
        parentColumn = "playlist_id",
        entityColumn = "song_id",
        associateBy = Junction(
            value = PlaylistSongCrossRef::class,
            parentColumn = "playlist_id",
            entityColumn = "song_id",
        ),
    )
    val songs: List<SongEntity>,
)
