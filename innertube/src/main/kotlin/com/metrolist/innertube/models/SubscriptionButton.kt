package com.metrolist.innertube.models

import kotlinx.serialization.Serializable

@Serializable
data class SubscriptionButton(
    val subscribeButtonRenderer: SubscribeButtonRenderer? = null,
) {
    @Serializable
    data class SubscribeButtonRenderer(
        val subscribed: Boolean = false,
        val channelId: String? = null,
        val subscriberCountWithSubscribeText: Runs? = null,
        val longSubscriberCountText: Runs? = null,
        val shortSubscriberCountText: Runs? = null,
    )
}
