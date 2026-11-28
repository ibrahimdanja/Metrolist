package com.metrolist.innertube.pages

import com.metrolist.innertube.models.Album
import com.metrolist.innertube.models.BrowseEndpoint
import com.metrolist.innertube.models.PlaylistPanelVideoRenderer
import com.metrolist.innertube.models.SongItem
import com.metrolist.innertube.models.WatchEndpoint
import com.metrolist.innertube.models.splitBySeparator
import com.metrolist.innertube.utils.parseTime

data class NextResult(
    val title: String? = null,
    val items: List<SongItem>,
    val currentIndex: Int? = null,
    val lyricsEndpoint: BrowseEndpoint? = null,
    val relatedEndpoint: BrowseEndpoint? = null,
    val continuation: String? = null,
    val endpoint: WatchEndpoint,
)

object NextPage {
    fun fromPlaylistPanelVideoRenderer(renderer: PlaylistPanelVideoRenderer): SongItem? {
        val videoId = renderer.videoId ?: return null
        val title = renderer.title?.runs?.firstOrNull()?.text ?: return null
        val bylineRuns = renderer.longBylineText?.runs ?: renderer.shortBylineText?.runs
        val bylineGroups = bylineRuns?.splitBySeparator()
        val albumRun =
            bylineGroups
                ?.getOrNull(1)
                ?.firstOrNull { it.navigationEndpoint?.browseEndpoint?.isAlbumEndpoint == true }
                ?: bylineRuns?.firstOrNull { it.navigationEndpoint?.browseEndpoint?.isAlbumEndpoint == true }
        val libraryTokens = PageHelper.extractLibraryTokensFromMenuItems(renderer.menu?.menuRenderer?.items)
        val isEpisode =
            bylineRuns?.any {
                it.navigationEndpoint?.browseEndpoint?.isPodcastEndpoint == true
            } == true

        return SongItem(
            id = videoId,
            title = title,
            artists = PageHelper.extractArtists(bylineRuns),
            album =
                albumRun?.navigationEndpoint?.browseEndpoint?.browseId?.let { id ->
                    Album(name = albumRun.text, id = id)
                },
            duration = renderer.lengthText?.runs?.firstOrNull()?.text?.parseTime(),
            thumbnail = renderer.thumbnail.thumbnails.lastOrNull()?.url ?: return null,
            explicit =
                renderer.badges?.any {
                    it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                } == true,
            endpoint = renderer.navigationEndpoint.watchEndpoint ?: WatchEndpoint(videoId = videoId),
            setVideoId = renderer.playlistSetVideoId,
            libraryAddToken = libraryTokens.addToken,
            libraryRemoveToken = libraryTokens.removeToken,
            musicVideoType = renderer.navigationEndpoint.musicVideoType,
            isEpisode = isEpisode,
        )
    }
}
