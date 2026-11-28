package com.metrolist.innertube.pages

import com.metrolist.innertube.models.Album
import com.metrolist.innertube.models.AlbumItem
import com.metrolist.innertube.models.Artist
import com.metrolist.innertube.models.ArtistItem
import com.metrolist.innertube.models.EpisodeItem
import com.metrolist.innertube.models.MusicResponsiveListItemRenderer
import com.metrolist.innertube.models.MusicTwoRowItemRenderer
import com.metrolist.innertube.models.PlaylistItem
import com.metrolist.innertube.models.PodcastItem
import com.metrolist.innertube.models.SongItem
import com.metrolist.innertube.models.YTItem
import com.metrolist.innertube.models.splitBySeparator
import com.metrolist.innertube.utils.parseTime

data class LibraryPage(
    val items: List<YTItem>,
    val continuation: String?,
    val isUploaded: Boolean = false,
) {
    companion object {
        fun fromMusicTwoRowItemRenderer(renderer: MusicTwoRowItemRenderer): YTItem? {
            val title = renderer.title.runs?.firstOrNull()?.text ?: return null
            val thumbnail = renderer.thumbnailRenderer.getThumbnailUrl()
            val explicit =
                renderer.subtitleBadges?.any {
                    it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                } == true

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
                        thumbnail = thumbnail ?: return null,
                        explicit = explicit,
                    )
                }

                renderer.isPlaylist -> {
                    val browseId = renderer.navigationEndpoint.browseEndpoint?.browseId ?: return null
                    val subtitleRuns = renderer.subtitle?.runs
                    val authorRun =
                        subtitleRuns?.firstOrNull {
                            it.navigationEndpoint?.browseEndpoint != null
                        } ?: subtitleRuns?.firstOrNull()
                    PlaylistItem(
                        id = browseId.removePrefix("VL"),
                        title = title,
                        author =
                            authorRun?.let {
                                Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId)
                            },
                        songCountText = subtitleRuns?.lastOrNull()?.text,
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
                        isEditable =
                            renderer.menu
                                ?.menuRenderer
                                ?.items
                                ?.any { it.menuNavigationItemRenderer?.icon?.iconType == "EDIT" } == true,
                    )
                }

                renderer.isPodcast -> {
                    val browseId = renderer.navigationEndpoint.browseEndpoint?.browseId ?: return null
                    PodcastItem(
                        id = browseId,
                        title = title,
                        author =
                            renderer.subtitle?.runs?.firstOrNull()?.let {
                                Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId)
                            },
                        episodeCountText = renderer.subtitle?.runs?.lastOrNull()?.text,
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
                    )
                }

                renderer.isArtist || renderer.isUserChannel -> {
                    val browseId = renderer.navigationEndpoint.browseEndpoint?.browseId ?: return null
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
                    val videoId = renderer.navigationEndpoint.watchEndpoint?.videoId ?: return null
                    SongItem(
                        id = videoId,
                        title = title,
                        artists = PageHelper.extractArtists(renderer.subtitle?.runs),
                        thumbnail = thumbnail ?: return null,
                        explicit = explicit,
                        endpoint = renderer.navigationEndpoint.watchEndpoint,
                        musicVideoType = renderer.musicVideoType,
                    )
                }

                else -> null
            }
        }

        fun fromMusicResponsiveListItemRenderer(
            renderer: MusicResponsiveListItemRenderer,
            isUploaded: Boolean = false,
        ): YTItem? {
            val title =
                renderer.flexColumns
                    .getOrNull(0)
                    ?.musicResponsiveListItemFlexColumnRenderer
                    ?.text
                    ?.runs
                    ?.firstOrNull()
                    ?.text ?: return null
            val thumbnail = renderer.thumbnail?.getThumbnailUrl()
            val secondaryRuns =
                renderer.flexColumns
                    .getOrNull(1)
                    ?.musicResponsiveListItemFlexColumnRenderer
                    ?.text
                    ?.runs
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
                            secondaryRuns?.firstOrNull()?.let {
                                Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId)
                            },
                        episodeCountText = secondaryRuns?.lastOrNull()?.text,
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
                    val podcastRun =
                        secondaryRuns?.firstOrNull {
                            it.navigationEndpoint?.browseEndpoint?.isPodcastEndpoint == true
                        }
                    EpisodeItem(
                        id = videoId,
                        title = title,
                        author = PodcastPage.extractPodcastByline(secondaryRuns).firstOrNull(),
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
                    AlbumItem(
                        browseId = browseId,
                        playlistId = playlistId,
                        title = title,
                        artists = PageHelper.extractArtists(secondaryRuns).takeIf { it.isNotEmpty() },
                        year = secondaryRuns?.lastOrNull()?.text?.toIntOrNull(),
                        thumbnail = thumbnail ?: return null,
                        explicit = explicit,
                    )
                }

                renderer.isPlaylist -> {
                    val browseId = renderer.navigationEndpoint?.browseEndpoint?.browseId ?: return null
                    PlaylistItem(
                        id = browseId.removePrefix("VL"),
                        title = title,
                        author =
                            secondaryRuns?.firstOrNull()?.let {
                                Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId)
                            },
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
                        isEditable =
                            renderer.menu
                                ?.menuRenderer
                                ?.items
                                ?.any { it.menuNavigationItemRenderer?.icon?.iconType == "EDIT" } == true,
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
                    val uploadEntityId =
                        if (isUploaded) {
                            renderer.menu
                                ?.menuRenderer
                                ?.items
                                ?.firstNotNullOfOrNull { item ->
                                    item.menuNavigationItemRenderer
                                        ?.navigationEndpoint
                                        ?.deletePrivatelyOwnedEntityCommand
                                        ?.entityId
                                        ?: item.menuNavigationItemRenderer
                                            ?.navigationEndpoint
                                            ?.confirmDialogEndpoint
                                            ?.content
                                            ?.confirmDialogRenderer
                                            ?.confirmButton
                                            ?.buttonRenderer
                                            ?.command
                                            ?.musicDeletePrivatelyOwnedEntityCommand
                                            ?.entityId
                                } ?: videoId
                        } else {
                            null
                        }
                    SongItem(
                        id = videoId,
                        title = title,
                        artists = PageHelper.extractArtists(secondaryRuns),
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
                        uploadEntityId = uploadEntityId,
                    )
                }

                else -> null
            }
        }
    }
}

data class LibraryContinuationPage(
    val items: List<YTItem>,
    val continuation: String?,
)
