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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.res.painterResource
import com.cachemusic.app.R
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.cachemusic.app.data.db.PlaybackHistoryEntity
import com.cachemusic.app.data.db.PlaylistWithCount
import com.cachemusic.app.data.db.SongEntity
import com.cachemusic.app.ui.components.SourceBadge
import kotlinx.coroutines.flow.Flow

@Composable
fun PlaylistsScreen(
    playlists: List<PlaylistWithCount>,
    favorites: List<SongEntity>,
    history: List<PlaybackHistoryEntity>,
    allowRemoteArtwork: Boolean,
    observePlaylistSongs: (String) -> Flow<List<SongEntity>>,
    onCreatePlaylist: (String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onRemoveSongFromPlaylist: (String, String) -> Unit,
    onPlaySong: (SongEntity, List<SongEntity>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var activePlaylistId by remember { mutableStateOf<String?>(null) }
    var activePlaylistName by remember { mutableStateOf("") }
    var viewingFavorites by remember { mutableStateOf(false) }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("New Playlist") },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                    modifier = Modifier.testTag("create_playlist_input"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreatePlaylist(newPlaylistName)
                        newPlaylistName = ""
                        showCreateDialog = false
                    },
                    modifier = Modifier.testTag("create_playlist_confirm"),
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (viewingFavorites) {
        BackHandler { viewingFavorites = false }
        Column(modifier = modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                IconButton(onClick = { viewingFavorites = false }) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                }
                Text("Favorites (${favorites.size})", style = MaterialTheme.typography.titleMedium)
            }
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(favorites, key = { it.songId }) { song ->
                    SongRowCard(
                        song = song,
                        allowRemoteArtwork = allowRemoteArtwork,
                        onClick = { onPlaySong(song, favorites) },
                    )
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
        return
    }

    if (activePlaylistId != null) {
        BackHandler { activePlaylistId = null }
        val pid = activePlaylistId!!
        val playlistSongs by remember(pid) { observePlaylistSongs(pid) }.collectAsState(emptyList())
        Column(modifier = modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(8.dp),
            ) {
                IconButton(onClick = { activePlaylistId = null }) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                }
                Text(
                    text = "$activePlaylistName (${playlistSongs.size})",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        playlistSongs.firstOrNull()?.let { onPlaySong(it, playlistSongs) }
                    },
                    enabled = playlistSongs.isNotEmpty(),
                ) {
                    Icon(painterResource(R.drawable.ic_play_arrow), contentDescription = "Play playlist")
                }
            }
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(playlistSongs, key = { it.songId }) { song ->
                    SongRowCard(
                        song = song,
                        allowRemoteArtwork = allowRemoteArtwork,
                        onClick = { onPlaySong(song, playlistSongs) },
                        trailing = {
                            IconButton(onClick = { onRemoveSongFromPlaylist(pid, song.songId) }) {
                                Icon(painterResource(R.drawable.ic_delete), contentDescription = "Remove from playlist")
                            }
                        },
                    )
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("CacheMusic Playlists", style = MaterialTheme.typography.titleLarge)
                Button(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("new_playlist_button"),
                ) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("New")
                }
            }
        }

        item {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().clickable { viewingFavorites = true },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(14.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_favorite), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Favorites", style = MaterialTheme.typography.titleSmall)
                        Text("${favorites.size} offline tracks", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        items(playlists, key = { it.playlist.playlistId }) { entry ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        activePlaylistId = entry.playlist.playlistId
                        activePlaylistName = entry.playlist.name
                    },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(12.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_queue_music), contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.playlist.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${entry.songCount} tracks",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onDeletePlaylist(entry.playlist.playlistId) }) {
                        Icon(painterResource(R.drawable.ic_delete), contentDescription = "Delete playlist")
                    }
                }
            }
        }

        if (history.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(painterResource(R.drawable.ic_history), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Playback History", style = MaterialTheme.typography.titleMedium)
                }
            }
            items(history.take(20), key = { it.id }) { item ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                item.artistNames,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        SourceBadge(item.sourceType)
                    }
                }
            }
        }

        item { Spacer(Modifier.height(80.dp)) }
    }
}
