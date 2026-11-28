package com.metrolist.innertube.pages

import com.metrolist.innertube.models.Album
import com.metrolist.innertube.models.AlbumItem
import com.metrolist.innertube.models.Artist
import com.metrolist.innertube.models.ArtistItem
import com.metrolist.innertube.models.EpisodeItem
import com.metrolist.innertube.models.MusicResponsiveListItemRenderer
import com.metrolist.innertube.models.PlaylistItem
import com.metrolist.innertube.models.PodcastItem
import com.metrolist.innertube.models.SongItem
import com.metrolist.innertube.models.YTItem
import com.metrolist.innertube.models.splitBySeparator
import com.metrolist.innertube.utils.parseTime

data class SearchResult(
    val items: List<YTItem>,
    val continuation: String? = null,
)

object SearchPage {
    fun toYTItem(
        renderer: MusicResponsiveListItemRenderer?,
        defaultArtists: List<Artist>? = null,
    ): YTItem? {
        if (renderer == null) return null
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
        val thumbnail = renderer.thumbnail?.getThumbnailUrl()
        val explicit =
            renderer.badges?.any {
                it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
            } == true

        return when {
            renderer.isPodcast -> {
                val browseId = renderer.navigationEndpoint?.browseEndpoint?.browseId ?: return null
                PodcastItem(
                    id = browseId,
                    title = title,
                    author =
                        secondaryRuns
                            ?.splitBySeparator()
                            ?.lastOrNull()
                            ?.firstOrNull()
                            ?.let { Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId) },
                    thumbnail = thumbnail,
                    playEndpoint =
                        renderer.overlay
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
                )
            }

            renderer.isEpisode -> {
                val videoId = renderer.videoId ?: return null
                val libraryTokens = PageHelper.extractLibraryTokensFromMenuItems(renderer.menu?.menuRenderer?.items)
                val podcastRun =
                    secondaryRuns?.firstOrNull {
                        it.navigationEndpoint?.browseEndpoint?.isPodcastEndpoint == true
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
                EpisodeItem(
                    id = videoId,
                    title = title,
                    author =
                        podcastRun?.let {
                            Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId)
                        } ?: defaultArtists?.firstOrNull(),
                    podcast =
                        podcastRun?.navigationEndpoint?.browseEndpoint?.browseId?.let { id ->
                            Album(name = podcastRun.text, id = id)
                        },
                    duration = duration,
                    publishDateText = secondaryRuns?.splitBySeparator()?.firstOrNull()?.firstOrNull()?.text,
                    thumbnail = thumbnail ?: return null,
                    explicit = explicit,
                    endpoint =
                        renderer.overlay
                            ?.musicItemThumbnailOverlayRenderer
                            ?.content
                            ?.musicPlayButtonRenderer
                            ?.playNavigationEndpoint
                            ?.watchEndpoint
                            ?: renderer.navigationEndpoint?.watchEndpoint,
                    libraryAddToken = libraryTokens.addToken,
                    libraryRemoveToken = libraryTokens.removeToken,
                )
            }

            renderer.isAlbum -> {
                val browseId = renderer.navigationEndpoint?.browseEndpoint?.browseId ?: return null
                val playlistId =
                    renderer.overlay
                        ?.musicItemThumbnailOverlayRenderer
                        ?.content
                        ?.musicPlayButtonRenderer
                        ?.playNavigationEndpoint
                        ?.watchPlaylistEndpoint
                        ?.playlistId
                        ?: browseId
                val artists = PageHelper.extractArtists(secondaryRuns).ifEmpty { defaultArtists.orEmpty() }
                AlbumItem(
                    browseId = browseId,
                    playlistId = playlistId,
                    title = title,
                    artists = artists.takeIf { it.isNotEmpty() },
                    year = secondaryRuns?.lastOrNull()?.text?.toIntOrNull(),
                    thumbnail = thumbnail ?: return null,
                    explicit = explicit,
                )
            }

            renderer.isPlaylist -> {
                val browseId = renderer.navigationEndpoint?.browseEndpoint?.browseId ?: return null
                val groups = secondaryRuns?.splitBySeparator().orEmpty()
                val authorRun =
                    groups
                        .find { group -> group.any { it.navigationEndpoint?.browseEndpoint != null } }
                        ?.firstOrNull()
                        ?: groups.getOrNull(1)?.firstOrNull()
                PlaylistItem(
                    id = browseId.removePrefix("VL"),
                    title = title,
                    author =
                        authorRun?.let {
                            Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId)
                        } ?: defaultArtists?.firstOrNull(),
                    songCountText = secondaryRuns?.lastOrNull()?.text,
                    thumbnail = thumbnail,
                    playEndpoint =
                        renderer.overlay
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

            renderer.isArtist || renderer.isUserChannel -> {
                val browseId = renderer.navigationEndpoint?.browseEndpoint?.browseId ?: return null
                ArtistItem(
                    id = browseId,
                    title = title,
                    thumbnail = thumbnail,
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
                    isProfile = renderer.isUserChannel,
                )
            }

            renderer.isSong -> {
                val videoId = renderer.videoId ?: return null
                val libraryTokens = PageHelper.extractLibraryTokensFromMenuItems(renderer.menu?.menuRenderer?.items)
                val secondaryGroups = secondaryRuns?.splitBySeparator()
                val albumRun =
                    renderer.flexColumns
                        .getOrNull(2)
                        ?.musicResponsiveListItemFlexColumnRenderer
                        ?.text
                        ?.runs
                        ?.firstOrNull()
                        ?: secondaryGroups?.firstNotNullOfOrNull { group ->
                            group.firstOrNull { it.navigationEndpoint?.browseEndpoint?.isAlbumEndpoint == true }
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
                        ?: secondaryGroups
                            ?.lastOrNull()
                            ?.firstOrNull()
                            ?.text
                            ?.parseTime()
                val artists = PageHelper.extractArtists(secondaryRuns).ifEmpty { defaultArtists.orEmpty() }
                SongItem(
                    id = videoId,
                    title = title,
                    artists = artists,
                    album =
                        albumRun?.navigationEndpoint?.browseEndpoint?.browseId?.let { id ->
                            Album(name = albumRun.text, id = id)
                        },
                    duration = duration,
                    thumbnail = thumbnail ?: return null,
                    explicit = explicit,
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

            else -> null
        }
    }
}
