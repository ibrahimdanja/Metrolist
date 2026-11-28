package com.metrolist.innertube.pages

import com.metrolist.innertube.models.BrowseEndpoint
import com.metrolist.innertube.models.MusicNavigationButtonRenderer
import com.metrolist.innertube.models.SectionListRenderer

data class MoodAndGenres(
    val title: String,
    val items: List<Item>,
) {
    data class Item(
        val title: String,
        val stripeColor: Long,
        val endpoint: BrowseEndpoint,
    )

    companion object {
        fun fromSectionListRendererContent(content: SectionListRenderer.Content): MoodAndGenres? {
            val grid = content.gridRenderer ?: return null
            val title = grid.header?.gridHeaderRenderer?.title?.runs?.firstOrNull()?.text ?: return null
            val items =
                grid.items
                    .mapNotNull { it.musicNavigationButtonRenderer }
                    .mapNotNull(::fromMusicNavigationButtonRenderer)
            if (items.isEmpty()) return null
            return MoodAndGenres(title = title, items = items)
        }

        fun fromMusicNavigationButtonRenderer(renderer: MusicNavigationButtonRenderer): Item? {
            val title = renderer.buttonText.runs?.firstOrNull()?.text ?: return null
            val endpoint = renderer.clickCommand.browseEndpoint ?: return null
            return Item(
                title = title,
                stripeColor = renderer.solid?.leftStripeColor ?: 0L,
                endpoint = endpoint,
            )
        }
    }
}
