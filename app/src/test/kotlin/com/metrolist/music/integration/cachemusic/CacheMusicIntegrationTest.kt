package com.metrolist.music.integration.cachemusic

import android.content.Context
import android.os.Binder
import android.os.Process
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class CacheMusicIntegrationTest {
    private lateinit var context: Context
    private lateinit var tempRoot: File
    private lateinit var databaseProvider: StandaloneDatabaseProvider
    private val openCaches = mutableListOf<SimpleCache>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempRoot = File(context.cacheDir, "cachemusic_test_${System.nanoTime()}").apply { mkdirs() }
        databaseProvider = StandaloneDatabaseProvider(context)
    }

    @After
    fun tearDown() {
        openCaches.forEach { runCatching { it.release() } }
        openCaches.clear()
        runCatching { databaseProvider.close() }
        tempRoot.deleteRecursively()
    }

    private fun newCache(name: String, maxBytes: Long? = null, leaseManager: ReaderLeaseManager? = null): SimpleCache {
        val dir = File(tempRoot, name).apply { mkdirs() }
        val evictor =
            if (maxBytes != null && leaseManager != null) {
                LeaseAwareCacheEvictor(maxBytes, leaseManager)
            } else {
                NoOpCacheEvictor()
            }
        return SimpleCache(dir, evictor, databaseProvider).also { openCaches.add(it) }
    }

    private fun writeSpan(cache: SimpleCache, key: String, offset: Long, bytes: ByteArray, totalLength: Long? = null) {
        val lockedSpan = cache.startReadWrite(key, offset, bytes.size.toLong())
        try {
            val file = cache.startFile(key, offset, bytes.size.toLong())
            file.outputStream().use { it.write(bytes) }
            cache.commitFile(file, bytes.size.toLong())
        } finally {
            cache.releaseHoleSpan(lockedSpan)
        }
        if (totalLength != null) {
            val mutations = ContentMetadataMutations().apply {
                ContentMetadataMutations.setContentLength(this, totalLength)
            }
            cache.applyContentMetadataMutations(key, mutations)
        }
    }

    @Test
    fun `complete fragmented multi-span entry is detected and read seamlessly with seeking`() {
        val cache = newCache("fragmented")
        val fullPayload = ByteArray(2300) { idx -> ((idx * 31 + 7) and 0xFF).toByte() }
        writeSpan(cache, "song_frag", 0L, fullPayload.copyOfRange(0, 1000), totalLength = 2300L)
        writeSpan(cache, "song_frag", 1000L, fullPayload.copyOfRange(1000, 1700), totalLength = 2300L)
        writeSpan(cache, "song_frag", 1700L, fullPayload.copyOfRange(1700, 2300), totalLength = 2300L)

        val inspection = inspectCacheEntry(cache, "song_frag", knownContentLength = 2300L, requireDownloadCompleted = false)
        assertEquals(AudioClassification.COMPLETE_STREAM_CACHE, inspection.classification)
        assertEquals(2300L, inspection.contentLength)
        assertEquals(2300L, inspection.cachedBytes)
        assertEquals(3, inspection.validSpans.size)

        val leaseManager = ReaderLeaseManager()
        val lease = leaseManager.acquire("song_frag", AudioSourceKind.PLAYER_CACHE)
        assertTrue(leaseManager.isLeased("song_frag"))

        AudioFileResolver.SpanReaderSession(
            spans = inspection.validSpans,
            totalLength = inspection.contentLength,
            lease = lease,
            readerLeaseManager = leaseManager,
        ).use { session ->
            // Read across boundary between span 0 (0..999) and span 1 (1000..1699) and span 2 (1700..2299)
            val crossSpanBuf = ByteArray(900)
            val readCross = session.read(offset = 900L, requestedSize = 900, destination = crossSpanBuf)
            assertEquals(900, readCross)
            assertArrayEquals(fullPayload.copyOfRange(900, 1800), crossSpanBuf)

            // Seek near EOF and verify clamping
            val tailBuf = ByteArray(500)
            val readTail = session.read(offset = 2100L, requestedSize = 500, destination = tailBuf)
            assertEquals(200, readTail)
            assertArrayEquals(fullPayload.copyOfRange(2100, 2300), tailBuf.copyOfRange(0, 200))
        }

        assertFalse(leaseManager.isLeased("song_frag"))
    }

    @Test
    fun `partial cache entry with gap or unknown length is never promoted to complete`() {
        val cache = newCache("partial")
        val chunk1 = ByteArray(512) { 1 }
        val chunk3 = ByteArray(512) { 3 }
        // Missing middle range [512, 1024)
        writeSpan(cache, "song_gap", 0L, chunk1, totalLength = 1536L)
        writeSpan(cache, "song_gap", 1024L, chunk3, totalLength = 1536L)

        val gapInspection = inspectCacheEntry(cache, "song_gap", knownContentLength = 1536L)
        assertEquals(AudioClassification.PARTIAL_STREAM_CACHE, gapInspection.classification)
        assertEquals(1024L, gapInspection.cachedBytes)

        // Entry with unknown contentLength must be classified as PARTIAL_STREAM_CACHE
        writeSpan(cache, "song_unknown", 0L, chunk1, totalLength = null)
        val unknownInspection = inspectCacheEntry(cache, "song_unknown", knownContentLength = null)
        assertEquals(AudioClassification.PARTIAL_STREAM_CACHE, unknownInspection.classification)
    }

    @Test
    fun `corrupt deleted backing span file is classified as INVALID and missing key as MISSING`() {
        val cache = newCache("corrupt")
        val payload = ByteArray(1024) { 42 }
        writeSpan(cache, "song_corrupt", 0L, payload, totalLength = 1024L)
        val spanFile = cache.getCachedSpans("song_corrupt").first().file!!
        assertTrue(spanFile.delete())

        val corruptInspection = inspectCacheEntry(cache, "song_corrupt", knownContentLength = 1024L)
        assertEquals(AudioClassification.INVALID, corruptInspection.classification)
        assertTrue(corruptInspection.hasCorruptSpan)

        val missingInspection = inspectCacheEntry(cache, "does_not_exist", knownContentLength = 1024L)
        assertEquals(AudioClassification.MISSING, missingInspection.classification)
    }

    @Test
    fun `LeaseAwareCacheEvictor protects actively leased keys and defers deletion until release`() {
        val leaseManager = ReaderLeaseManager()
        val cache = newCache("eviction", maxBytes = 1500L, leaseManager = leaseManager)

        val lease = leaseManager.acquire("protected_song", AudioSourceKind.PLAYER_CACHE)
        writeSpan(cache, "protected_song", 0L, ByteArray(1000) { 1 }, totalLength = 1000L)
        Thread.sleep(5)
        writeSpan(cache, "evictable_song", 0L, ByteArray(1000) { 2 }, totalLength = 1000L)

        // Adding protected+evictable exceeded 1500 bytes; protected_song was older, so evictable_song must be evicted instead,
        // or if a third entry arrives, protected_song remains intact!
        Thread.sleep(5)
        writeSpan(cache, "new_song", 0L, ByteArray(400) { 3 }, totalLength = 400L)

        assertTrue(cache.isCached("protected_song", 0L, 1000L))

        var deferredRan = false
        val ranImmediately = leaseManager.runOrDeferIfLeased("protected_song", AudioSourceKind.PLAYER_CACHE) {
            deferredRan = true
        }
        assertFalse(ranImmediately)
        assertFalse(deferredRan)

        leaseManager.release(lease.leaseId)
        assertTrue(deferredRan)
    }

    @Test
    fun `AccessPermissionManager permits own uid and computes deterministic authority`() {
        val manager = AccessPermissionManager(context)
        assertEquals(Process.myUid(), Binder.getCallingUid())
        assertTrue(manager.isCallerAuthorized(context.packageName))
        assertEquals("${context.packageName}.cachemusic.provider", CacheMusicContract.authorityForPackage(context.packageName))
    }
}
