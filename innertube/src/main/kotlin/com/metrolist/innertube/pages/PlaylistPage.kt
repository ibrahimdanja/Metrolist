package com.metrolist.innertube.pages

import com.metrolist.innertube.models.Album
import com.metrolist.innertube.models.Artist
import com.metrolist.innertube.models.MusicResponsiveListItemRenderer
import com.metrolist.innertube.models.PlaylistItem
import com.metrolist.innertube.models.Run
import com.metrolist.innertube.models.SongItem
import com.metrolist.innertube.models.splitBySeparator
import com.metrolist.innertube.utils.parseTime

data class PlaylistPage(
    val playlist: PlaylistItem,
    val songs: List<SongItem>,
    val songsContinuation: String?,
    val continuation: String?,
) {
    companion object {
        fun ownerFromDetailSubtitle(runs: List<Run>?): Artist? {
            if (runs.isNullOrEmpty()) return null
            val linked =
                runs.firstOrNull {
                    it.navigationEndpoint?.browseEndpoint?.browseId != null
                }
            if (linked != null) {
                return Artist(
                    name = linked.text,
                    id = linked.navigationEndpoint?.browseEndpoint?.browseId,
                )
            }
            val groups = runs.splitBySeparator()
            val candidateGroup = groups.getOrNull(1) ?: groups.firstOrNull() ?: return null
            val text = candidateGroup.joinToString("") { it.text }.trim()
            if (text.isEmpty() || text.all { it.isDigit() } || text.equals("Playlist", ignoreCase = true)) {
                return null
            }
            return Artist(name = text, id = null)
        }

        fun fromMusicResponsiveListItemRenderer(renderer: MusicResponsiveListItemRenderer): SongItem? {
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
                artists = PageHelper.extractArtists(secondaryRuns),
                album =
                    albumRun?.navigationEndpoint?.browseEndpoint?.browseId?.let { browseId ->
                        Album(name = albumRun.text, id = browseId)
                    },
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
                isEpisode = renderer.isEpisode,
            )
        }
    }
}

data class PlaylistContinuationPage(
    val songs: List<SongItem>,
    val continuation: String?,
)
