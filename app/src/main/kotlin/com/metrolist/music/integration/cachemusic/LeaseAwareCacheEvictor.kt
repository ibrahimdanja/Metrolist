/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.integration.cachemusic

import androidx.media3.common.C
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import java.util.TreeSet

/**
 * LRU [CacheEvictor] that enforces [maxBytes] while skipping keys with active read leases
 * in [readerLeaseManager], preventing MetroList from evicting a cached track while CacheMusic
 * is actively reading or playing it.
 */
class LeaseAwareCacheEvictor(
    private val maxBytes: Long,
    private val readerLeaseManager: ReaderLeaseManager,
) : CacheEvictor {
    private val leastRecentlyUsed = TreeSet(::compareSpans)
    private var currentSize: Long = 0L

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() {
        // No-op; spans are registered via onSpanAdded during SimpleCache initialization.
    }

    override fun onStartFile(
        cache: Cache,
        key: String,
        position: Long,
        length: Long,
    ) {
        if (length != C.LENGTH_UNSET.toLong()) {
            evictCache(cache, length)
        }
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        leastRecentlyUsed.add(span)
        currentSize += span.length
        evictCache(cache, 0L)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        if (leastRecentlyUsed.remove(span)) {
            currentSize = (currentSize - span.length).coerceAtLeast(0L)
        }
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    private fun evictCache(cache: Cache, requiredSpace: Long) {
        if (maxBytes <= 0L) return
        if (currentSize + requiredSpace <= maxBytes) return

        // Snapshot candidates in LRU order so skipping leased spans never loops endlessly.
        val candidates = leastRecentlyUsed.toList()
        for (candidate in candidates) {
            if (currentSize + requiredSpace <= maxBytes) break
            if (readerLeaseManager.isLeased(candidate.key, AudioSourceKind.PLAYER_CACHE)) {
                continue
            }
            cache.removeSpan(candidate)
        }
    }

    private companion object {
        fun compareSpans(lhs: CacheSpan, rhs: CacheSpan): Int {
            val timestampDelta = lhs.lastTouchTimestamp - rhs.lastTouchTimestamp
            if (timestampDelta == 0L) {
                return lhs.compareTo(rhs)
            }
            return if (timestampDelta < 0L) -1 else 1
        }
    }
}
