/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.integration.cachemusic

import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import com.metrolist.music.db.MusicDatabase
import com.metrolist.music.db.entities.Song
import com.metrolist.music.di.PlayerCache
import javax.inject.Inject
import javax.inject.Singleton

data class SpanInspection(
    val classification: AudioClassification,
    val contentLength: Long,
    val cachedBytes: Long,
    val validSpans: List<CacheSpan>,
    val hasCorruptSpan: Boolean,
)

/**
 * Evaluates byte-range completeness and physical span integrity inside a Media3 [Cache]
 * for a given cache [key], supporting multi-span fragmented `.v3.exo` storage.
 */
internal fun inspectCacheEntry(
    cache: Cache,
    key: String,
    knownContentLength: Long?,
    requireDownloadCompleted: Boolean = false,
): SpanInspection {
    val rawSpans = runCatching { cache.getCachedSpans(key) }.getOrNull().orEmpty()
    val cachedSpans = rawSpans.filter { it.isCached && it.length > 0L }.sortedBy { it.position }

    var hasCorruptSpan = false
    val validSpans = ArrayList<CacheSpan>(cachedSpans.size)
    for (span in cachedSpans) {
        val file = span.file
        if (file != null && file.exists() && file.length() == span.length) {
            validSpans.add(span)
        } else {
            hasCorruptSpan = true
        }
    }

    val mergedCachedBytes = computeMergedByteCount(validSpans)
    val metadataLength = runCatching {
        ContentMetadata.getContentLength(cache.getContentMetadata(key))
    }.getOrDefault(-1L).takeIf { it > 0L }

    val resolvedLength = knownContentLength?.takeIf { it > 0L } ?: metadataLength ?: 0L

    if (validSpans.isEmpty()) {
        val classification =
            if (hasCorruptSpan) AudioClassification.INVALID else AudioClassification.MISSING
        return SpanInspection(
            classification = classification,
            contentLength = resolvedLength,
            cachedBytes = 0L,
            validSpans = emptyList(),
            hasCorruptSpan = hasCorruptSpan,
        )
    }

    if (resolvedLength <= 0L) {
        return SpanInspection(
            classification =
                if (hasCorruptSpan) AudioClassification.INVALID else AudioClassification.PARTIAL_STREAM_CACHE,
            contentLength = 0L,
            cachedBytes = mergedCachedBytes,
            validSpans = validSpans,
            hasCorruptSpan = hasCorruptSpan,
        )
    }

    var contiguousEnd = 0L
    for (span in validSpans) {
        if (span.position <= contiguousEnd) {
            contiguousEnd = maxOf(contiguousEnd, span.position + span.length)
        } else {
            break
        }
    }

    val cacheReportsFull = runCatching { cache.isCached(key, 0L, resolvedLength) }.getOrDefault(false)
    val isComplete = !hasCorruptSpan && contiguousEnd >= resolvedLength && cacheReportsFull

    val classification =
        when {
            isComplete && requireDownloadCompleted -> AudioClassification.COMPLETED_DOWNLOAD
            isComplete -> AudioClassification.COMPLETE_STREAM_CACHE
            hasCorruptSpan && mergedCachedBytes == 0L -> AudioClassification.INVALID
            mergedCachedBytes > 0L -> AudioClassification.PARTIAL_STREAM_CACHE
            else -> AudioClassification.MISSING
        }

    return SpanInspection(
        classification = classification,
        contentLength = resolvedLength,
        cachedBytes = mergedCachedBytes.coerceAtMost(resolvedLength),
        validSpans = validSpans,
        hasCorruptSpan = hasCorruptSpan,
    )
}

internal fun computeMergedByteCount(sortedSpans: List<CacheSpan>): Long {
    if (sortedSpans.isEmpty()) return 0L
    var total = 0L
    var curStart = sortedSpans[0].position
    var curEnd = curStart + sortedSpans[0].length
    for (i in 1 until sortedSpans.size) {
        val span = sortedSpans[i]
        val sStart = span.position
        val sEnd = sStart + span.length
        if (sStart <= curEnd) {
            curEnd = maxOf(curEnd, sEnd)
        } else {
            total += (curEnd - curStart)
            curStart = sStart
            curEnd = sEnd
        }
    }
    total += (curEnd - curStart)
    return total
}

/**
 * Inspects MetroList's streaming cache (`playerCache`) and classifies each retained song.
 */
@Singleton
class CacheIndexRepository @Inject constructor(
    @PlayerCache private val playerCache: Cache,
    private val database: MusicDatabase,
) {
    fun getCachedKeys(): Set<String> =
        runCatching { playerCache.keys.toSet() }.getOrDefault(emptySet())

    fun inspectSong(songId: String, song: Song? = null): SpanInspection {
        val knownLength = song?.format?.contentLength?.takeIf { it > 0L }
        return inspectCacheEntry(
            cache = playerCache,
            key = songId,
            knownContentLength = knownLength,
            requireDownloadCompleted = false,
        )
    }

    fun cacheSpaceBytes(): Long =
        runCatching { playerCache.cacheSpace }.getOrDefault(0L)

    fun loadSongMetadata(songId: String): Song? =
        runCatching { database.getSongByIdBlocking(songId) }.getOrNull()
}
