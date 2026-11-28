package com.metrolist.innertube.pages

import com.metrolist.innertube.models.ArtistItem
import com.metrolist.innertube.models.BrowseEndpoint
import com.metrolist.innertube.models.Run
import com.metrolist.innertube.models.SectionListRenderer
import com.metrolist.innertube.models.YTItem
import com.metrolist.innertube.models.getItems

data class ArtistSection(
    val title: String,
    val items: List<YTItem>,
    val moreEndpoint: BrowseEndpoint?,
)

data class ArtistPage(
    val artist: ArtistItem,
    val sections: List<ArtistSection>,
    val description: String?,
    val subscriberCountText: String? = null,
    val monthlyListenerCount: String? = null,
    val descriptionRuns: List<Run>? = null,
    val isSubscribed: Boolean = false,
) {
    companion object {
        fun fromSectionListRendererContent(content: SectionListRenderer.Content): ArtistSection? {
            return when {
                content.musicShelfRenderer != null -> {
                    val shelf = content.musicShelfRenderer
                    val title = shelf.title?.runs?.firstOrNull()?.text ?: return null
                    val items =
                        shelf.contents
                            ?.getItems()
                            ?.mapNotNull(ArtistItemsPage::fromMusicResponsiveListItemRenderer)
                            ?: emptyList()
                    if (items.isEmpty()) return null
                    ArtistSection(
                        title = title,
                        items = items,
                        moreEndpoint =
                            shelf.moreContentButton?.buttonRenderer?.navigationEndpoint?.browseEndpoint
                                ?: shelf.bottomEndpoint?.browseEndpoint,
                    )
                }

                content.musicCarouselShelfRenderer != null -> {
                    val carousel = content.musicCarouselShelfRenderer
                    val title =
                        carousel.header
                            ?.musicCarouselShelfBasicHeaderRenderer
                            ?.title
                            ?.runs
                            ?.firstOrNull()
                            ?.text ?: return null
                    val items =
                        carousel.contents.mapNotNull { item ->
                            item.musicTwoRowItemRenderer?.let(ArtistItemsPage::fromMusicTwoRowItemRenderer)
                                ?: item.musicResponsiveListItemRenderer?.let(ArtistItemsPage::fromMusicResponsiveListItemRenderer)
                                ?: item.musicMultiRowListItemRenderer?.let { PodcastPage.fromMusicMultiRowListItemRenderer(it) }
                        }
                    if (items.isEmpty()) return null
                    ArtistSection(
                        title = title,
                        items = items,
                        moreEndpoint =
                            carousel.header
                                .musicCarouselShelfBasicHeaderRenderer
                                .moreContentButton
                                ?.buttonRenderer
                                ?.navigationEndpoint
                                ?.browseEndpoint,
                    )
                }

                else -> null
            }
        }
    }
}
