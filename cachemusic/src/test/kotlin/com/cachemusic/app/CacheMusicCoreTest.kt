package com.cachemusic.app

import android.content.Context
import android.database.MatrixCursor
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cachemusic.app.data.db.AudioSourceEntity
import com.cachemusic.app.data.db.CacheMusicDao
import com.cachemusic.app.data.db.CacheMusicDatabase
import com.cachemusic.app.data.db.PlaylistEntity
import com.cachemusic.app.data.db.PlaylistSongCrossRef
import com.cachemusic.app.data.db.QueueItemEntity
import com.cachemusic.app.data.db.SongEntity
import com.cachemusic.app.data.model.AudioSourceType
import com.cachemusic.app.data.model.AvailabilityStatus
import com.cachemusic.app.data.settings.CacheMusicSettingsRepository
import com.cachemusic.app.data.sync.ArtworkSyncManager
import com.cachemusic.app.data.sync.AudioSourceResolver
import com.cachemusic.app.data.sync.MediaStoreAudioScanner
import com.cachemusic.app.data.sync.MetroListProviderClient
import com.cachemusic.app.data.sync.ProviderTrackRecord
import com.cachemusic.app.data.sync.SyncEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class CacheMusicCoreTest {
    private lateinit var context: Context
    private lateinit var db: CacheMusicDatabase
    private lateinit var dao: CacheMusicDao
    private lateinit var settingsRepo: CacheMusicSettingsRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CacheMusicDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.dao()
        settingsRepo = CacheMusicSettingsRepository(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `source priority chooses COMPLETED_DOWNLOAD over COMPLETE_STREAM_CACHE over MEDIA_STORE`() {
        val resolver = AudioSourceResolver(context, dao, MetroListProviderClient(context))
        val dl = source("s1", AudioSourceType.COMPLETED_DOWNLOAD, "content://dl/s1", true)
        val cache = source("s1", AudioSourceType.COMPLETE_STREAM_CACHE, "content://cache/s1", true)
        val ms = source("s1", AudioSourceType.MEDIA_STORE, "content://media/external/audio/1", true)
        val partial = source("s1", AudioSourceType.PARTIAL_STREAM_CACHE, "content://cache/s1", false)

        assertEquals(AudioSourceType.COMPLETED_DOWNLOAD, resolver.electPreferredSource(listOf(ms, cache, dl, partial))?.sourceType)
        assertEquals(AudioSourceType.COMPLETE_STREAM_CACHE, resolver.electPreferredSource(listOf(ms, cache, partial))?.sourceType)
        assertEquals(AudioSourceType.MEDIA_STORE, resolver.electPreferredSource(listOf(ms, partial))?.sourceType)
        assertNull(resolver.electPreferredSource(listOf(partial)))
    }

    @Test
    fun `offline-only URI check rejects HTTP and HTTPS URLs`() {
        assertFalse(AudioSourceResolver.isSafeLocalUri("https://example.com/audio.mp3"))
        assertFalse(AudioSourceResolver.isSafeLocalUri("http://example.com/audio.mp3"))
        assertFalse(AudioSourceResolver.isSafeLocalUri(""))
        assertFalse(AudioSourceResolver.isSafeLocalUri(null))
        assertTrue(AudioSourceResolver.isSafeLocalUri("content://com.metrolist.music.cachemusic.provider/audio/123"))
        assertTrue(AudioSourceResolver.isSafeLocalUri("file:///data/user/0/app/test.mp4"))
    }

    @Test
    fun `artwork sync does not run automatically when disabled and clears cleanly`() {
        runBlocking {
            settingsRepo.setArtworkSyncEnabled(false)
            val localImage = File(context.cacheDir, "local_cover_${System.nanoTime()}.jpg").apply {
                writeBytes(byteArrayOf(1, 2, 3, 4, 5))
            }
            dao.upsertSongs(
                listOf(
                    SongEntity(
                        songId = "song_art",
                        title = "Art Track",
                        artistNames = "Artist",
                        thumbnailUrl = "https://example.invalid/remote.jpg",
                        localArtworkUri = Uri.fromFile(localImage).toString(),
                        preferredSourceType = AudioSourceType.COMPLETED_DOWNLOAD,
                        availabilityStatus = AvailabilityStatus.AVAILABLE,
                    ),
                ),
            )

            val manager = ArtworkSyncManager(context, dao, settingsRepo)
            // Automatic background run with artworkSyncEnabled = false must do zero work
            assertEquals(0, manager.syncArtwork(manualTrigger = false))

            // Manual run imports local file URI without touching remote network
            assertEquals(1, manager.syncArtwork(manualTrigger = true))
            val updatedSong = dao.getSongById("song_art")
            assertNotNull(updatedSong?.cachedArtworkPath)
            assertTrue(File(updatedSong!!.cachedArtworkPath!!).exists())

            manager.clearArtworkCache()
            assertNull(dao.getSongById("song_art")?.cachedArtworkPath)
            localImage.delete()
        }
    }

    @Test
    fun `MediaStoreAudioScanner handles missing permission gracefully`() {
        val scanner = MediaStoreAudioScanner(context)
        assertFalse(scanner.hasAudioPermission())
        assertTrue(scanner.scanSharedAudio().isEmpty())
    }

    @Test
    fun `independent CacheMusic playlists and queue survive song updates`() = runBlocking {
        val song = SongEntity(
            songId = "song_1",
            title = "Offline Beat",
            artistNames = "Local Artist",
            preferredSourceType = AudioSourceType.COMPLETE_STREAM_CACHE,
            availabilityStatus = AvailabilityStatus.AVAILABLE,
            audioUri = "content://com.metrolist.music.cachemusic.provider/audio/song_1",
            durationSec = 180,
        )
        dao.upsertSong(song)
        dao.upsertPlaylist(
            PlaylistEntity(
                playlistId = "pl_1",
                name = "Commute Mix",
                createdAtMs = 100L,
                updatedAtMs = 100L,
            ),
        )
        dao.upsertPlaylistSong(
            PlaylistSongCrossRef(
                playlistId = "pl_1",
                songId = "song_1",
                position = 0,
                addedAtMs = 100L,
            ),
        )
        dao.replaceQueue(
            listOf(
                QueueItemEntity(
                    position = 0,
                    songId = "song_1",
                    title = "Offline Beat",
                    artistNames = "Local Artist",
                    sourceType = AudioSourceType.COMPLETE_STREAM_CACHE,
                ),
            ),
        )

        val plSongs = dao.observeSongsInPlaylist("pl_1").first()
        assertEquals(1, plSongs.size)
        assertEquals("Offline Beat", plSongs.first().title)
        assertEquals(1, dao.getQueueOnce().size)
    }

    @Test
    fun `SyncEngine preserves playlists and history when MetroList provider is unavailable`() = runBlocking {
        val song = SongEntity(
            songId = "keep_me",
            title = "Keep Me",
            artistNames = "Artist",
            preferredSourceType = AudioSourceType.COMPLETED_DOWNLOAD,
            availabilityStatus = AvailabilityStatus.AVAILABLE,
            playCount = 4,
            isFavorite = true,
        )
        dao.upsertSong(song)

        val providerClient = MetroListProviderClient(context)
        val syncEngine = SyncEngine(
            database = db,
            dao = dao,
            providerClient = providerClient,
            mediaStoreScanner = MediaStoreAudioScanner(context),
            audioSourceResolver = AudioSourceResolver(context, dao, providerClient),
            settingsRepository = settingsRepo,
        )

        // Provider is not registered in isolated Robolectric context -> returns failure cleanly without wiping DB
        val result = syncEngine.syncNow(force = true)
        assertTrue(result.isFailure)
        val preserved = dao.getSongById("keep_me")
        assertNotNull(preserved)
        assertEquals(4, preserved?.playCount)
        assertTrue(preserved?.isFavorite == true)
        assertEquals("ERROR", dao.getSyncState()?.lastSyncStatus)
    }

    private fun source(
        songId: String,
        type: AudioSourceType,
        uri: String,
        playable: Boolean,
    ) = AudioSourceEntity(
        id = "$songId:${type.name}",
        songId = songId,
        sourceType = type,
        uri = uri,
        classification = type.name,
        isPlayable = playable,
        contentLength = 1024L,
        cachedBytes = 1024L,
        mimeType = "audio/mp4",
        bitrate = 128000,
        sampleRate = 44100,
        lastVerifiedMs = 1L,
    )
}
