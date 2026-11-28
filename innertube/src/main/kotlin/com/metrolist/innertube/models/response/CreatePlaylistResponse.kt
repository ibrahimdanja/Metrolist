package com.metrolist.innertube.models.response

import kotlinx.serialization.Serializable

@Serializable
data class CreatePlaylistResponse(
    val status: String? = null,
    val playlistId: String,
)
