package com.metrolist.innertube.pages

import com.metrolist.innertube.models.Album
import com.metrolist.innertube.models.AlbumItem
import com.metrolist.innertube.models.Artist
import com.metrolist.innertube.models.MusicResponsiveListItemRenderer
import com.metrolist.innertube.models.MusicTwoRowItemRenderer
import com.metrolist.innertube.models.PlaylistItem
import com.metrolist.innertube.models.SongItem
import com.metrolist.innertube.models.YTItem
import com.metrolist.innertube.models.oddElements
import com.metrolist.innertube.models.splitBySeparator
import com.metrolist.innertube.utils.parseTime

data class ArtistItemsPage(
    val title: String,
    val items: List<YTItem>,
    val continuation: String?,
) {
    companion object {
        fun fromMusicResponsiveListItemRenderer(renderer: MusicResponsiveListItemRenderer): YTItem? {
            if (renderer.isSong) {
                val videoId = renderer.videoId ?: return null
                val title =
                    renderer.flexColumns
                        .getOrNull(0)
                        ?.musicResponsiveListItemFlexColumnRenderer
                        ?.text
                        ?.runs
                        ?.firstOrNull()
                        ?.text ?: return null
                val secondaryRuns =
                    renderer.flexColumns
                        .getOrNull(1)
                        ?.musicResponsiveListItemFlexColumnRenderer
                        ?.text
                        ?.runs
                val albumRun =
                    renderer.flexColumns
                        .getOrNull(2)
                        ?.musicResponsiveListItemFlexColumnRenderer
                        ?.text
                        ?.runs
                        ?.firstOrNull()
                        ?: secondaryRuns?.splitBySeparator()?.lastOrNull()?.firstOrNull {
                            it.navigationEndpoint?.browseEndpoint?.isAlbumEndpoint == true
                        }
                val album =
                    albumRun?.let { run ->
                        run.navigationEndpoint?.browseEndpoint?.browseId?.let { browseId ->
                            Album(name = run.text, id = browseId)
                        }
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
                        ?: secondaryRuns?.lastOrNull()?.text?.parseTime()
                val libraryTokens = PageHelper.extractLibraryTokensFromMenuItems(renderer.menu?.menuRenderer?.items)
                return SongItem(
                    id = videoId,
                    title = title,
                    artists = PageHelper.extractArtists(secondaryRuns),
                    album = album,
                    duration = duration,
                    thumbnail = renderer.thumbnail?.getThumbnailUrl() ?: return null,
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
            return RelatedPage.fromMusicResponsiveListItemRenderer(renderer)
        }

        fun fromMusicTwoRowItemRenderer(renderer: MusicTwoRowItemRenderer): YTItem? {
            val title = renderer.title.runs?.firstOrNull()?.text ?: return null
            val thumbnail = renderer.thumbnailRenderer.getThumbnailUrl() ?: return null
            return when {
                renderer.isAlbum -> {
                    val browseId = renderer.navigationEndpoint.browseEndpoint?.browseId ?: return null
                    val playlistId =
                        renderer.thumbnailOverlay
                            ?.musicItemThumbnailOverlayRenderer
                            ?.content
                            ?.musicPlayButtonRenderer
                            ?.playNavigationEndpoint
                            ?.watchPlaylistEndpoint
                            ?.playlistId
                            ?: browseId
                    AlbumItem(
                        browseId = browseId,
                        playlistId = playlistId,
                        title = title,
                        artists = PageHelper.extractArtists(renderer.subtitle?.runs).takeIf { it.isNotEmpty() },
                        year = renderer.subtitle?.runs?.lastOrNull()?.text?.toIntOrNull(),
                        thumbnail = thumbnail,
                        explicit =
                            renderer.subtitleBadges?.any {
                                it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                            } == true,
                    )
                }

                renderer.isPlaylist -> {
                    val browseId = renderer.navigationEndpoint.browseEndpoint?.browseId ?: return null
                    PlaylistItem(
                        id = browseId.removePrefix("VL"),
                        title = title,
                        author =
                            renderer.subtitle?.runs?.firstOrNull()?.let {
                                Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId)
                            },
                        songCountText = renderer.subtitle?.runs?.lastOrNull()?.text,
                        thumbnail = thumbnail,
                        playEndpoint =
                            renderer.thumbnailOverlay
                                ?.musicItemThumbnailOverlayRenderer
                                ?.content
                                ?.musicPlayButtonRenderer
                                ?.playNavigationEndpoint
                                ?.watchPlaylistEndpoint,
                        shuffleEndpoint =
                            renderer.menu
                                ?.menuRenderer
                                ?.items
                                ?.find { it.menuNavigationItemRenderer?.icon?.iconType == "MUSIC_SHUFFLE" }
                                ?.menuNavigationItemRenderer
                                ?.navigationEndpoint
                                ?.watchPlaylistEndpoint,
                        radioEndpoint =
                            renderer.menu
                                ?.menuRenderer
                                ?.items
                                ?.find { it.menuNavigationItemRenderer?.icon?.iconType == "MIX" }
                                ?.menuNavigationItemRenderer
                                ?.navigationEndpoint
                                ?.watchPlaylistEndpoint,
                    )
                }

                renderer.isSong -> {
                    val videoId = renderer.navigationEndpoint.watchEndpoint?.videoId ?: return null
                    SongItem(
                        id = videoId,
                        title = title,
                        artists = PageHelper.extractArtists(renderer.subtitle?.runs),
                        thumbnail = thumbnail,
                        explicit =
                            renderer.subtitleBadges?.any {
                                it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                            } == true,
                        endpoint = renderer.navigationEndpoint.watchEndpoint,
                        musicVideoType = renderer.musicVideoType,
                    )
                }

                else -> RelatedPage.fromMusicTwoRowItemRenderer(renderer)
            }
        }
    }
}

data class ArtistItemsContinuationPage(
    val items: List<YTItem>,
    val continuation: String?,
)
