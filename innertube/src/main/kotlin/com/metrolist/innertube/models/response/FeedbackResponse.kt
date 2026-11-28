package com.metrolist.innertube.models.response

import kotlinx.serialization.Serializable

@Serializable
data class FeedbackResponse(
    val feedbackResponses: List<FeedbackResponseItem> = emptyList(),
) {
    @Serializable
    data class FeedbackResponseItem(
        val isProcessed: Boolean = false,
    )
}
