package com.metrolist.innertube.models.response

import com.metrolist.innertube.models.Thumbnails
import kotlinx.serialization.Serializable

@Serializable
data class PlayerResponse(
    val playabilityStatus: PlayabilityStatus? = null,
    val playerConfig: PlayerConfig? = null,
    val streamingData: StreamingData? = null,
    val videoDetails: VideoDetails? = null,
    val playbackTracking: PlaybackTracking? = null,
) {
    @Serializable
    data class PlayabilityStatus(
        val status: String,
        val reason: String? = null,
    )

    @Serializable
    data class PlayerConfig(
        val audioConfig: AudioConfig? = null,
    ) {
        @Serializable
        data class AudioConfig(
            val loudnessDb: Double? = null,
            val perceptualLoudnessDb: Double? = null,
        )
    }

    @Serializable
    data class StreamingData(
        val expiresInSeconds: Int = 0,
        val formats: List<Format>? = null,
        val adaptiveFormats: List<Format> = emptyList(),
    ) {
        @Serializable
        data class Format(
            val itag: Int,
            val url: String? = null,
            val mimeType: String,
            val bitrate: Int,
            val width: Int? = null,
            val height: Int? = null,
            val contentLength: Long? = null,
            val quality: String = "",
            val fps: Int? = null,
            val qualityLabel: String? = null,
            val averageBitrate: Int? = null,
            val audioQuality: String? = null,
            val approxDurationMs: String? = null,
            val audioSampleRate: Int? = null,
            val audioChannels: Int? = null,
            val loudnessDb: Double? = null,
            val lastModified: String? = null,
            val signatureCipher: String? = null,
            val cipher: String? = null,
            val audioTrack: AudioTrack? = null,
        ) {
            val isAudio: Boolean
                get() = width == null

            val isOriginal: Boolean
                get() = audioTrack?.isAutoDubbed != true

            @Serializable
            data class AudioTrack(
                val displayName: String? = null,
                val id: String? = null,
                val audioIsDefault: Boolean? = null,
                val isAutoDubbed: Boolean? = null,
            )
        }
    }

    @Serializable
    data class VideoDetails(
        val videoId: String,
        val title: String? = null,
        val author: String? = null,
        val channelId: String = "",
        val lengthSeconds: String = "",
        val musicVideoType: String? = null,
        val viewCount: String? = null,
        val thumbnail: Thumbnails? = null,
    )

    @Serializable
    data class PlaybackTracking(
        val videostatsPlaybackUrl: VideostatsPlaybackUrl? = null,
        val videostatsWatchtimeUrl: VideostatsWatchtimeUrl? = null,
        val atrUrl: AtrUrl? = null,
    ) {
        @Serializable
        data class VideostatsPlaybackUrl(
            val baseUrl: String,
        )

        @Serializable
        data class VideostatsWatchtimeUrl(
            val baseUrl: String,
        )

        @Serializable
        data class AtrUrl(
            val baseUrl: String,
        )
    }
}
