package com.cachemusic.app.data.model

enum class AudioSourceType(val priority: Int, val label: String) {
    COMPLETED_DOWNLOAD(1, "Downloaded"),
    COMPLETE_STREAM_CACHE(2, "Cached"),
    MEDIA_STORE(3, "Device"),
    PARTIAL_STREAM_CACHE(99, "Partial"),
    NONE(100, "Unavailable"),
    ;

    val isPlayableOffline: Boolean
        get() = this == COMPLETED_DOWNLOAD || this == COMPLETE_STREAM_CACHE || this == MEDIA_STORE

    companion object {
        fun fromProvider(classification: String?): AudioSourceType =
            when (classification) {
                "COMPLETED_DOWNLOAD" -> COMPLETED_DOWNLOAD
                "COMPLETE_STREAM_CACHE" -> COMPLETE_STREAM_CACHE
                "PARTIAL_STREAM_CACHE" -> PARTIAL_STREAM_CACHE
                else -> NONE
            }
    }
}

enum class AvailabilityStatus {
    AVAILABLE,
    PARTIAL,
    UNAVAILABLE,
}

enum class ArtworkStatus {
    NONE,
    LOCAL_METROLIST,
    SYNCED,
    FAILED,
}

enum class SortOrder(val label: String) {
    RECENTLY_ADDED("Recently Added"),
    TITLE("Title"),
    ARTIST("Artist"),
    DURATION("Duration"),
    MOST_PLAYED("Most Played"),
}

enum class LibraryFilter(val label: String) {
    ALL("All"),
    DOWNLOADED("Downloaded"),
    CACHED("Cached"),
    DEVICE("Device"),
    AVAILABLE_OFFLINE("Available Offline"),
    PARTIAL_OR_UNAVAILABLE("Partial / Unavailable"),
}
