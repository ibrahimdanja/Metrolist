package com.metrolist.innertube.models.response

import com.metrolist.innertube.models.NavigationEndpoint
import com.metrolist.innertube.models.PlaylistPanelRenderer
import com.metrolist.innertube.models.Runs
import com.metrolist.innertube.models.Tabs
import com.metrolist.innertube.models.Thumbnails
import kotlinx.serialization.Serializable

@Serializable
data class NextResponse(
    val contents: Contents,
    val continuationContents: ContinuationContents? = null,
) {
    @Serializable
    data class Contents(
        val singleColumnMusicWatchNextResultsRenderer: SingleColumnMusicWatchNextResultsRenderer? = null,
        val twoColumnWatchNextResults: TwoColumnWatchNextResults? = null,
    ) {
        @Serializable
        data class SingleColumnMusicWatchNextResultsRenderer(
            val tabbedRenderer: TabbedRenderer? = null,
        ) {
            @Serializable
            data class TabbedRenderer(
                val watchNextTabbedResultsRenderer: WatchNextTabbedResultsRenderer? = null,
            ) {
                @Serializable
                data class WatchNextTabbedResultsRenderer(
                    val tabs: List<Tabs.Tab> = emptyList(),
                )
            }
        }

        @Serializable
        data class TwoColumnWatchNextResults(
            val results: Results? = null,
        ) {
            @Serializable
            data class Results(
                val results: InnerResults? = null,
            ) {
                @Serializable
                data class InnerResults(
                    val content: List<Content?>? = null,
                ) {
                    @Serializable
                    data class Content(
                        val videoPrimaryInfoRenderer: VideoPrimaryInfoRenderer? = null,
                        val videoSecondaryInfoRenderer: VideoSecondaryInfoRenderer? = null,
                    ) {
                        @Serializable
                        data class VideoPrimaryInfoRenderer(
                            val title: Runs? = null,
                            val dateText: Runs? = null,
                        )

                        @Serializable
                        data class VideoSecondaryInfoRenderer(
                            val owner: Owner? = null,
                            val attributedDescription: AttributedDescription? = null,
                        ) {
                            @Serializable
                            data class Owner(
                                val videoOwnerRenderer: VideoOwnerRenderer? = null,
                            ) {
                                @Serializable
                                data class VideoOwnerRenderer(
                                    val title: Runs? = null,
                                    val navigationEndpoint: NavigationEndpoint? = null,
                                    val thumbnail: Thumbnails? = null,
                                    val subscriberCountText: Runs? = null,
                                )
                            }

                            @Serializable
                            data class AttributedDescription(
                                val content: String? = null,
                            )
                        }
                    }
                }
            }
        }
    }

    @Serializable
    data class ContinuationContents(
        val playlistPanelContinuation: PlaylistPanelRenderer? = null,
    )
}
