package com.cachemusic.app

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.provider.BaseColumns
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cachemusic.app.data.db.CacheMusicDao
import com.cachemusic.app.data.db.CacheMusicDatabase
import com.cachemusic.app.data.model.AudioSourceType
import com.cachemusic.app.data.model.AvailabilityStatus
import com.cachemusic.app.data.settings.CacheMusicSettingsRepository
import com.cachemusic.app.data.sync.AudioSourceResolver
import com.cachemusic.app.data.sync.MediaStoreAudioScanner
import com.cachemusic.app.data.sync.MetroListProviderClient
import com.cachemusic.app.data.sync.SyncEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class SyncEngineIntegrationTest {
    private lateinit var context: Context
    private lateinit var db: CacheMusicDatabase
    private lateinit var dao: CacheMusicDao
    private lateinit var settingsRepo: CacheMusicSettingsRepository
    private lateinit var fakeProvider: FakeMetroListProvider

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CacheMusicDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.dao()
        settingsRepo = CacheMusicSettingsRepository(context)

        val authority = "com.metrolist.music.debug.cachemusic.provider"
        val info = ProviderInfo().apply {
            this.authority = authority
            this.packageName = "com.metrolist.music.debug"
            this.name = FakeMetroListProvider::class.java.name
            this.exported = true
        }
        fakeProvider = Robolectric.buildContentProvider(FakeMetroListProvider::class.java).create(info).get()
        Shadows.shadowOf(context.packageManager).addOrUpdateProvider(info)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `SyncEngine discovers completed download and complete cache while blocking partial cache`() = runBlocking {
        fakeProvider.revision = 10L
        fakeProvider.tracks = listOf(
            FakeTrack("song_dl", "Downloaded Hit", "COMPLETED_DOWNLOAD", "DOWNLOAD_CACHE", true, 5000L, 5000L),
            FakeTrack("song_cache", "Cached Jam", "COMPLETE_STREAM_CACHE", "PLAYER_CACHE", true, 4000L, 4000L),
            FakeTrack("song_part", "Partial Clip", "PARTIAL_STREAM_CACHE", "PLAYER_CACHE", false, 4000L, 1200L),
        )

        val providerClient = MetroListProviderClient(context)
        val resolver = AudioSourceResolver(context, dao, providerClient)
        val syncEngine = SyncEngine(
            database = db,
            dao = dao,
            providerClient = providerClient,
            mediaStoreScanner = MediaStoreAudioScanner(context),
            audioSourceResolver = resolver,
            settingsRepository = settingsRepo,
        )

        val state = syncEngine.syncNow(force = true).getOrThrow()
        assertEquals(1, state.completedDownloadsCount)
        assertEquals(1, state.completeStreamCacheCount)
        assertEquals(1, state.partialStreamCacheCount)

        val dl = dao.getSongById("song_dl")!!
        assertEquals(AvailabilityStatus.AVAILABLE, dl.availabilityStatus)
        assertEquals(AudioSourceType.COMPLETED_DOWNLOAD, dl.preferredSourceType)
        assertNotNull(dl.audioUri)

        val partial = dao.getSongById("song_part")!!
        assertEquals(AvailabilityStatus.PARTIAL, partial.availabilityStatus)
        assertNull(partial.audioUri)

        // Verify live resolution & local fallback when cached entry disappears
        val resolved = resolver.resolvePlayableSource(dl)
        assertNotNull(resolved)
        assertEquals(AudioSourceType.COMPLETED_DOWNLOAD, resolved?.sourceType)

        // Simulate MetroList evicting song_cache on revision 11
        fakeProvider.revision = 11L
        fakeProvider.tracks = listOf(
            FakeTrack("song_dl", "Downloaded Hit", "COMPLETED_DOWNLOAD", "DOWNLOAD_CACHE", true, 5000L, 5000L),
        )
        syncEngine.syncNow(force = false).getOrThrow()
        val evicted = dao.getSongById("song_cache")!!
        assertEquals(AvailabilityStatus.UNAVAILABLE, evicted.availabilityStatus)
        assertNull(evicted.audioUri)
        assertTrue(dao.observeAvailableSongs().first().none { it.songId == "song_cache" })
    }

    data class FakeTrack(
        val id: String,
        val title: String,
        val classification: String,
        val sourceKind: String,
        val playable: Boolean,
        val contentLength: Long,
        val cachedBytes: Long,
    )

    class FakeMetroListProvider : ContentProvider() {
        var revision: Long = 1L
        var tracks: List<FakeTrack> = emptyList()

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val cols = arrayOf(
                BaseColumns._ID,
                "song_id",
                "title",
                "artist_names",
                "artist_json",
                "classification",
                "source_kind",
                "is_playable",
                "content_length",
                "cached_bytes",
                "audio_uri",
            )
            val cursor = MatrixCursor(cols)
            tracks.forEachIndexed { idx, t ->
                cursor.addRow(
                    arrayOf<Any?>(
                        idx.toLong() + 1L,
                        t.id,
                        t.title,
                        "Test Artist",
                        """[{"id":"art_1","name":"Test Artist"}]""",
                        t.classification,
                        t.sourceKind,
                        if (t.playable) 1 else 0,
                        t.contentLength,
                        t.cachedBytes,
                        "content://com.metrolist.music.debug.cachemusic.provider/audio/${t.id}?source=${t.sourceKind}",
                    ),
                )
            }
            return cursor
        }

        override fun call(method: String, arg: String?, extras: Bundle?): Bundle =
            when (method) {
                MetroListProviderClient.METHOD_GET_SYNC_STATUS -> Bundle().apply {
                    putLong("revision", revision)
                    putLong("last_updated_ms", 1000L)
                    putInt("completed_download_count", tracks.count { it.classification == "COMPLETED_DOWNLOAD" })
                    putInt("complete_stream_cache_count", tracks.count { it.classification == "COMPLETE_STREAM_CACHE" })
                    putInt("partial_stream_cache_count", tracks.count { it.classification == "PARTIAL_STREAM_CACHE" })
                }
                MetroListProviderClient.METHOD_VERIFY_INTEGRITY -> {
                    val found = tracks.find { it.id == arg }
                    Bundle().apply {
                        putString("classification", found?.classification ?: "MISSING")
                        putString("source_kind", found?.sourceKind ?: "NONE")
                        putBoolean("is_playable", found?.playable == true)
                        putLong("content_length", found?.contentLength ?: 0L)
                        putLong("cached_bytes", found?.cachedBytes ?: 0L)
                    }
                }
                else -> Bundle()
            }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
