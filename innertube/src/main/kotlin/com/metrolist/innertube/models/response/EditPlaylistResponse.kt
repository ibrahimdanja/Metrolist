package com.metrolist.innertube.models.response

import com.metrolist.innertube.models.MusicEditablePlaylistDetailHeaderRenderer
import kotlinx.serialization.Serializable

@Serializable
data class EditPlaylistResponse(
    val status: String? = null,
    val newHeader: NewHeader? = null,
) {
    @Serializable
    data class NewHeader(
        val musicEditablePlaylistDetailHeaderRenderer: MusicEditablePlaylistDetailHeaderRenderer? = null,
    )
}
