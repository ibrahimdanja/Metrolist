/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.integration.cachemusic

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tracks active cross-process read leases on MetroList cache entries so active playback
 * or transfer sessions in CacheMusic are protected against LRU eviction or deletion.
 */
@Singleton
class ReaderLeaseManager @Inject constructor() {
    data class Lease(
        val leaseId: String,
        val songId: String,
        val sourceKind: AudioSourceKind,
        val acquiredAtMs: Long,
        val expiresAtMs: Long,
    )

    private val lock = Any()
    private val leasesById = ConcurrentHashMap<String, Lease>()
    private val pendingReleaseActions = ConcurrentHashMap<String, MutableList<() -> Unit>>()

    @Volatile
    var timeProviderMs: () -> Long = System::currentTimeMillis

    fun acquire(
        songId: String,
        sourceKind: AudioSourceKind,
        ttlMs: Long = DEFAULT_LEASE_TTL_MS,
    ): Lease {
        val now = timeProviderMs()
        val lease =
            Lease(
                leaseId = UUID.randomUUID().toString(),
                songId = songId,
                sourceKind = sourceKind,
                acquiredAtMs = now,
                expiresAtMs = now + ttlMs.coerceAtLeast(MIN_LEASE_TTL_MS),
            )
        synchronized(lock) {
            pruneExpiredLocked(now)
            leasesById[lease.leaseId] = lease
        }
        return lease
    }

    fun renew(leaseId: String, ttlMs: Long = DEFAULT_LEASE_TTL_MS): Lease? {
        val now = timeProviderMs()
        synchronized(lock) {
            pruneExpiredLocked(now)
            val existing = leasesById[leaseId] ?: return null
            val renewed = existing.copy(expiresAtMs = now + ttlMs.coerceAtLeast(MIN_LEASE_TTL_MS))
            leasesById[leaseId] = renewed
            return renewed
        }
    }

    fun release(leaseId: String): Boolean {
        val actionsToRun = mutableListOf<() -> Unit>()
        val removed: Lease?
        synchronized(lock) {
            removed = leasesById.remove(leaseId)
            if (removed != null && !hasActiveLeaseLocked(removed.songId, null, timeProviderMs())) {
                pendingReleaseActions.remove(removed.songId)?.let(actionsToRun::addAll)
            }
        }
        actionsToRun.forEach { action -> runCatching(action) }
        return removed != null
    }

    fun isLeased(songId: String, sourceKind: AudioSourceKind? = null): Boolean {
        val now = timeProviderMs()
        synchronized(lock) {
            pruneExpiredLocked(now)
            return hasActiveLeaseLocked(songId, sourceKind, now)
        }
    }

    fun activeLeaseCount(): Int {
        val now = timeProviderMs()
        synchronized(lock) {
            pruneExpiredLocked(now)
            return leasesById.size
        }
    }

    fun activeLeasesForSong(songId: String): List<Lease> {
        val now = timeProviderMs()
        synchronized(lock) {
            pruneExpiredLocked(now)
            return leasesById.values.filter { it.songId == songId }
        }
    }

    /**
     * Runs [action] immediately if [songId] has no active lease for [sourceKind], or queues
     * it to run once the last active lease for [songId] is released or expires.
     */
    fun runOrDeferIfLeased(
        songId: String,
        sourceKind: AudioSourceKind? = null,
        action: () -> Unit,
    ): Boolean {
        val now = timeProviderMs()
        synchronized(lock) {
            pruneExpiredLocked(now)
            if (hasActiveLeaseLocked(songId, sourceKind, now)) {
                pendingReleaseActions.getOrPut(songId) { mutableListOf() }.add(action)
                return false
            }
        }
        action()
        return true
    }

    fun pruneExpired(): List<Lease> {
        val now = timeProviderMs()
        val expired = mutableListOf<Lease>()
        val actionsToRun = mutableListOf<() -> Unit>()
        synchronized(lock) {
            val iterator = leasesById.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.value.expiresAtMs <= now) {
                    expired.add(entry.value)
                    iterator.remove()
                }
            }
            expired.map { it.songId }.distinct().forEach { songId ->
                if (!hasActiveLeaseLocked(songId, null, now)) {
                    pendingReleaseActions.remove(songId)?.let(actionsToRun::addAll)
                }
            }
        }
        actionsToRun.forEach { action -> runCatching(action) }
        return expired
    }

    private fun hasActiveLeaseLocked(
        songId: String,
        sourceKind: AudioSourceKind?,
        now: Long,
    ): Boolean =
        leasesById.values.any { lease ->
            lease.songId == songId &&
                lease.expiresAtMs > now &&
                (sourceKind == null || lease.sourceKind == sourceKind)
        }

    private fun pruneExpiredLocked(now: Long) {
        val expiredSongs = mutableSetOf<String>()
        val iterator = leasesById.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.value.expiresAtMs <= now) {
                expiredSongs.add(entry.value.songId)
                iterator.remove()
            }
        }
        expiredSongs.forEach { songId ->
            if (!hasActiveLeaseLocked(songId, null, now)) {
                pendingReleaseActions.remove(songId)
            }
        }
    }

    companion object {
        const val DEFAULT_LEASE_TTL_MS = 10 * 60 * 1000L
        const val MIN_LEASE_TTL_MS = 1_000L
    }
}
