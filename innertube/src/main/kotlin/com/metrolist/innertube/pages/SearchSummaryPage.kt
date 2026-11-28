package com.metrolist.innertube.pages

import com.metrolist.innertube.models.Album
import com.metrolist.innertube.models.AlbumItem
import com.metrolist.innertube.models.Artist
import com.metrolist.innertube.models.ArtistItem
import com.metrolist.innertube.models.EpisodeItem
import com.metrolist.innertube.models.MusicCardShelfRenderer
import com.metrolist.innertube.models.PlaylistItem
import com.metrolist.innertube.models.PodcastItem
import com.metrolist.innertube.models.SongItem
import com.metrolist.innertube.models.YTItem
import com.metrolist.innertube.models.filterExplicit
import com.metrolist.innertube.models.filterVideoSongs
import com.metrolist.innertube.models.filterYoutubeShorts
import com.metrolist.innertube.models.splitBySeparator
import com.metrolist.innertube.utils.parseTime

data class SearchSummary(
    val title: String,
    val items: List<YTItem>,
)

data class SearchSummaryPage(
    val summaries: List<SearchSummary>,
) {
    fun filterExplicit(enabled: Boolean): SearchSummaryPage =
        if (enabled) {
            copy(
                summaries =
                    summaries.mapNotNull { summary ->
                        val filtered = summary.items.filterExplicit(true)
                        if (filtered.isEmpty()) null else summary.copy(items = filtered)
                    },
            )
        } else {
            this
        }

    fun filterVideoSongs(disableVideos: Boolean): SearchSummaryPage =
        if (disableVideos) {
            copy(
                summaries =
                    summaries.mapNotNull { summary ->
                        val filtered = summary.items.filterVideoSongs(true)
                        if (filtered.isEmpty()) null else summary.copy(items = filtered)
                    },
            )
        } else {
            this
        }

    fun filterYoutubeShorts(enabled: Boolean): SearchSummaryPage =
        if (enabled) {
            copy(
                summaries =
                    summaries.mapNotNull { summary ->
                        val filtered = summary.items.filterYoutubeShorts(true)
                        if (filtered.isEmpty()) null else summary.copy(items = filtered)
                    },
            )
        } else {
            this
        }

    companion object {
        fun fromMusicCardShelfRenderer(renderer: MusicCardShelfRenderer): YTItem? {
            val title = renderer.title.runs?.firstOrNull()?.text ?: return null
            val subtitleRuns = renderer.subtitle.runs
            val subtitleGroups = subtitleRuns?.splitBySeparator()
            val thumbnail = renderer.thumbnail.getThumbnailUrl() ?: return null
            val explicit =
                renderer.subtitleBadges?.any {
                    it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
                } == true
            val onTap = renderer.onTap
            val browseEndpoint = onTap.browseEndpoint
            val watchEndpoint = onTap.watchEndpoint

            return when {
                watchEndpoint?.videoId != null -> {
                    val isEpisode =
                        subtitleGroups?.firstOrNull()?.firstOrNull()?.text.equals("Episode", ignoreCase = true) ||
                            subtitleRuns?.any { it.navigationEndpoint?.browseEndpoint?.isPodcastEndpoint == true } == true
                    val duration = subtitleGroups?.lastOrNull()?.firstOrNull()?.text?.parseTime()
                    val albumRun =
                        subtitleRuns?.firstOrNull {
                            it.navigationEndpoint?.browseEndpoint?.isAlbumEndpoint == true
                        }
                    if (isEpisode) {
                        val podcastRun =
                            subtitleRuns?.firstOrNull {
                                it.navigationEndpoint?.browseEndpoint?.isPodcastEndpoint == true
                            }
                        EpisodeItem(
                            id = watchEndpoint.videoId,
                            title = title,
                            author =
                                podcastRun?.let {
                                    Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId)
                                },
                            podcast =
                                podcastRun?.navigationEndpoint?.browseEndpoint?.browseId?.let { id ->
                                    Album(name = podcastRun.text, id = id)
                                },
                            duration = duration,
                            thumbnail = thumbnail,
                            explicit = explicit,
                            endpoint = watchEndpoint,
                        )
                    } else {
                        SongItem(
                            id = watchEndpoint.videoId,
                            title = title,
                            artists = PageHelper.extractArtists(subtitleRuns),
                            album =
                                albumRun?.navigationEndpoint?.browseEndpoint?.browseId?.let { id ->
                                    Album(name = albumRun.text, id = id)
                                },
                            duration = duration,
                            thumbnail = thumbnail,
                            explicit = explicit,
                            endpoint = watchEndpoint,
                            musicVideoType = onTap.musicVideoType,
                        )
                    }
                }

                browseEndpoint?.isArtistEndpoint == true -> {
                    ArtistItem(
                        id = browseEndpoint.browseId,
                        title = title,
                        thumbnail = thumbnail,
                        shuffleEndpoint =
                            renderer.buttons
                                .find { it.buttonRenderer.icon?.iconType == "MUSIC_SHUFFLE" }
                                ?.buttonRenderer
                                ?.navigationEndpoint
                                ?.watchPlaylistEndpoint
                                ?: renderer.buttons
                                    .find { it.buttonRenderer.icon?.iconType == "PLAY_ARROW" }
                                    ?.buttonRenderer
                                    ?.navigationEndpoint
                                    ?.watchPlaylistEndpoint,
                        radioEndpoint =
                            renderer.buttons
                                .find { it.buttonRenderer.icon?.iconType == "MIX" }
                                ?.buttonRenderer
                                ?.navigationEndpoint
                                ?.watchPlaylistEndpoint,
                    )
                }

                browseEndpoint?.isAlbumEndpoint == true -> {
                    AlbumItem(
                        browseId = browseEndpoint.browseId,
                        playlistId =
                            renderer.buttons
                                .firstOrNull()
                                ?.buttonRenderer
                                ?.navigationEndpoint
                                ?.watchPlaylistEndpoint
                                ?.playlistId
                                ?: browseEndpoint.browseId,
                        title = title,
                        artists = PageHelper.extractArtists(subtitleRuns).takeIf { it.isNotEmpty() },
                        year = subtitleRuns?.lastOrNull()?.text?.toIntOrNull(),
                        thumbnail = thumbnail,
                        explicit = explicit,
                    )
                }

                browseEndpoint?.isPodcastEndpoint == true -> {
                    PodcastItem(
                        id = browseEndpoint.browseId,
                        title = title,
                        author =
                            subtitleRuns?.lastOrNull()?.let {
                                Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId)
                            },
                        thumbnail = thumbnail,
                        playEndpoint =
                            renderer.buttons
                                .firstOrNull()
                                ?.buttonRenderer
                                ?.navigationEndpoint
                                ?.watchPlaylistEndpoint,
                    )
                }

                browseEndpoint?.isPlaylistEndpoint == true -> {
                    PlaylistItem(
                        id = browseEndpoint.browseId.removePrefix("VL"),
                        title = title,
                        author =
                            subtitleGroups
                                ?.getOrNull(1)
                                ?.firstOrNull()
                                ?.let { Artist(name = it.text, id = it.navigationEndpoint?.browseEndpoint?.browseId) },
                        songCountText = subtitleRuns?.lastOrNull()?.text,
                        thumbnail = thumbnail,
                        playEndpoint =
                            renderer.buttons
                                .firstOrNull()
                                ?.buttonRenderer
                                ?.navigationEndpoint
                                ?.watchPlaylistEndpoint,
                        shuffleEndpoint = null,
                        radioEndpoint = null,
                    )
                }

                else -> null
            }
        }
    }
}
