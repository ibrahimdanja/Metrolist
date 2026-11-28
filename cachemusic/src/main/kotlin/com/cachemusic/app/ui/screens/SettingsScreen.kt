package com.cachemusic.app.ui.screens

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.cachemusic.app.data.settings.CacheMusicSettings
import com.cachemusic.app.data.sync.ArtworkSyncStatus

@Composable
fun SettingsScreen(
    settings: CacheMusicSettings,
    artworkStatus: ArtworkSyncStatus,
    requiredAudioPermission: String,
    hasAudioPermission: Boolean,
    metroListInstalled: Boolean,
    onArtworkSyncToggle: (Boolean) -> Unit,
    onSyncAlbumCoversToggle: (Boolean) -> Unit,
    onSyncArtistImagesToggle: (Boolean) -> Unit,
    onSyncMissingOnlyToggle: (Boolean) -> Unit,
    onScanMediaStoreToggle: (Boolean) -> Unit,
    onOfflineOnlyToggle: (Boolean) -> Unit,
    onThemeModeChange: (String) -> Unit,
    onManualArtworkSync: () -> Unit,
    onClearArtworkCache: () -> Unit,
    onManualLibrarySync: () -> Unit,
    onOpenStorageDashboard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var permissionGrantedState by remember(hasAudioPermission) { mutableStateOf(hasAudioPermission) }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            permissionGrantedState = granted
            if (granted) {
                onScanMediaStoreToggle(true)
            } else {
                onScanMediaStoreToggle(false)
            }
        }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Artwork Sync (Optional)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "When disabled, CacheMusic uses only locally cached MetroList/device covers and makes zero artwork network requests during playback.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SwitchRow(
                        title = "Enable Artwork Sync",
                        checked = settings.artworkSyncEnabled,
                        onCheckedChange = onArtworkSyncToggle,
                        tag = "settings_artwork_sync",
                    )
                    SwitchRow(
                        title = "Sync Album Covers",
                        checked = settings.syncAlbumCovers,
                        enabled = settings.artworkSyncEnabled,
                        onCheckedChange = onSyncAlbumCoversToggle,
                        tag = "settings_sync_albums",
                    )
                    SwitchRow(
                        title = "Sync Artist Images",
                        checked = settings.syncArtistImages,
                        enabled = settings.artworkSyncEnabled,
                        onCheckedChange = onSyncArtistImagesToggle,
                        tag = "settings_sync_artists",
                    )
                    SwitchRow(
                        title = "Missing Artwork Only",
                        checked = settings.syncMissingArtworkOnly,
                        enabled = settings.artworkSyncEnabled,
                        onCheckedChange = onSyncMissingOnlyToggle,
                        tag = "settings_missing_only",
                    )
                    Text(
                        text = "Cached covers: ${artworkStatus.cachedCount} (${Formatter.formatShortFileSize(context, artworkStatus.totalBytes)})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onManualArtworkSync,
                            enabled = !artworkStatus.isSyncing,
                            modifier = Modifier.weight(1f).testTag("settings_sync_artwork_now"),
                        ) {
                            Text(if (artworkStatus.isSyncing) "Syncing..." else "Sync Artwork")
                        }
                        FilledTonalButton(
                            onClick = onClearArtworkCache,
                            modifier = Modifier.weight(1f).testTag("settings_clear_artwork"),
                        ) {
                            Text("Clear Cache")
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Sources & Offline Playback", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (metroListInstalled) "MetroList Provider: Connected" else "MetroList Provider: Not detected",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    SwitchRow(
                        title = "Strict Offline-Only Audio",
                        checked = settings.offlineOnlyAudio,
                        onCheckedChange = onOfflineOnlyToggle,
                        tag = "settings_offline_only",
                    )
                    SwitchRow(
                        title = "Scan Shared Device Audio (MediaStore)",
                        checked = settings.scanMediaStoreEnabled && permissionGrantedState,
                        onCheckedChange = { enable ->
                            if (enable && !permissionGrantedState) {
                                permissionLauncher.launch(requiredAudioPermission)
                            } else {
                                onScanMediaStoreToggle(enable)
                            }
                        },
                        tag = "settings_mediastore_scan",
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onManualLibrarySync,
                            modifier = Modifier.weight(1f).testTag("settings_sync_library"),
                        ) {
                            Text("Re-Sync Library")
                        }
                        FilledTonalButton(
                            onClick = onOpenStorageDashboard,
                            modifier = Modifier.weight(1f).testTag("settings_open_storage"),
                        ) {
                            Text("Storage Dashboard")
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Appearance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("SYSTEM" to "System", "DARK" to "Dark", "LIGHT" to "Light").forEach { (key, label) ->
                            FilterChip(
                                selected = settings.themeMode == key,
                                onClick = { onThemeModeChange(key) },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
        )
    }
}
