package com.cachemusic.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.compose.material3.DropdownMenu
import androidx.compose.ui.res.painterResource
import com.cachemusic.app.R
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cachemusic.app.data.db.AlbumEntity
import com.cachemusic.app.data.db.ArtistEntity
import com.cachemusic.app.data.db.SongEntity
import com.cachemusic.app.data.model.LibraryFilter
import com.cachemusic.app.data.model.SortOrder
import com.cachemusic.app.ui.components.ArtworkImage
import kotlinx.coroutines.flow.Flow

@Composable
fun LibraryScreen(
    songs: List<SongEntity>,
    albums: List<AlbumEntity>,
    artists: List<ArtistEntity>,
    activeFilter: LibraryFilter,
    sortOrder: SortOrder,
    allowRemoteArtwork: Boolean,
    onFilterSelected: (LibraryFilter) -> Unit,
    onSortSelected: (SortOrder) -> Unit,
    onPlaySong: (SongEntity, List<SongEntity>) -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    observeAlbumSongs: (String) -> Flow<List<SongEntity>>,
    observeArtistSongs: (String) -> Flow<List<SongEntity>>,
    modifier: Modifier = Modifier,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedAlbum by remember { mutableStateOf<AlbumEntity?>(null) }
    var selectedArtist by remember { mutableStateOf<ArtistEntity?>(null) }
    var sortMenuOpen by remember { mutableStateOf(false) }

    if (selectedAlbum != null) {
        BackHandler { selectedAlbum = null }
        val album = selectedAlbum!!
        val albumSongs by remember(album.albumId) { observeAlbumSongs(album.albumId) }.collectAsState(emptyList())
        DetailSongCollection(
            title = album.title,
            subtitle = "${album.artistNames} • ${albumSongs.size} tracks",
            songs = albumSongs,
            allowRemoteArtwork = allowRemoteArtwork,
            onBack = { selectedAlbum = null },
            onPlaySong = onPlaySong,
            onToggleFavorite = onToggleFavorite,
            onAddToPlaylist = onAddToPlaylist,
            modifier = modifier,
        )
        return
    }

    if (selectedArtist != null) {
        BackHandler { selectedArtist = null }
        val artist = selectedArtist!!
        val artistSongs by remember(artist.artistId) { observeArtistSongs(artist.artistId) }.collectAsState(emptyList())
        DetailSongCollection(
            title = artist.name,
            subtitle = "${artistSongs.size} tracks",
            songs = artistSongs,
            allowRemoteArtwork = allowRemoteArtwork,
            onBack = { selectedArtist = null },
            onPlaySong = onPlaySong,
            onToggleFavorite = onToggleFavorite,
            onAddToPlaylist = onAddToPlaylist,
            modifier = modifier,
        )
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedTab) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Songs") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Albums") })
            Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Artists") })
        }

        when (selectedTab) {
            0 -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(LibraryFilter.entries) { filter ->
                            FilterChip(
                                selected = activeFilter == filter,
                                onClick = { onFilterSelected(filter) },
                                label = { Text(filter.label) },
                                modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}"),
                            )
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { sortMenuOpen = true },
                            modifier = Modifier.testTag("library_sort_button"),
                        ) {
                            Icon(painterResource(R.drawable.ic_sort), contentDescription = "Sort songs")
                        }
                        DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                            SortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(order.label) },
                                    onClick = {
                                        onSortSelected(order)
                                        sortMenuOpen = false
                                    },
                                )
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(songs, key = { it.songId }) { song ->
                        var menuOpen by remember(song.songId) { mutableStateOf(false) }
                        SongRowCard(
                            song = song,
                            allowRemoteArtwork = allowRemoteArtwork,
                            onClick = { onPlaySong(song, songs) },
                            trailing = {
                                Box {
                                    IconButton(onClick = { menuOpen = true }) {
                                        Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "Song options")
                                    }
                                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                        DropdownMenuItem(
                                            text = { Text(if (song.isFavorite) "Remove Favorite" else "Add to Favorites") },
                                            leadingIcon = {
                                                Icon(
                                                    painterResource(if (song.isFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border),
                                                    contentDescription = null,
                                                )
                                            },
                                            onClick = {
                                                onToggleFavorite(song)
                                                menuOpen = false
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Add to Playlist") },
                                            leadingIcon = { Icon(painterResource(R.drawable.ic_playlist_add), contentDescription = null) },
                                            onClick = {
                                                onAddToPlaylist(song)
                                                menuOpen = false
                                            },
                                        )
                                    }
                                }
                            },
                        )
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }

            1 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(albums, key = { it.albumId }) { album ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedAlbum = album },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(10.dp),
                            ) {
                                ArtworkImage(
                                    cachedArtworkPath = album.cachedArtworkPath,
                                    localArtworkUri = null,
                                    remoteThumbnailUrl = album.thumbnailUrl,
                                    allowRemoteArtwork = allowRemoteArtwork,
                                    contentDescription = album.title,
                                    modifier = Modifier.size(56.dp),
                                    cornerRadius = 10.dp,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = album.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${album.artistNames} • ${album.songCount} tracks",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(painterResource(R.drawable.ic_album), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }

            2 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(artists, key = { it.artistId }) { artist ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedArtist = artist },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(10.dp),
                            ) {
                                ArtworkImage(
                                    cachedArtworkPath = artist.cachedArtworkPath,
                                    localArtworkUri = null,
                                    remoteThumbnailUrl = artist.thumbnailUrl,
                                    allowRemoteArtwork = allowRemoteArtwork,
                                    contentDescription = artist.name,
                                    modifier = Modifier.size(50.dp).clip(CircleShape),
                                    cornerRadius = 25.dp,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = artist.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${artist.songCount} tracks",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(painterResource(R.drawable.ic_person), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }
        }
    }
}

@Composable
private fun DetailSongCollection(
    title: String,
    subtitle: String,
    songs: List<SongEntity>,
    allowRemoteArtwork: Boolean,
    onBack: () -> Unit,
    onPlaySong: (SongEntity, List<SongEntity>) -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(songs, key = { it.songId }) { song ->
                SongRowCard(
                    song = song,
                    allowRemoteArtwork = allowRemoteArtwork,
                    onClick = { onPlaySong(song, songs) },
                    trailing = {
                        IconButton(onClick = { onToggleFavorite(song) }) {
                            Icon(
                                painterResource(if (song.isFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border),
                                contentDescription = "Toggle Favorite",
                            )
                        }
                        IconButton(onClick = { onAddToPlaylist(song) }) {
                            Icon(painterResource(R.drawable.ic_playlist_add), contentDescription = "Add to Playlist")
                        }
                    },
                )
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}
