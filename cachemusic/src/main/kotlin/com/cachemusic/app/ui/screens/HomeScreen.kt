package com.cachemusic.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.ui.res.painterResource
import com.cachemusic.app.R
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cachemusic.app.data.db.SongEntity
import com.cachemusic.app.data.db.SyncStateEntity
import com.cachemusic.app.data.model.AvailabilityStatus
import com.cachemusic.app.data.sync.SyncProgressState
import com.cachemusic.app.ui.components.ArtworkImage
import com.cachemusic.app.ui.components.SourceBadge

@Composable
fun HomeScreen(
    allSongs: List<SongEntity>,
    recentlyPlayed: List<SongEntity>,
    recentlyAdded: List<SongEntity>,
    syncState: SyncStateEntity?,
    syncProgress: SyncProgressState,
    metroListInstalled: Boolean,
    allowRemoteArtwork: Boolean,
    onSyncNow: () -> Unit,
    onPlaySong: (SongEntity, List<SongEntity>) -> Unit,
    onOpenStorageDashboard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val availableSongs = allSongs.filter { it.availabilityStatus == AvailabilityStatus.AVAILABLE }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_offline_pin),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "${availableSongs.size} Offline Tracks",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Text(
                                text = when {
                                    !metroListInstalled && availableSongs.isEmpty() ->
                                        "MetroList not detected — scan device audio or install MetroList"
                                    syncState?.lastSyncStatus == "ERROR" ->
                                        "Using local index (${syncState.lastErrorMessage ?: "MetroList unreachable"})"
                                    else ->
                                        "Downloaded: ${syncState?.completedDownloadsCount ?: 0} • Cached: ${syncState?.completeStreamCacheCount ?: 0}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = onSyncNow,
                            enabled = !syncProgress.isSyncing,
                            modifier = Modifier.testTag("home_sync_button"),
                        ) {
                            Icon(painterResource(R.drawable.ic_refresh), contentDescription = "Sync with MetroList")
                        }
                    }

                    if (syncProgress.isSyncing) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                availableSongs.firstOrNull()?.let { onPlaySong(it, availableSongs) }
                            },
                            enabled = availableSongs.isNotEmpty(),
                            modifier = Modifier.weight(1f).testTag("home_play_all"),
                        ) {
                            Icon(painterResource(R.drawable.ic_play_arrow), contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Play Offline")
                        }
                        FilledTonalButton(
                            onClick = {
                                val shuffled = availableSongs.shuffled()
                                shuffled.firstOrNull()?.let { onPlaySong(it, shuffled) }
                            },
                            enabled = availableSongs.isNotEmpty(),
                            modifier = Modifier.weight(1f).testTag("home_shuffle_all"),
                        ) {
                            Icon(painterResource(R.drawable.ic_shuffle), contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Shuffle")
                        }
                        IconButton(
                            onClick = onOpenStorageDashboard,
                            modifier = Modifier.testTag("home_open_storage"),
                        ) {
                            Icon(painterResource(R.drawable.ic_storage), contentDescription = "Storage Dashboard")
                        }
                    }
                }
            }
        }

        if (recentlyPlayed.isNotEmpty()) {
            item {
                Text(
                    text = "Recently Played",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(recentlyPlayed, key = { it.songId }) { song ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .width(146.dp)
                                .clickable { onPlaySong(song, recentlyPlayed) },
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                ArtworkImage(
                                    cachedArtworkPath = song.cachedArtworkPath,
                                    localArtworkUri = song.localArtworkUri,
                                    remoteThumbnailUrl = song.thumbnailUrl,
                                    allowRemoteArtwork = allowRemoteArtwork,
                                    contentDescription = song.title,
                                    modifier = Modifier.size(126.dp),
                                    cornerRadius = 10.dp,
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = song.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = song.artistNames,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(4.dp))
                                SourceBadge(song.preferredSourceType)
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Recently Added",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_download_done),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Icon(
                        painterResource(R.drawable.ic_cloud_done),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        if (recentlyAdded.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Text(
                            text = "No offline tracks indexed yet",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Download or play full songs in MetroList, then tap Sync.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onSyncNow) {
                            Text("Sync Now")
                        }
                    }
                }
            }
        } else {
            items(recentlyAdded, key = { it.songId }) { song ->
                SongRowCard(
                    song = song,
                    allowRemoteArtwork = allowRemoteArtwork,
                    onClick = { onPlaySong(song, recentlyAdded) },
                )
            }
        }

        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
fun SongRowCard(
    song: SongEntity,
    allowRemoteArtwork: Boolean,
    onClick: () -> Unit,
    trailing: @Composable (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(10.dp),
        ) {
            ArtworkImage(
                cachedArtworkPath = song.cachedArtworkPath,
                localArtworkUri = song.localArtworkUri,
                remoteThumbnailUrl = song.thumbnailUrl,
                allowRemoteArtwork = allowRemoteArtwork,
                contentDescription = song.title,
                modifier = Modifier.size(50.dp),
                cornerRadius = 10.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = song.artistNames,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            SourceBadge(
                sourceType = song.preferredSourceType,
                availabilityStatus = song.availabilityStatus,
            )
            if (trailing != null) {
                trailing()
            }
        }
    }
}
