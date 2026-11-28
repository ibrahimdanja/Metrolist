package com.metrolist.innertube.models.response

import com.metrolist.innertube.models.PlaylistPanelVideoRenderer
import kotlinx.serialization.Serializable

@Serializable
data class GetQueueResponse(
    val queueDatas: List<QueueData> = emptyList(),
) {
    @Serializable
    data class QueueData(
        val content: Content,
    ) {
        @Serializable
        data class Content(
            val playlistPanelVideoRenderer: PlaylistPanelVideoRenderer? = null,
        )
    }
}
