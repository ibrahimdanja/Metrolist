/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.music.integration.cachemusic

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface CacheMusicEntryPoint {
    fun accessPermissionManager(): AccessPermissionManager

    fun audioAccessManager(): AudioAccessManager

    fun audioFileResolver(): AudioFileResolver

    fun readerLeaseManager(): ReaderLeaseManager

    fun cacheChangeNotifier(): CacheChangeNotifier
}
