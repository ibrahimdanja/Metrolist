package com.cachemusic.app.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.cacheMusicDataStore by preferencesDataStore(name = "cachemusic_settings")

data class CacheMusicSettings(
    val artworkSyncEnabled: Boolean = false,
    val syncAlbumCovers: Boolean = true,
    val syncArtistImages: Boolean = false,
    val syncMissingArtworkOnly: Boolean = true,
    val scanMediaStoreEnabled: Boolean = false,
    val offlineOnlyAudio: Boolean = true,
    val resumeLastQueue: Boolean = true,
    val themeMode: String = "SYSTEM",
    val lastArtworkSyncMs: Long = 0L,
)

@Singleton
class CacheMusicSettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val ARTWORK_SYNC_ENABLED = booleanPreferencesKey("artwork_sync_enabled")
        val SYNC_ALBUM_COVERS = booleanPreferencesKey("sync_album_covers")
        val SYNC_ARTIST_IMAGES = booleanPreferencesKey("sync_artist_images")
        val SYNC_MISSING_ARTWORK_ONLY = booleanPreferencesKey("sync_missing_artwork_only")
        val SCAN_MEDIA_STORE_ENABLED = booleanPreferencesKey("scan_media_store_enabled")
        val OFFLINE_ONLY_AUDIO = booleanPreferencesKey("offline_only_audio")
        val RESUME_LAST_QUEUE = booleanPreferencesKey("resume_last_queue")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LAST_ARTWORK_SYNC_MS = longPreferencesKey("last_artwork_sync_ms")
    }

    val settings: Flow<CacheMusicSettings> =
        context.cacheMusicDataStore.data.map { prefs ->
            CacheMusicSettings(
                artworkSyncEnabled = prefs[Keys.ARTWORK_SYNC_ENABLED] ?: false,
                syncAlbumCovers = prefs[Keys.SYNC_ALBUM_COVERS] ?: true,
                syncArtistImages = prefs[Keys.SYNC_ARTIST_IMAGES] ?: false,
                syncMissingArtworkOnly = prefs[Keys.SYNC_MISSING_ARTWORK_ONLY] ?: true,
                scanMediaStoreEnabled = prefs[Keys.SCAN_MEDIA_STORE_ENABLED] ?: false,
                offlineOnlyAudio = prefs[Keys.OFFLINE_ONLY_AUDIO] ?: true,
                resumeLastQueue = prefs[Keys.RESUME_LAST_QUEUE] ?: true,
                themeMode = prefs[Keys.THEME_MODE] ?: "SYSTEM",
                lastArtworkSyncMs = prefs[Keys.LAST_ARTWORK_SYNC_MS] ?: 0L,
            )
        }

    suspend fun setArtworkSyncEnabled(enabled: Boolean) {
        context.cacheMusicDataStore.edit { it[Keys.ARTWORK_SYNC_ENABLED] = enabled }
    }

    suspend fun setSyncAlbumCovers(enabled: Boolean) {
        context.cacheMusicDataStore.edit { it[Keys.SYNC_ALBUM_COVERS] = enabled }
    }

    suspend fun setSyncArtistImages(enabled: Boolean) {
        context.cacheMusicDataStore.edit { it[Keys.SYNC_ARTIST_IMAGES] = enabled }
    }

    suspend fun setSyncMissingArtworkOnly(enabled: Boolean) {
        context.cacheMusicDataStore.edit { it[Keys.SYNC_MISSING_ARTWORK_ONLY] = enabled }
    }

    suspend fun setScanMediaStoreEnabled(enabled: Boolean) {
        context.cacheMusicDataStore.edit { it[Keys.SCAN_MEDIA_STORE_ENABLED] = enabled }
    }

    suspend fun setOfflineOnlyAudio(enabled: Boolean) {
        context.cacheMusicDataStore.edit { it[Keys.OFFLINE_ONLY_AUDIO] = enabled }
    }

    suspend fun setResumeLastQueue(enabled: Boolean) {
        context.cacheMusicDataStore.edit { it[Keys.RESUME_LAST_QUEUE] = enabled }
    }

    suspend fun setThemeMode(mode: String) {
        context.cacheMusicDataStore.edit { it[Keys.THEME_MODE] = mode }
    }

    suspend fun updateLastArtworkSyncMs(timestampMs: Long) {
        context.cacheMusicDataStore.edit { it[Keys.LAST_ARTWORK_SYNC_MS] = timestampMs }
    }
}
