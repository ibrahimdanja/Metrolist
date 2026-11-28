package com.metrolist.innertube.pages

import com.metrolist.innertube.models.YTItem
import com.metrolist.innertube.models.filterExplicit
import com.metrolist.innertube.models.filterVideoSongs
import com.metrolist.innertube.models.filterYoutubeShorts

data class BrowseResult(
    val title: String?,
    val items: List<Item>,
) {
    data class Item(
        val title: String?,
        val items: List<YTItem>,
    )

    fun filterExplicit(enabled: Boolean = true): BrowseResult =
        if (enabled) {
            copy(
                items =
                    items.mapNotNull { section ->
                        val filtered = section.items.filterExplicit(true)
                        if (filtered.isEmpty()) null else section.copy(items = filtered)
                    },
            )
        } else {
            this
        }

    fun filterVideoSongs(disableVideos: Boolean = false): BrowseResult =
        if (disableVideos) {
            copy(
                items =
                    items.mapNotNull { section ->
                        val filtered = section.items.filterVideoSongs(true)
                        if (filtered.isEmpty()) null else section.copy(items = filtered)
                    },
            )
        } else {
            this
        }

    fun filterYoutubeShorts(enabled: Boolean = false): BrowseResult =
        if (enabled) {
            copy(
                items =
                    items.mapNotNull { section ->
                        val filtered = section.items.filterYoutubeShorts(true)
                        if (filtered.isEmpty()) null else section.copy(items = filtered)
                    },
            )
        } else {
            this
        }
}
