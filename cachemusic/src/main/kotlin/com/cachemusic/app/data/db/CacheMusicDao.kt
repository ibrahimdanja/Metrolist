package com.cachemusic.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.TypeConverter
import com.cachemusic.app.data.model.ArtworkStatus
import com.cachemusic.app.data.model.AudioSourceType
import com.cachemusic.app.data.model.AvailabilityStatus
import kotlinx.coroutines.flow.Flow

class CacheMusicConverters {
    @TypeConverter
    fun fromAudioSourceType(value: AudioSourceType): String = value.name

    @TypeConverter
    fun toAudioSourceType(raw: String): AudioSourceType =
        runCatching { AudioSourceType.valueOf(raw) }.getOrDefault(AudioSourceType.NONE)

    @TypeConverter
    fun fromAvailabilityStatus(value: AvailabilityStatus): String = value.name

    @TypeConverter
    fun toAvailabilityStatus(raw: String): AvailabilityStatus =
        runCatching { AvailabilityStatus.valueOf(raw) }.getOrDefault(AvailabilityStatus.UNAVAILABLE)

    @TypeConverter
    fun fromArtworkStatus(value: ArtworkStatus): String = value.name

    @TypeConverter
    fun toArtworkStatus(raw: String): ArtworkStatus =
        runCatching { ArtworkStatus.valueOf(raw) }.getOrDefault(ArtworkStatus.NONE)
}

@Dao
interface CacheMusicDao {
    @Query("SELECT * FROM songs WHERE availability_status = 'AVAILABLE' ORDER BY date_added_ms DESC")
    fun observeAvailableSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs ORDER BY last_modified_ms DESC, title COLLATE NOCASE ASC")
    fun observeAllSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE availability_status = 'AVAILABLE' ORDER BY last_played_ms DESC LIMIT :limit")
    fun observeRecentlyPlayed(limit: Int = 12): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE availability_status = 'AVAILABLE' ORDER BY date_added_ms DESC LIMIT :limit")
    fun observeRecentlyAdded(limit: Int = 16): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE is_favorite = 1 AND availability_status = 'AVAILABLE' ORDER BY title COLLATE NOCASE ASC")
    fun observeFavorites(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE song_id = :songId LIMIT 1")
    suspend fun getSongById(songId: String): SongEntity?

    @Transaction
    @Query("SELECT * FROM songs WHERE song_id = :songId LIMIT 1")
    suspend fun getSongWithSources(songId: String): SongWithSources?

    @Query("SELECT * FROM songs")
    suspend fun getAllSongsOnce(): List<SongEntity>

    @Query("SELECT * FROM audio_sources WHERE song_id = :songId ORDER BY source_type ASC")
    suspend fun getSourcesForSong(songId: String): List<AudioSourceEntity>

    @Query(
        """
        SELECT * FROM songs
        WHERE title LIKE '%' || :query || '%'
           OR artist_names LIKE '%' || :query || '%'
           OR IFNULL(album_title, '') LIKE '%' || :query || '%'
        ORDER BY availability_status ASC, title COLLATE NOCASE ASC
        LIMIT :limit
        """,
    )
    fun searchSongs(query: String, limit: Int = 80): Flow<List<SongEntity>>

    @Query("SELECT * FROM albums ORDER BY title COLLATE NOCASE ASC")
    fun observeAlbums(): Flow<List<AlbumEntity>>

    @Query("SELECT * FROM albums WHERE title LIKE '%' || :query || '%' OR artist_names LIKE '%' || :query || '%' ORDER BY title COLLATE NOCASE ASC")
    fun searchAlbums(query: String): Flow<List<AlbumEntity>>

    @Query("SELECT * FROM songs WHERE album_id = :albumId ORDER BY title COLLATE NOCASE ASC")
    fun observeSongsForAlbum(albumId: String): Flow<List<SongEntity>>

    @Query("SELECT * FROM artists ORDER BY name COLLATE NOCASE ASC")
    fun observeArtists(): Flow<List<ArtistEntity>>

    @Query("SELECT * FROM artists WHERE name LIKE '%' || :query || '%' ORDER BY name COLLATE NOCASE ASC")
    fun searchArtists(query: String): Flow<List<ArtistEntity>>

    @Query(
        """
        SELECT s.* FROM songs s
        INNER JOIN song_artist_cross_ref ref ON s.song_id = ref.song_id
        WHERE ref.artist_id = :artistId
        ORDER BY s.title COLLATE NOCASE ASC
        """,
    )
    fun observeSongsForArtist(artistId: String): Flow<List<SongEntity>>

    @Query(
        """
        SELECT p.*, COUNT(ps.song_id) AS song_count
        FROM playlists p
        LEFT JOIN playlist_song_cross_ref ps ON p.playlist_id = ps.playlist_id
        GROUP BY p.playlist_id
        ORDER BY p.updated_at_ms DESC
        """,
    )
    fun observePlaylists(): Flow<List<PlaylistWithCount>>

    @Query("SELECT * FROM playlists WHERE name LIKE '%' || :query || '%' ORDER BY updated_at_ms DESC")
    fun searchPlaylists(query: String): Flow<List<PlaylistEntity>>

    @Query(
        """
        SELECT s.* FROM songs s
        INNER JOIN playlist_song_cross_ref ps ON s.song_id = ps.song_id
        WHERE ps.playlist_id = :playlistId
        ORDER BY ps.position ASC
        """,
    )
    fun observeSongsInPlaylist(playlistId: String): Flow<List<SongEntity>>

    @Query("SELECT * FROM playback_history ORDER BY played_at_ms DESC LIMIT :limit")
    fun observePlaybackHistory(limit: Int = 50): Flow<List<PlaybackHistoryEntity>>

    @Query("SELECT * FROM playback_queue ORDER BY position ASC")
    fun observeQueue(): Flow<List<QueueItemEntity>>

    @Query("SELECT * FROM playback_queue ORDER BY position ASC")
    suspend fun getQueueOnce(): List<QueueItemEntity>

    @Query("SELECT * FROM sync_state WHERE id = 1")
    fun observeSyncState(): Flow<SyncStateEntity?>

    @Query("SELECT * FROM sync_state WHERE id = 1")
    suspend fun getSyncState(): SyncStateEntity?

    @Query("SELECT * FROM artwork_cache")
    suspend fun getAllArtworkCache(): List<ArtworkCacheEntity>

    @Query("SELECT * FROM songs WHERE cached_artwork_path IS NULL AND (thumbnail_url IS NOT NULL OR local_artwork_uri IS NOT NULL)")
    suspend fun getSongsMissingArtwork(): List<SongEntity>

    @Query("SELECT * FROM albums WHERE cached_artwork_path IS NULL AND thumbnail_url IS NOT NULL")
    suspend fun getAlbumsMissingArtwork(): List<AlbumEntity>

    @Query("SELECT * FROM artists WHERE cached_artwork_path IS NULL AND thumbnail_url IS NOT NULL")
    suspend fun getArtistsMissingArtwork(): List<ArtistEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSongs(songs: List<SongEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSong(song: SongEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAudioSources(sources: List<AudioSourceEntity>)

    @Query("DELETE FROM audio_sources WHERE source_type IN (:sourceTypes)")
    suspend fun deleteSourcesByTypes(sourceTypes: List<AudioSourceType>)

    @Query("DELETE FROM audio_sources WHERE song_id = :songId")
    suspend fun deleteSourcesForSong(songId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArtists(artists: List<ArtistEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSongArtistRefs(refs: List<SongArtistCrossRef>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAlbums(albums: List<AlbumEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE playlist_id = :playlistId")
    suspend fun deletePlaylist(playlistId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylistSong(ref: PlaylistSongCrossRef)

    @Query("DELETE FROM playlist_song_cross_ref WHERE playlist_id = :playlistId AND song_id = :songId")
    suspend fun removeSongFromPlaylist(playlistId: String, songId: String)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_song_cross_ref WHERE playlist_id = :playlistId")
    suspend fun nextPlaylistPosition(playlistId: String): Int

    @Query("UPDATE playlists SET name = :name, updated_at_ms = :updatedAtMs WHERE playlist_id = :playlistId")
    suspend fun renamePlaylist(playlistId: String, name: String, updatedAtMs: Long)

    @Insert
    suspend fun insertPlaybackHistory(entry: PlaybackHistoryEntity)

    @Query("UPDATE songs SET play_count = play_count + 1, last_played_ms = :playedAtMs WHERE song_id = :songId")
    suspend fun recordSongPlay(songId: String, playedAtMs: Long)

    @Query("UPDATE songs SET is_favorite = :favorite WHERE song_id = :songId")
    suspend fun setFavorite(songId: String, favorite: Boolean)

    @Query("UPDATE songs SET availability_status = :status, preferred_source_type = :sourceType, audio_uri = :audioUri WHERE song_id = :songId")
    suspend fun updateSongAvailability(
        songId: String,
        status: AvailabilityStatus,
        sourceType: AudioSourceType,
        audioUri: String?,
    )

    @Query("UPDATE songs SET cached_artwork_path = :path WHERE song_id = :songId")
    suspend fun updateSongCachedArtwork(songId: String, path: String?)

    @Query("UPDATE albums SET cached_artwork_path = :path WHERE album_id = :albumId")
    suspend fun updateAlbumCachedArtwork(albumId: String, path: String?)

    @Query("UPDATE artists SET cached_artwork_path = :path WHERE artist_id = :artistId")
    suspend fun updateArtistCachedArtwork(artistId: String, path: String?)

    @Query("UPDATE songs SET cached_artwork_path = NULL")
    suspend fun clearAllSongArtworkPaths()

    @Query("UPDATE albums SET cached_artwork_path = NULL")
    suspend fun clearAllAlbumArtworkPaths()

    @Query("UPDATE artists SET cached_artwork_path = NULL")
    suspend fun clearAllArtistArtworkPaths()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertArtworkCache(entry: ArtworkCacheEntity)

    @Query("DELETE FROM artwork_cache")
    suspend fun clearArtworkCacheTable()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncState(state: SyncStateEntity)

    @Query("DELETE FROM playback_queue")
    suspend fun clearQueue()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQueueItems(items: List<QueueItemEntity>)

    @Transaction
    suspend fun replaceQueue(items: List<QueueItemEntity>) {
        clearQueue()
        if (items.isNotEmpty()) {
            insertQueueItems(items)
        }
    }
}
