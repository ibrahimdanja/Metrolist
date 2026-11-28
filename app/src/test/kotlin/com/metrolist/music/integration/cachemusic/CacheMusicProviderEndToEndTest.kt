package com.metrolist.music.integration.cachemusic

import android.content.Context
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.metrolist.music.db.InternalDatabase
import com.metrolist.music.db.MusicDatabase
import com.metrolist.music.db.entities.FormatEntity
import com.metrolist.music.db.entities.SongEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class CacheMusicProviderEndToEndTest {
    private lateinit var context: Context
    private lateinit var tempRoot: File
    private lateinit var dbProvider: StandaloneDatabaseProvider
    private lateinit var internalDb: InternalDatabase
    private lateinit var musicDb: MusicDatabase
    private lateinit var downloadCache: SimpleCache
    private lateinit var playerCache: SimpleCache

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempRoot = File(context.cacheDir, "provider_e2e_${System.nanoTime()}").apply { mkdirs() }
        dbProvider = StandaloneDatabaseProvider(context)
        internalDb = Room.inMemoryDatabaseBuilder(context, InternalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        musicDb = MusicDatabase(internalDb)
        downloadCache = SimpleCache(File(tempRoot, "dl").apply { mkdirs() }, NoOpCacheEvictor(), dbProvider)
        playerCache = SimpleCache(File(tempRoot, "pl").apply { mkdirs() }, NoOpCacheEvictor(), dbProvider)
    }

    @After
    fun tearDown() {
        runCatching { downloadCache.release() }
        runCatching { playerCache.release() }
        runCatching { internalDb.close() }
        runCatching { dbProvider.close() }
        tempRoot.deleteRecursively()
    }

    private fun writeFullEntry(cache: SimpleCache, key: String, payload: ByteArray) {
        val span = cache.startReadWrite(key, 0L, payload.size.toLong())
        try {
            val file = cache.startFile(key, 0L, payload.size.toLong())
            file.outputStream().use { it.write(payload) }
            cache.commitFile(file, payload.size.toLong())
        } finally {
            cache.releaseHoleSpan(span)
        }
        val mutations = ContentMetadataMutations().apply {
            ContentMetadataMutations.setContentLength(this, payload.size.toLong())
        }
        cache.applyContentMetadataMutations(key, mutations)
    }

    @Test
    fun `SpanInspection distinguishes download cache and player cache completeness cleanly`() {
        val dlBytes = ByteArray(1600) { 7 }
        val pcBytes = ByteArray(1200) { 9 }
        writeFullEntry(downloadCache, "track_dl", dlBytes)
        writeFullEntry(playerCache, "track_pc", pcBytes)

        internalDb.dao.upsert(
            SongEntity(
                id = "track_dl",
                title = "Downloaded Song",
                duration = 180,
                isDownloaded = true,
                dateDownload = LocalDateTime.now(),
            ),
        )
        internalDb.dao.upsert(
            FormatEntity(
                id = "track_dl",
                itag = 140,
                mimeType = "audio/mp4",
                codecs = "mp4a.40.2",
                bitrate = 128000,
                sampleRate = 44100,
                contentLength = 1600L,
                loudnessDb = -2.0,
                playbackUrl = null,
            ),
        )

        val dlInspect = inspectCacheEntry(downloadCache, "track_dl", knownContentLength = 1600L, requireDownloadCompleted = true)
        assertEquals(AudioClassification.COMPLETED_DOWNLOAD, dlInspect.classification)

        val pcInspect = inspectCacheEntry(playerCache, "track_pc", knownContentLength = 1200L, requireDownloadCompleted = false)
        assertEquals(AudioClassification.COMPLETE_STREAM_CACHE, pcInspect.classification)

        val leaseManager = ReaderLeaseManager()
        val lease = leaseManager.acquire("track_pc", AudioSourceKind.PLAYER_CACHE)
        assertTrue(leaseManager.isLeased("track_pc", AudioSourceKind.PLAYER_CACHE))
        assertFalse(leaseManager.isLeased("track_dl", AudioSourceKind.DOWNLOAD_CACHE))

        var cleaned = false
        assertFalse(leaseManager.runOrDeferIfLeased("track_pc", AudioSourceKind.PLAYER_CACHE) { cleaned = true })
        assertFalse(cleaned)
        assertTrue(leaseManager.release(lease.leaseId))
        assertTrue(cleaned)
    }
}
