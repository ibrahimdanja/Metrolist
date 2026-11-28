/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.integration.cachemusic

import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import com.metrolist.music.db.entities.Song
import com.metrolist.music.di.DownloadCache
import com.metrolist.music.playback.DownloadUtil
import javax.inject.Inject
import javax.inject.Singleton

data class DownloadRecord(
    val songId: String,
    val state: Int,
    val contentLength: Long,
    val bytesDownloaded: Long,
    val startTimeMs: Long,
    val updateTimeMs: Long,
    val inspection: SpanInspection,
)

/**
 * Reads completed and in-progress download entries from MetroList's [DownloadManager] and
 * verifies physical completeness in [downloadCache].
 */
@Singleton
class DownloadRepository @Inject constructor(
    private val downloadUtil: DownloadUtil,
    @DownloadCache private val downloadCache: Cache,
) {
    fun listDownloads(songLookup: (String) -> Song?): Map<String, DownloadRecord> {
        val downloadsById = linkedMapOf<String, Download>()
        runCatching {
            downloadUtil.downloadManager.downloadIndex.getDownloads().use { cursor ->
                while (cursor.moveToNext()) {
                    val download = cursor.download
                    downloadsById[download.request.id] = download
                }
            }
        }

        // Also include keys present in downloadCache in case an entry is cached outside DownloadIndex.
        val cacheKeys = runCatching { downloadCache.keys.toSet() }.getOrDefault(emptySet())
        val allIds = downloadsById.keys + cacheKeys

        val records = linkedMapOf<String, DownloadRecord>()
        for (songId in allIds) {
            val download = downloadsById[songId]
            val song = songLookup(songId)
            val isDbDownloaded = song?.song?.isDownloaded == true
            val isCompleted =
                download?.state == Download.STATE_COMPLETED ||
                    (download == null && isDbDownloaded)

            val knownLength =
                download?.contentLength?.takeIf { it > 0L }
                    ?: song?.format?.contentLength?.takeIf { it > 0L }
                    ?: download?.bytesDownloaded?.takeIf { isCompleted && it > 0L }

            val inspection =
                inspectCacheEntry(
                    cache = downloadCache,
                    key = songId,
                    knownContentLength = knownLength,
                    requireDownloadCompleted = isCompleted,
                )

            // If DownloadManager itself says downloading/failed/stopped, never upgrade to COMPLETED_DOWNLOAD.
            val normalizedInspection =
                if (!isCompleted && inspection.classification == AudioClassification.COMPLETED_DOWNLOAD) {
                    inspection.copy(classification = AudioClassification.PARTIAL_STREAM_CACHE)
                } else {
                    inspection
                }

            records[songId] =
                DownloadRecord(
                    songId = songId,
                    state = download?.state ?: if (isDbDownloaded) Download.STATE_COMPLETED else Download.STATE_QUEUED,
                    contentLength = normalizedInspection.contentLength,
                    bytesDownloaded = download?.bytesDownloaded ?: normalizedInspection.cachedBytes,
                    startTimeMs = download?.startTimeMs ?: 0L,
                    updateTimeMs = download?.updateTimeMs ?: 0L,
                    inspection = normalizedInspection,
                )
        }
        return records
    }

    fun inspectDownload(songId: String, song: Song?): DownloadRecord? {
        val download = runCatching {
            downloadUtil.downloadManager.downloadIndex.getDownload(songId)
        }.getOrNull()
        val hasCacheSpans = runCatching { downloadCache.getCachedSpans(songId).isNotEmpty() }.getOrDefault(false)
        if (download == null && !hasCacheSpans && song?.song?.isDownloaded != true) {
            return null
        }

        val isCompleted =
            download?.state == Download.STATE_COMPLETED ||
                (download == null && song?.song?.isDownloaded == true)
        val knownLength =
            download?.contentLength?.takeIf { it > 0L }
                ?: song?.format?.contentLength?.takeIf { it > 0L }
                ?: download?.bytesDownloaded?.takeIf { isCompleted && it > 0L }

        val rawInspection =
            inspectCacheEntry(
                cache = downloadCache,
                key = songId,
                knownContentLength = knownLength,
                requireDownloadCompleted = isCompleted,
            )
        val inspection =
            if (!isCompleted && rawInspection.classification == AudioClassification.COMPLETED_DOWNLOAD) {
                rawInspection.copy(classification = AudioClassification.PARTIAL_STREAM_CACHE)
            } else {
                rawInspection
            }

        return DownloadRecord(
            songId = songId,
            state = download?.state ?: if (song?.song?.isDownloaded == true) Download.STATE_COMPLETED else Download.STATE_QUEUED,
            contentLength = inspection.contentLength,
            bytesDownloaded = download?.bytesDownloaded ?: inspection.cachedBytes,
            startTimeMs = download?.startTimeMs ?: 0L,
            updateTimeMs = download?.updateTimeMs ?: 0L,
            inspection = inspection,
        )
    }

    fun cacheSpaceBytes(): Long =
        runCatching { downloadCache.cacheSpace }.getOrDefault(0L)
}
