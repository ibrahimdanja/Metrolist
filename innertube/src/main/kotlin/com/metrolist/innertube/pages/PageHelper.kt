package com.metrolist.innertube.pages

import com.metrolist.innertube.models.Artist
import com.metrolist.innertube.models.ArtistConjunctions
import com.metrolist.innertube.models.Menu
import com.metrolist.innertube.models.Run
import com.metrolist.innertube.models.splitBySeparator

object PageHelper {
    data class LibraryFeedbackTokens(
        val addToken: String?,
        val removeToken: String?,
    )

    private val libraryAddIcons = setOf("BOOKMARK_BORDER", "LIBRARY_ADD")
    private val libraryRemoveIcons = setOf("BOOKMARK", "LIBRARY_SAVED", "LIBRARY_REMOVE")

    fun isLibraryIcon(iconType: String?): Boolean =
        iconType != null && (iconType in libraryAddIcons || iconType in libraryRemoveIcons)

    fun isAddLibraryIcon(iconType: String?): Boolean =
        iconType != null && iconType in libraryAddIcons

    fun extractLibraryTokensFromMenuItems(
        items: List<Menu.MenuRenderer.Item>?,
    ): LibraryFeedbackTokens {
        var addToken: String? = null
        var removeToken: String? = null

        items?.forEach { item ->
            val toggle = item.toggleMenuServiceItemRenderer
            if (toggle != null && isLibraryIcon(toggle.defaultIcon.iconType)) {
                val defaultToken = toggle.defaultServiceEndpoint.feedbackEndpoint?.feedbackToken
                val toggledToken = toggle.toggledServiceEndpoint?.feedbackEndpoint?.feedbackToken
                if (isAddLibraryIcon(toggle.defaultIcon.iconType)) {
                    if (defaultToken != null) addToken = defaultToken
                    if (toggledToken != null) removeToken = toggledToken
                } else {
                    if (defaultToken != null) removeToken = defaultToken
                    if (toggledToken != null) addToken = toggledToken
                }
            }
        }

        return LibraryFeedbackTokens(addToken, removeToken)
    }

    private val defaultSeparators = setOf(",", "&", "and", "feat.", "ft.", "with", "x", "•", "·")
    private val nonArtistTypes = setOf(
        "song", "video", "album", "single", "ep", "playlist", "artist", "podcast", "episode", "profile", "live",
    )
    private val durationRegex = Regex("""^\d{1,2}:\d{2}(:\d{2})?$""")
    private val yearRegex = Regex("""^\d{4}$""")
    private val statRegex = Regex("""(?i).*\b(views?|plays?|listeners?|subscribers?|songs?|tracks?|episodes?|hours?|minutes?)\b.*""")

    fun extractArtists(runs: List<Run>?): List<Artist> {
        if (runs.isNullOrEmpty()) return emptyList()

        val groups = runs.splitBySeparator()
        val artists = mutableListOf<Artist>()

        for (group in groups) {
            val groupText = group.joinToString("") { it.text }.trim()
            if (groupText.isEmpty()) continue
            val lower = groupText.lowercase()
            if (lower in nonArtistTypes) continue
            if (durationRegex.matches(groupText) || yearRegex.matches(groupText) || statRegex.matches(groupText)) continue

            // Prefer extracting individual linked or separator-split runs inside the first valid artist group
            var foundLinkedOrText = false
            for (run in group) {
                val text = run.text.trim()
                if (text.isEmpty()) continue
                val textLower = text.lowercase()
                if (text == "," || text == "&" || textLower in defaultSeparators || text in ArtistConjunctions.conjunctions) {
                    continue
                }
                if (run.navigationEndpoint?.browseEndpoint != null) {
                    val endpoint = run.navigationEndpoint.browseEndpoint
                    if (endpoint.isAlbumEndpoint || endpoint.isPlaylistEndpoint) {
                        continue
                    }
                    artists.add(Artist(name = run.text, id = endpoint.browseId))
                    foundLinkedOrText = true
                } else if (textLower !in nonArtistTypes &&
                    !durationRegex.matches(text) &&
                    !yearRegex.matches(text) &&
                    !statRegex.matches(text)
                ) {
                    artists.add(Artist(name = run.text, id = null))
                    foundLinkedOrText = true
                }
            }
            if (foundLinkedOrText) break
        }

        return artists
    }
}
