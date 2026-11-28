package com.cachemusic.app.data.sync

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class MediaStoreTrack(
    val songId: String,
    val title: String,
    val artistName: String,
    val albumId: String?,
    val albumTitle: String?,
    val durationSec: Int,
    val contentUri: String,
    val artworkUri: String?,
    val sizeBytes: Long,
    val mimeType: String?,
    val dateAddedMs: Long,
)

/**
 * Optional fallback scanner for shared device audio via MediaStore.
 * Never crashes or requires permission at startup: if permission is absent, returns empty cleanly.
 */
@Singleton
class MediaStoreAudioScanner @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun requiredPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, requiredPermission()) == PackageManager.PERMISSION_GRANTED

    fun scanSharedAudio(): List<MediaStoreTrack> {
        if (!hasAudioPermission()) return emptyList()

        val tracks = mutableListOf<MediaStoreTrack>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.IS_MUSIC,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)

                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(idCol)
                    val size = cursor.getLong(sizeCol)
                    if (size <= 0L) continue
                    val albumIdVal = cursor.getLong(albumIdCol)
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaId)
                    val albumArtUri =
                        if (albumIdVal > 0L) {
                            ContentUris.withAppendedId(
                                android.net.Uri.parse("content://media/external/audio/albumart"),
                                albumIdVal,
                            ).toString()
                        } else {
                            null
                        }

                    tracks.add(
                        MediaStoreTrack(
                            songId = "ms_$mediaId",
                            title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "Audio #$mediaId",
                            artistName = cursor.getString(artistCol)?.takeIf { it != "<unknown>" && it.isNotBlank() }
                                ?: "Unknown Artist",
                            albumId = albumIdVal.takeIf { it > 0L }?.let { "ms_album_$it" },
                            albumTitle = cursor.getString(albumCol)?.takeIf { it.isNotBlank() },
                            durationSec = (cursor.getLong(durationCol) / 1000L).toInt().coerceAtLeast(0),
                            contentUri = uri.toString(),
                            artworkUri = albumArtUri,
                            sizeBytes = size,
                            mimeType = cursor.getString(mimeCol),
                            dateAddedMs = cursor.getLong(dateCol) * 1000L,
                        ),
                    )
                }
            }
        }
        return tracks
    }
}
