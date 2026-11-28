package com.cachemusic.app.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.cachemusic.app.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import java.io.IOException

/**
 * Independent Media3 [MediaSessionService] for CacheMusic.
 *
 * Uses a single lightweight [ExoPlayer] instance configured strictly for offline local/content URIs,
 * hardware audio focus, headphone disconnect pausing, and low-RAM buffering limits.
 */
@AndroidEntryPoint
class CacheMusicService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var player: ExoPlayer? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val offlineDataSourceFactory = OfflineOnlyDataSourceFactory(DefaultDataSource.Factory(this))

        val loadControl =
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 5_000,
                    /* maxBufferMs = */ 15_000,
                    /* bufferForPlaybackMs = */ 500,
                    /* bufferForPlaybackAfterRebufferMs = */ 1_500,
                )
                .build()

        val audioAttributes =
            AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .setUsage(C.USAGE_MEDIA)
                .build()

        val exoPlayer =
            ExoPlayer.Builder(this)
                .setMediaSourceFactory(DefaultMediaSourceFactory(offlineDataSourceFactory))
                .setLoadControl(loadControl)
                .setAudioAttributes(audioAttributes, true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .build()

        val launchIntent =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        player = exoPlayer
        mediaSession =
            MediaSession.Builder(this, exoPlayer)
                .setSessionActivity(launchIntent)
                .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val currentPlayer = player
        if (currentPlayer == null || !currentPlayer.playWhenReady || currentPlayer.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        super.onDestroy()
    }

    /**
     * Enforces local-only audio reads (`content://` and `file://`) so CacheMusic never streams
     * remote network audio during playback.
     */
    @OptIn(UnstableApi::class)
    private class OfflineOnlyDataSourceFactory(
        private val delegate: DataSource.Factory,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = OfflineGuardDataSource(delegate.createDataSource())
    }

    @OptIn(UnstableApi::class)
    private class OfflineGuardDataSource(
        private val delegate: DataSource,
    ) : DataSource {
        override fun addTransferListener(transferListener: TransferListener) {
            delegate.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val scheme = dataSpec.uri.scheme?.lowercase()
            if (scheme != "content" && scheme != "file") {
                throw IOException("Offline-only playback rejected non-local scheme: $scheme")
            }
            return delegate.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            delegate.read(buffer, offset, length)

        override fun getUri(): Uri? = delegate.uri

        override fun close() {
            delegate.close()
        }
    }
}
