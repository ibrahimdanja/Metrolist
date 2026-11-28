/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.integration.cachemusic

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import androidx.core.content.getSystemService
import androidx.media3.datasource.cache.CacheSpan
import coil3.disk.DiskCache
import coil3.imageLoader
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.Closeable
import java.io.FileNotFoundException
import java.io.RandomAccessFile
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves complete MetroList download or streaming-cache entries into seekable,
 * lease-protected [ParcelFileDescriptor] streams backed directly by Media3's
 * potentially fragmented multi-span `.v3.exo` cache files without duplicating audio.
 */
@Singleton
class AudioFileResolver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadRepository: DownloadRepository,
    private val cacheIndexRepository: CacheIndexRepository,
    private val readerLeaseManager: ReaderLeaseManager,
) {
    data class ResolvedAudio(
        val songId: String,
        val sourceKind: AudioSourceKind,
        val contentLength: Long,
        val spans: List<CacheSpan>,
    )

    private val proxyThread: HandlerThread by lazy {
        HandlerThread("CacheMusicProxyFd").apply { start() }
    }
    private val proxyHandler: Handler by lazy { Handler(proxyThread.looper) }

    fun resolvePlayableAudio(
        songId: String,
        preferredSource: AudioSourceKind? = null,
    ): ResolvedAudio? {
        val song = cacheIndexRepository.loadSongMetadata(songId)

        if (preferredSource == null || preferredSource == AudioSourceKind.DOWNLOAD_CACHE) {
            val dl = downloadRepository.inspectDownload(songId, song)
            if (dl != null &&
                dl.inspection.classification == AudioClassification.COMPLETED_DOWNLOAD &&
                dl.inspection.contentLength > 0L &&
                dl.inspection.validSpans.isNotEmpty()
            ) {
                return ResolvedAudio(
                    songId = songId,
                    sourceKind = AudioSourceKind.DOWNLOAD_CACHE,
                    contentLength = dl.inspection.contentLength,
                    spans = dl.inspection.validSpans,
                )
            }
            if (preferredSource == AudioSourceKind.DOWNLOAD_CACHE) return null
        }

        if (preferredSource == null || preferredSource == AudioSourceKind.PLAYER_CACHE) {
            val inspection = cacheIndexRepository.inspectSong(songId, song)
            if (inspection.classification == AudioClassification.COMPLETE_STREAM_CACHE &&
                inspection.contentLength > 0L &&
                inspection.validSpans.isNotEmpty()
            ) {
                return ResolvedAudio(
                    songId = songId,
                    sourceKind = AudioSourceKind.PLAYER_CACHE,
                    contentLength = inspection.contentLength,
                    spans = inspection.validSpans,
                )
            }
        }
        return null
    }

    fun openReaderSession(
        songId: String,
        preferredSource: AudioSourceKind? = null,
    ): SpanReaderSession {
        val resolved =
            resolvePlayableAudio(songId, preferredSource)
                ?: throw FileNotFoundException("No complete playable audio available for $songId")
        val lease = readerLeaseManager.acquire(songId, resolved.sourceKind)
        return SpanReaderSession(
            spans = resolved.spans,
            totalLength = resolved.contentLength,
            lease = lease,
            readerLeaseManager = readerLeaseManager,
        )
    }

    fun openAudioFileDescriptor(
        songId: String,
        preferredSource: AudioSourceKind? = null,
    ): ParcelFileDescriptor {
        val session = openReaderSession(songId, preferredSource)
        val storageManager =
            context.getSystemService<StorageManager>()
                ?: run {
                    session.close()
                    throw FileNotFoundException("StorageManager unavailable")
                }

        return try {
            storageManager.openProxyFileDescriptor(
                ParcelFileDescriptor.MODE_READ_ONLY,
                SessionProxyCallback(session),
                proxyHandler,
            )
        } catch (t: Throwable) {
            session.close()
            throw t
        }
    }

    fun openLocalArtworkDescriptor(
        songId: String,
        explicitUrl: String? = null,
    ): ParcelFileDescriptor {
        val diskCache =
            runCatching { context.imageLoader.diskCache }.getOrNull()
                ?: throw FileNotFoundException("Coil disk cache unavailable")

        val song = cacheIndexRepository.loadSongMetadata(songId)
        val candidateUrls =
            listOfNotNull(
                explicitUrl,
                song?.song?.thumbnailUrl,
                song?.album?.thumbnailUrl,
            ).filter { it.isNotBlank() }.distinct()

        var matchedSnapshot: DiskCache.Snapshot? = null
        for (url in candidateUrls) {
            val snapshot = runCatching { diskCache.openSnapshot(url) }.getOrNull()
            if (snapshot != null && snapshot.data.toFile().let { it.exists() && it.length() > 0L }) {
                matchedSnapshot = snapshot
                break
            } else {
                runCatching { snapshot?.close() }
            }
        }

        val snapshot = matchedSnapshot ?: throw FileNotFoundException("No locally cached artwork for $songId")
        val storageManager = context.getSystemService<StorageManager>()
        if (storageManager == null) {
            val file = snapshot.data.toFile()
            snapshot.close()
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        return try {
            val raf = RandomAccessFile(snapshot.data.toFile(), "r")
            val size = raf.length()
            storageManager.openProxyFileDescriptor(
                ParcelFileDescriptor.MODE_READ_ONLY,
                object : ProxyFileDescriptorCallback() {
                    override fun onGetSize(): Long = size

                    override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                        if (offset < 0L) throw ErrnoException("onRead", OsConstants.EINVAL)
                        if (offset >= raf.length()) return 0
                        synchronized(raf) {
                            raf.seek(offset)
                            var totalRead = 0
                            while (totalRead < size) {
                                val read = raf.read(data, totalRead, size - totalRead)
                                if (read <= 0) break
                                totalRead += read
                            }
                            return totalRead
                        }
                    }

                    override fun onRelease() {
                        runCatching { raf.close() }
                        runCatching { snapshot.close() }
                    }
                },
                proxyHandler,
            )
        } catch (t: Throwable) {
            runCatching { snapshot.close() }
            throw t
        }
    }

    /**
     * Seekable, multi-span reader across sorted verified [CacheSpan] segments backed by
     * bounded open [RandomAccessFile] handles and tied to a [ReaderLeaseManager.Lease].
     */
    class SpanReaderSession(
        spans: List<CacheSpan>,
        val totalLength: Long,
        val lease: ReaderLeaseManager.Lease,
        private val readerLeaseManager: ReaderLeaseManager,
    ) : Closeable {
        private val orderedSpans = spans.sortedBy { it.position }
        private val openFiles = HashMap<String, RandomAccessFile>()
        private val ioLock = Any()

        @Volatile
        private var closed = false

        fun read(offset: Long, requestedSize: Int, destination: ByteArray): Int {
            if (closed) throw IllegalStateException("Reader session already closed")
            if (offset < 0L || requestedSize < 0) {
                throw IllegalArgumentException("Invalid read offset=$offset size=$requestedSize")
            }
            if (requestedSize == 0 || offset >= totalLength) return 0

            readerLeaseManager.renew(lease.leaseId)

            val maxToRead = minOf(requestedSize.toLong(), totalLength - offset, destination.size.toLong()).toInt()
            var cursor = offset
            var destOffset = 0

            synchronized(ioLock) {
                while (destOffset < maxToRead) {
                    val span = findSpanAt(cursor) ?: break
                    val file = span.file ?: break
                    val spanLocalOffset = cursor - span.position
                    val availableInSpan = span.length - spanLocalOffset
                    if (availableInSpan <= 0L) break

                    val chunkSize = minOf((maxToRead - destOffset).toLong(), availableInSpan).toInt()
                    val raf =
                        openFiles.getOrPut(file.absolutePath) {
                            RandomAccessFile(file, "r")
                        }
                    raf.seek(spanLocalOffset)
                    val read = raf.read(destination, destOffset, chunkSize)
                    if (read <= 0) break

                    destOffset += read
                    cursor += read
                }
            }
            return destOffset
        }

        private fun findSpanAt(position: Long): CacheSpan? {
            var low = 0
            var high = orderedSpans.lastIndex
            while (low <= high) {
                val mid = (low + high) ushr 1
                val span = orderedSpans[mid]
                val spanEnd = span.position + span.length
                when {
                    position < span.position -> high = mid - 1
                    position >= spanEnd -> low = mid + 1
                    else -> return span
                }
            }
            return null
        }

        override fun close() {
            if (closed) return
            closed = true
            synchronized(ioLock) {
                openFiles.values.forEach { raf -> runCatching { raf.close() } }
                openFiles.clear()
            }
            readerLeaseManager.release(lease.leaseId)
        }
    }

    private class SessionProxyCallback(
        private val session: SpanReaderSession,
    ) : ProxyFileDescriptorCallback() {
        override fun onGetSize(): Long = session.totalLength

        override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
            if (offset < 0L) throw ErrnoException("onRead", OsConstants.EINVAL)
            return try {
                session.read(offset, size, data)
            } catch (_: Throwable) {
                throw ErrnoException("onRead", OsConstants.EIO)
            }
        }

        override fun onRelease() {
            session.close()
        }
    }
}
