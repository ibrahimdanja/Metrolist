package com.cachemusic.app.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.res.painterResource
import com.cachemusic.app.R
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cachemusic.app.data.db.SongEntity
import com.cachemusic.app.data.db.SyncStateEntity
import com.cachemusic.app.data.model.AudioSourceType
import com.cachemusic.app.data.model.AvailabilityStatus
import com.cachemusic.app.data.sync.ArtworkSyncStatus
import com.cachemusic.app.ui.components.SourceBadge
import java.text.DateFormat
import java.util.Date

@Composable
fun StorageDashboardScreen(
    allSongs: List<SongEntity>,
    syncState: SyncStateEntity?,
    artworkStatus: ArtworkSyncStatus,
    allowRemoteArtwork: Boolean,
    onBack: () -> Unit,
    onSyncNow: () -> Unit,
    onClearArtworkCache: () -> Unit,
    onDeleteMetroListAudio: (SongEntity, String) -> Unit,
    onPlaySong: (SongEntity, List<SongEntity>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var pendingDeleteSong by remember { mutableStateOf<SongEntity?>(null) }

    if (pendingDeleteSong != null) {
        val target = pendingDeleteSong!!
        val scope =
            if (target.preferredSourceType == AudioSourceType.COMPLETED_DOWNLOAD) {
                "DOWNLOAD_CACHE"
            } else {
                "PLAYER_CACHE"
            }
        AlertDialog(
            onDismissRequest = { pendingDeleteSong = null },
            title = { Text("Remove Audio from MetroList?") },
            text = {
                Text(
                    "This removes the ${target.preferredSourceType.label.lowercase()} audio bytes for \"${target.title}\" inside MetroList. CacheMusic refuses deletion if the track is actively playing.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteMetroListAudio(target, scope)
                        pendingDeleteSong = null
                    },
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSong = null }) { Text("Cancel") }
            },
        )
    }

    val downloadedCount = allSongs.count {
        it.availabilityStatus == AvailabilityStatus.AVAILABLE &&
            it.preferredSourceType == AudioSourceType.COMPLETED_DOWNLOAD
    }
    val cachedCount = allSongs.count {
        it.availabilityStatus == AvailabilityStatus.AVAILABLE &&
            it.preferredSourceType == AudioSourceType.COMPLETE_STREAM_CACHE
    }
    val partialCount = allSongs.count { it.availabilityStatus == AvailabilityStatus.PARTIAL }
    val availableCount = allSongs.count { it.availabilityStatus == AvailabilityStatus.AVAILABLE }
    val unavailableCount = allSongs.count { it.availabilityStatus == AvailabilityStatus.UNAVAILABLE }

    val lastSyncFormatted =
        syncState?.lastSyncMs?.takeIf { it > 0L }?.let {
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))
        } ?: "Never"

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("storage_back_button")) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
            }
            Text("Storage & Sync Dashboard", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = onSyncNow, modifier = Modifier.testTag("storage_sync_now")) {
                Icon(painterResource(R.drawable.ic_refresh), contentDescription = "Sync now")
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("MetroList Audio Diagnostics", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        MetricLine("Available Offline", "$availableCount tracks")
                        MetricLine("Completed Downloads", "$downloadedCount tracks (${Formatter.formatShortFileSize(context, syncState?.downloadCacheBytes ?: 0L)})")
                        MetricLine("Complete Stream Cache", "$cachedCount tracks (${Formatter.formatShortFileSize(context, syncState?.playerCacheBytes ?: 0L)})")
                        MetricLine("Partial / Incomplete Cache", "${syncState?.partialStreamCacheCount ?: partialCount} tracks (blocked from offline play)")
                        MetricLine("Unavailable / Evicted", "$unavailableCount tracks")
                        MetricLine("Local Artwork Cache", "${artworkStatus.cachedCount} images (${Formatter.formatShortFileSize(context, artworkStatus.totalBytes)})")
                        MetricLine("Last Sync", "$lastSyncFormatted (${syncState?.lastSyncStatus ?: "NEVER"})")
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = onClearArtworkCache,
                            modifier = Modifier.fillMaxWidth().testTag("storage_clear_artwork"),
                        ) {
                            Text("Clear CacheMusic Artwork Cache")
                        }
                    }
                }
            }

            item {
                Text("Indexed Entries (${allSongs.size})", style = MaterialTheme.typography.titleMedium)
            }

            items(allSongs, key = { it.songId }) { song ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(song.title, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${song.artistNames} • ${Formatter.formatShortFileSize(context, song.cachedBytes)} / ${Formatter.formatShortFileSize(context, song.contentLength)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        SourceBadge(
                            sourceType = song.preferredSourceType,
                            availabilityStatus = song.availabilityStatus,
                        )
                        if (song.preferredSourceType == AudioSourceType.COMPLETED_DOWNLOAD ||
                            song.preferredSourceType == AudioSourceType.COMPLETE_STREAM_CACHE
                        ) {
                            IconButton(onClick = { pendingDeleteSong = song }) {
                                Icon(painterResource(R.drawable.ic_delete_outline), contentDescription = "Remove from MetroList")
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

@Composable
private fun MetricLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}
