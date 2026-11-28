package com.metrolist.innertube.utils

import java.net.URI

object YouTubeUrlParser {
    sealed class ParsedUrl {
        data class Video(val id: String) : ParsedUrl()
        data class Playlist(val id: String) : ParsedUrl()
        data class Album(val id: String) : ParsedUrl()
        data class Artist(val id: String) : ParsedUrl()
    }

    fun parse(url: String): ParsedUrl? {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            return null
        }

        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (!host.endsWith("youtube.com") && host != "youtu.be") {
            return null
        }

        val path = uri.path.orEmpty()
        val queryParams =
            uri.rawQuery
                ?.split("&")
                ?.mapNotNull { param ->
                    val idx = param.indexOf('=')
                    if (idx <= 0) {
                        null
                    } else {
                        param.substring(0, idx) to param.substring(idx + 1)
                    }
                }?.toMap()
                .orEmpty()

        if (host == "youtu.be") {
            val videoId = path.trim('/').substringBefore('/').takeIf { it.isNotBlank() }
            return videoId?.let { ParsedUrl.Video(it) }
        }

        val listId = queryParams["list"]?.takeIf { it.isNotBlank() }
        val videoId =
            queryParams["v"]?.takeIf { it.isNotBlank() }
                ?: if (path.startsWith("/shorts/")) path.removePrefix("/shorts/").substringBefore('/') else null

        if (path.startsWith("/channel/")) {
            val channelId = path.removePrefix("/channel/").substringBefore('/').takeIf { it.isNotBlank() }
            if (channelId != null) return ParsedUrl.Artist(channelId)
        }

        if (path.startsWith("/browse/")) {
            val browseId = path.removePrefix("/browse/").substringBefore('/').takeIf { it.isNotBlank() }
            if (browseId != null) {
                return when {
                    browseId.startsWith("MPRE") -> ParsedUrl.Album(browseId.removePrefix("MPREb_"))
                    browseId.startsWith("VL") -> ParsedUrl.Playlist(browseId.removePrefix("VL"))
                    browseId.startsWith("UC") -> ParsedUrl.Artist(browseId)
                    else -> ParsedUrl.Playlist(browseId)
                }
            }
        }

        if (path.startsWith("/playlist") && listId != null) {
            return if (listId.startsWith("OLAK5uy_")) {
                ParsedUrl.Album(listId)
            } else {
                ParsedUrl.Playlist(listId)
            }
        }

        if (!videoId.isNullOrBlank()) {
            return ParsedUrl.Video(videoId)
        }

        if (listId != null) {
            return if (listId.startsWith("OLAK5uy_")) {
                ParsedUrl.Album(listId)
            } else {
                ParsedUrl.Playlist(listId)
            }
        }

        return null
    }
}
