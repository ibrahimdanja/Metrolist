package com.metrolist.innertube.pages

import com.metrolist.innertube.models.Album
import com.metrolist.innertube.models.AlbumItem
import com.metrolist.innertube.models.Artist
import com.metrolist.innertube.models.MusicResponsiveListItemRenderer
import com.metrolist.innertube.models.SongItem
import com.metrolist.innertube.models.oddElements
import com.metrolist.innertube.utils.parseTime

data class AlbumPage(
    val album: AlbumItem,
    val songs: List<SongItem>,
    val otherVersions: List<AlbumItem>,
) {
    companion object {
        fun getSong(
            renderer: MusicResponsiveListItemRenderer,
            album: AlbumItem? = null,
        ): SongItem? {
            val videoId = renderer.videoId ?: return null
            val title =
                renderer.flexColumns
                    .getOrNull(0)
                    ?.musicResponsiveListItemFlexColumnRenderer
                    ?.text
                    ?.runs
                    ?.firstOrNull()
                    ?.text ?: return null

            val artistRuns =
                renderer.flexColumns
                    .getOrNull(1)
                    ?.musicResponsiveListItemFlexColumnRenderer
                    ?.text
                    ?.runs
            val extractedArtists =
                PageHelper.extractArtists(artistRuns).ifEmpty {
                    artistRuns?.oddElements()?.mapNotNull { run ->
                        val text = run.text.trim()
                        if (text.isEmpty() || text.parseTime() != null) {
                            null
                        } else {
                            Artist(
                                name = run.text,
                                id = run.navigationEndpoint?.browseEndpoint?.browseId,
                            )
                        }
                    } ?: emptyList()
                }.ifEmpty {
                    album?.artists.orEmpty()
                }

            val duration =
                renderer.fixedColumns
                    ?.firstOrNull()
                    ?.musicResponsiveListItemFlexColumnRenderer
                    ?.text
                    ?.runs
                    ?.firstOrNull()
                    ?.text
                    ?.parseTime()

            val libraryTokens = PageHelper.extractLibraryTokensFromMenuItems(renderer.menu?.menuRenderer?.items)

            return SongItem(
                id = videoId,
                title = title,
                artists = extractedArtists,
                album = album?.let { Album(name = it.title, id = it.browseId) },
                duration = duration,
                thumbnail = renderer.thumbnail?.getThumbnailUrl() ?: album?.thumbnail ?: "",
                explicit =
                    renderer.badges?.any {
                        it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                    } == true,
                endpoint =
                    renderer.overlay
                        ?.musicItemThumbnailOverlayRenderer
                        ?.content
                        ?.musicPlayButtonRenderer
                        ?.playNavigationEndpoint
                        ?.watchEndpoint
                        ?: renderer.navigationEndpoint?.watchEndpoint,
                setVideoId = renderer.playlistSetVideoId,
                libraryAddToken = libraryTokens.addToken,
                libraryRemoveToken = libraryTokens.removeToken,
                musicVideoType = renderer.musicVideoType,
            )
        }
    }
}
