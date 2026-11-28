package com.metrolist.innertube.pages

import com.metrolist.innertube.models.Album
import com.metrolist.innertube.models.MusicShelfRenderer
import com.metrolist.innertube.models.SongItem
import com.metrolist.innertube.models.getItems
import com.metrolist.innertube.models.splitBySeparator
import com.metrolist.innertube.utils.parseTime

data class HistoryPage(
    val sections: List<HistorySection>?,
) {
    data class HistorySection(
        val title: String,
        val songs: List<SongItem>,
    )

    companion object {
        fun fromMusicShelfRenderer(renderer: MusicShelfRenderer): HistorySection? {
            val title = renderer.title?.runs?.firstOrNull()?.text ?: return null
            val songs =
                renderer.contents
                    ?.getItems()
                    ?.mapNotNull { item ->
                        val videoId = item.videoId ?: return@mapNotNull null
                        val songTitle =
                            item.flexColumns
                                .getOrNull(0)
                                ?.musicResponsiveListItemFlexColumnRenderer
                                ?.text
                                ?.runs
                                ?.firstOrNull()
                                ?.text ?: return@mapNotNull null
                        val secondaryRuns =
                            item.flexColumns
                                .getOrNull(1)
                                ?.musicResponsiveListItemFlexColumnRenderer
                                ?.text
                                ?.runs
                        val albumRun =
                            item.flexColumns
                                .getOrNull(2)
                                ?.musicResponsiveListItemFlexColumnRenderer
                                ?.text
                                ?.runs
                                ?.firstOrNull()
                                ?: secondaryRuns?.splitBySeparator()?.lastOrNull()?.firstOrNull {
                                    it.navigationEndpoint?.browseEndpoint?.isAlbumEndpoint == true
                                }
                        val duration =
                            item.fixedColumns
                                ?.firstOrNull()
                                ?.musicResponsiveListItemFlexColumnRenderer
                                ?.text
                                ?.runs
                                ?.firstOrNull()
                                ?.text
                                ?.parseTime()
                        val libraryTokens = PageHelper.extractLibraryTokensFromMenuItems(item.menu?.menuRenderer?.items)
                        val historyRemoveToken =
                            item.menu
                                ?.menuRenderer
                                ?.items
                                ?.find { menuItem ->
                                    menuItem.menuServiceItemRenderer?.icon?.iconType == "DELETE" ||
                                        menuItem.menuServiceItemRenderer
                                            ?.serviceEndpoint
                                            ?.feedbackEndpoint != null
                                }?.menuServiceItemRenderer
                                ?.serviceEndpoint
                                ?.feedbackEndpoint
                                ?.feedbackToken

                        SongItem(
                            id = videoId,
                            title = songTitle,
                            artists = PageHelper.extractArtists(secondaryRuns),
                            album =
                                albumRun?.navigationEndpoint?.browseEndpoint?.browseId?.let { browseId ->
                                    Album(name = albumRun.text, id = browseId)
                                },
                            duration = duration,
                            thumbnail = item.thumbnail?.getThumbnailUrl() ?: return@mapNotNull null,
                            explicit =
                                item.badges?.any {
                                    it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                                } == true,
                            endpoint =
                                item.overlay
                                    ?.musicItemThumbnailOverlayRenderer
                                    ?.content
                                    ?.musicPlayButtonRenderer
                                    ?.playNavigationEndpoint
                                    ?.watchEndpoint
                                    ?: item.navigationEndpoint?.watchEndpoint,
                            libraryAddToken = libraryTokens.addToken,
                            libraryRemoveToken = libraryTokens.removeToken,
                            historyRemoveToken = historyRemoveToken,
                            musicVideoType = item.musicVideoType,
                        )
                    }.orEmpty()
            return if (songs.isEmpty()) null else HistorySection(title = title, songs = songs)
        }
    }
}
