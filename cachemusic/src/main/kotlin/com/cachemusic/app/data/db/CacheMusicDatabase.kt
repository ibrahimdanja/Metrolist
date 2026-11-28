package com.cachemusic.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        SongEntity::class,
        AudioSourceEntity::class,
        ArtistEntity::class,
        SongArtistCrossRef::class,
        AlbumEntity::class,
        PlaylistEntity::class,
        PlaylistSongCrossRef::class,
        PlaybackHistoryEntity::class,
        QueueItemEntity::class,
        ArtworkCacheEntity::class,
        SyncStateEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
@TypeConverters(CacheMusicConverters::class)
abstract class CacheMusicDatabase : RoomDatabase() {
    abstract fun dao(): CacheMusicDao
}
