package com.metrolist.innertube.pages

import com.metrolist.innertube.models.BrowseEndpoint
import com.metrolist.innertube.models.MusicCarouselShelfRenderer
import com.metrolist.innertube.models.SectionListRenderer
import com.metrolist.innertube.models.YTItem

data class HomePage(
    val chips: List<Chip>?,
    val sections: List<Section>,
    val continuation: String? = null,
) {
    data class Chip(
        val title: String,
        val endpoint: BrowseEndpoint?,
        val deselectEndPoint: BrowseEndpoint?,
    ) {
        companion object {
            fun fromChipCloudChipRenderer(
                chip: SectionListRenderer.Header.ChipCloudRenderer.Chip,
            ): Chip? {
                val renderer = chip.chipCloudChipRenderer
                val title = renderer.text?.runs?.firstOrNull()?.text ?: return null
                return Chip(
                    title = title,
                    endpoint = renderer.navigationEndpoint?.browseEndpoint,
                    deselectEndPoint = null,
                )
            }
        }
    }

    data class Section(
        val title: String,
        val label: String?,
        val thumbnail: String?,
        val endpoint: BrowseEndpoint?,
        val items: List<YTItem>,
    ) {
        companion object {
            fun fromMusicCarouselShelfRenderer(renderer: MusicCarouselShelfRenderer): Section? {
                val header = renderer.header?.musicCarouselShelfBasicHeaderRenderer ?: return null
                val title = header.title.runs?.firstOrNull()?.text ?: return null
                val items =
                    renderer.contents.mapNotNull { content ->
                        content.musicTwoRowItemRenderer?.let { twoRow ->
                            RelatedPage.fromMusicTwoRowItemRenderer(twoRow)
                        } ?: content.musicResponsiveListItemRenderer?.let { listItem ->
                            RelatedPage.fromMusicResponsiveListItemRenderer(listItem)
                        } ?: content.musicMultiRowListItemRenderer?.let { multiRow ->
                            PodcastPage.fromMusicMultiRowListItemRenderer(multiRow)
                        }
                    }
                if (items.isEmpty()) return null
                return Section(
                    title = title,
                    label = header.strapline?.runs?.firstOrNull()?.text,
                    thumbnail = header.thumbnail?.getThumbnailUrl(),
                    endpoint = header.moreContentButton?.buttonRenderer?.navigationEndpoint?.browseEndpoint,
                    items = items,
                )
            }
        }
    }
}
