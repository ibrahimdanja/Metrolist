package com.cachemusic.app

import android.app.Application
import android.os.Build
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.allowHardware
import coil3.request.crossfade
import com.cachemusic.app.data.settings.CacheMusicSettingsRepository
import com.cachemusic.app.data.sync.SyncEngine
import com.cachemusic.app.data.sync.SyncWorker
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class CacheMusicApp :
    Application(),
    SingletonImageLoader.Factory {
    @Inject
    lateinit var syncEngine: SyncEngine

    @Inject
    lateinit var settingsRepository: CacheMusicSettingsRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var networkArtworkAllowed: Boolean = false

    override fun onCreate() {
        super.onCreate()
        SyncWorker.schedulePeriodic(this)
        appScope.launch {
            networkArtworkAllowed = settingsRepository.settings.first().artworkSyncEnabled
            syncEngine.startObservingProvider()
            syncEngine.syncNow(force = false)
            settingsRepository.settings.collect { settings ->
                networkArtworkAllowed = settings.artworkSyncEnabled
            }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(this)
            .crossfade(120)
            .allowHardware(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            .memoryCache {
                // Keep memory cache lean for 2 GB RAM devices.
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.08)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_thumbs"))
                    .maxSizeBytes(48L * 1024L * 1024L)
                    .build()
            }
            .networkCachePolicy(
                if (networkArtworkAllowed) CachePolicy.ENABLED else CachePolicy.DISABLED,
            )
            .build()
}
