package com.metrolist.innertube.models.response

import com.metrolist.innertube.models.MusicResponsiveListItemRenderer
import com.metrolist.innertube.models.NavigationEndpoint
import com.metrolist.innertube.models.Runs
import kotlinx.serialization.Serializable

@Serializable
data class GetSearchSuggestionsResponse(
    val contents: List<Content>? = null,
) {
    @Serializable
    data class Content(
        val searchSuggestionsSectionRenderer: SearchSuggestionsSectionRenderer? = null,
    ) {
        @Serializable
        data class SearchSuggestionsSectionRenderer(
            val contents: List<Item>? = null,
        ) {
            @Serializable
            data class Item(
                val searchSuggestionRenderer: SearchSuggestionRenderer? = null,
                val musicResponsiveListItemRenderer: MusicResponsiveListItemRenderer? = null,
            ) {
                @Serializable
                data class SearchSuggestionRenderer(
                    val suggestion: Runs? = null,
                    val navigationEndpoint: NavigationEndpoint? = null,
                )
            }
        }
    }
}
