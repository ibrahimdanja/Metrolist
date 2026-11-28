/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.integration.cachemusic

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Publishes lightweight Android ContentObserver notifications and increments an atomic
 * revision whenever MetroList downloads or streaming-cache entries change.
 */
@Singleton
class CacheChangeNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val revisionCounter = AtomicLong(1L)

    @Volatile
    var lastUpdatedMs: Long = System.currentTimeMillis()
        private set

    fun currentRevision(): Long = revisionCounter.get()

    fun notifyTrackChanged(songId: String? = null) {
        revisionCounter.incrementAndGet()
        lastUpdatedMs = System.currentTimeMillis()
        val authority = CacheMusicContract.authorityForPackage(context.packageName)
        val resolver = context.contentResolver
        runCatching {
            resolver.notifyChange(CacheMusicContract.tracksUri(authority), null)
            resolver.notifyChange(CacheMusicContract.storageUri(authority), null)
            if (!songId.isNullOrBlank()) {
                resolver.notifyChange(CacheMusicContract.trackUri(authority, songId), null)
            }
        }
    }
}
