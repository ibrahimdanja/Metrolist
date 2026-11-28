package com.metrolist.innertube.pages

import com.metrolist.innertube.models.AlbumItem
import com.metrolist.innertube.models.MusicTwoRowItemRenderer

object NewReleaseAlbumPage {
    fun fromMusicTwoRowItemRenderer(renderer: MusicTwoRowItemRenderer): AlbumItem? {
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
        val title = renderer.title.runs?.firstOrNull()?.text ?: return null
        val thumbnail = renderer.thumbnailRenderer.getThumbnailUrl() ?: return null
        return AlbumItem(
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
}
