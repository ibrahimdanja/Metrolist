package com.metrolist.innertube.utils

import com.metrolist.innertube.YouTube
import com.metrolist.innertube.pages.LibraryPage
import com.metrolist.innertube.pages.PlaylistPage
import java.security.MessageDigest

@JvmName("completedPlaylist")
suspend fun Result<PlaylistPage>.completed(): Result<PlaylistPage> =
    runCatching {
        val page = getOrThrow()
        val songs = page.songs.toMutableList()
        var continuation = page.songsContinuation
        val seenContinuations = mutableSetOf<String>()
        var requestCount = 0
        val maxRequests = 50

        while (continuation != null && requestCount < maxRequests) {
            if (continuation in seenContinuations) break
            seenContinuations.add(continuation)
            requestCount++

            val continuationPage = YouTube.playlistContinuation(continuation).getOrThrow()
            songs += continuationPage.songs
            continuation = continuationPage.continuation
        }

        page.copy(
            songs = songs,
            songsContinuation = null,
            continuation = null,
        )
    }

@JvmName("completedLibrary")
suspend fun Result<LibraryPage>.completed(): Result<LibraryPage> =
    runCatching {
        val page = getOrThrow()
        val items = page.items.toMutableList()
        var continuation = page.continuation
        val seenContinuations = mutableSetOf<String>()
        var requestCount = 0
        val maxRequests = 50

        while (continuation != null && requestCount < maxRequests) {
            if (continuation in seenContinuations) break
            seenContinuations.add(continuation)
            requestCount++

            val continuationPage = YouTube.libraryContinuation(continuation, page.isUploaded).getOrThrow()
            items += continuationPage.items
            continuation = continuationPage.continuation
        }

        page.copy(
            items = items,
            continuation = null,
        )
    }

fun String.parseTime(): Int? {
    val parts = trim().split(":").mapNotNull { it.toIntOrNull() }
    if (parts.isEmpty() || parts.size != trim().split(":").size) return null
    return when (parts.size) {
        2 -> parts[0] * 60 + parts[1]
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        else -> null
    }
}

fun parseCookieString(cookie: String): Map<String, String> =
    cookie.split("; ")
        .filter { it.isNotEmpty() }
        .mapNotNull { part ->
            val index = part.indexOf('=')
            if (index <= 0) {
                null
            } else {
                part.substring(0, index).trim() to part.substring(index + 1).trim()
            }
        }
        .toMap()

fun sha1(str: String): String {
    val digest = MessageDigest.getInstance("SHA-1")
    val bytes = digest.digest(str.toByteArray())
    return bytes.joinToString("") { "%02x".format(it) }
}
