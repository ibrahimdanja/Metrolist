package com.metrolist.innertube.pages

import com.metrolist.innertube.models.Album
import com.metrolist.innertube.models.Artist
import com.metrolist.innertube.models.EpisodeItem
import com.metrolist.innertube.models.MusicMultiRowListItemRenderer
import com.metrolist.innertube.models.PodcastItem
import com.metrolist.innertube.models.Run
import com.metrolist.innertube.models.WatchEndpoint
import com.metrolist.innertube.models.splitBySeparator
import com.metrolist.innertube.utils.parseTime

data class PodcastPage(
    val podcast: PodcastItem,
    val episodes: List<EpisodeItem>,
    val continuation: String? = null,
    val isChannelSubscribed: Boolean = false,
) {
    companion object {
        fun extractPodcastArtists(
            renderer: MusicMultiRowListItemRenderer,
            fallbackTitleRuns: List<Run>?,
        ): List<Artist> {
            val fromSubtitle = extractPodcastByline(renderer.subtitle?.runs)
            if (fromSubtitle.isNotEmpty()) return fromSubtitle

            val fromSecondSubtitle = extractPodcastByline(renderer.secondSubtitle?.runs)
            if (fromSecondSubtitle.isNotEmpty()) return fromSecondSubtitle

            val fromMenu =
                renderer.menu
                    ?.menuRenderer
                    ?.items
                    ?.firstNotNullOfOrNull { item ->
                        val nav = item.menuNavigationItemRenderer ?: return@firstNotNullOfOrNull null
                        val endpoint = nav.navigationEndpoint.browseEndpoint ?: return@firstNotNullOfOrNull null
                        if (endpoint.isPodcastEndpoint || endpoint.isArtistEndpoint) {
                            Artist(
                                name = nav.text.runs?.firstOrNull()?.text ?: "",
                                id = endpoint.browseId,
                            )
                        } else {
                            null
                        }
                    }
            if (fromMenu != null && fromMenu.name.isNotBlank()) return listOf(fromMenu)

            val fallback =
                fallbackTitleRuns?.firstOrNull()?.let { run ->
                    Artist(
                        name = run.text,
                        id = run.navigationEndpoint?.browseEndpoint?.browseId,
                    )
                }
            return listOfNotNull(fallback)
        }

        fun extractPodcastByline(runs: List<Run>?): List<Artist> {
            if (runs.isNullOrEmpty()) return emptyList()
            val linked =
                runs.mapNotNull { run ->
                    val browseId = run.navigationEndpoint?.browseEndpoint?.browseId
                    if (browseId != null) {
                        Artist(name = run.text, id = browseId)
                    } else {
                        null
                    }
                }
            if (linked.isNotEmpty()) return linked

            val groups = runs.splitBySeparator()
            val candidate =
                groups.firstOrNull { group ->
                    val text = group.joinToString("") { it.text }.trim()
                    text.isNotEmpty() &&
                        text.parseTime() == null &&
                        !text.equals("Episode", ignoreCase = true)
                } ?: return emptyList()

            return listOf(Artist(name = candidate.joinToString("") { it.text }.trim(), id = null))
        }

        fun fromMusicMultiRowListItemRenderer(
            renderer: MusicMultiRowListItemRenderer,
            podcast: PodcastItem? = null,
        ): EpisodeItem? {
            val videoId = renderer.onTap?.watchEndpoint?.videoId ?: return null
            val title = renderer.title?.runs?.firstOrNull()?.text ?: return null
            val subtitleRuns = renderer.subtitle?.runs
            val subtitleGroups = subtitleRuns?.splitBySeparator()
            val duration =
                subtitleGroups
                    ?.lastOrNull { group ->
                        group.firstOrNull()?.text?.parseTime() != null
                    }?.firstOrNull()
                    ?.text
                    ?.parseTime()
                    ?: renderer.secondSubtitle?.runs?.firstOrNull()?.text?.parseTime()
            val publishDateText =
                subtitleGroups
                    ?.firstOrNull { group ->
                        val text = group.joinToString("") { it.text }.trim()
                        text.isNotEmpty() && text.parseTime() == null
                    }?.joinToString("") { it.text }
                    ?.trim()
            val author =
                extractPodcastByline(subtitleRuns).firstOrNull()
                    ?: podcast?.author
            val libraryTokens = PageHelper.extractLibraryTokensFromMenuItems(renderer.menu?.menuRenderer?.items)

            return EpisodeItem(
                id = videoId,
                title = title,
                author = author,
                podcast = podcast?.let { Album(name = it.title, id = it.id) },
                duration = duration,
                publishDateText = publishDateText,
                thumbnail = renderer.thumbnail?.getThumbnailUrl() ?: podcast?.thumbnail ?: "",
                explicit = false,
                endpoint = renderer.onTap.watchEndpoint,
                libraryAddToken = libraryTokens.addToken,
                libraryRemoveToken = libraryTokens.removeToken,
            )
        }
    }
}
