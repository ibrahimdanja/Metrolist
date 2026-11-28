package com.metrolist.innertube.models

import kotlinx.serialization.Serializable

@Serializable
data class Thumbnails(
    val thumbnails: List<Thumbnail> = emptyList(),
)

@Serializable
data class Thumbnail(
    val url: String,
    val width: Int? = null,
    val height: Int? = null,
)

@Serializable
data class ThumbnailRenderer(
    val musicThumbnailRenderer: MusicThumbnailRenderer? = null,
    val croppedSquareThumbnailRenderer: CroppedSquareThumbnailRenderer? = null,
) {
    fun getThumbnailUrl(): String? =
        musicThumbnailRenderer?.getThumbnailUrl()
            ?: croppedSquareThumbnailRenderer?.getThumbnailUrl()
}

@Serializable
data class MusicThumbnailRenderer(
    val thumbnail: Thumbnails,
) {
    val thumbnails: List<Thumbnail>
        get() = thumbnail.thumbnails

    fun getThumbnailUrl(): String? = thumbnail.thumbnails.lastOrNull()?.url
}

@Serializable
data class CroppedSquareThumbnailRenderer(
    val thumbnail: Thumbnails,
) {
    fun getThumbnailUrl(): String? = thumbnail.thumbnails.lastOrNull()?.url
}
