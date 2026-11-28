package com.cachemusic.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import com.cachemusic.app.R
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.cachemusic.app.data.db.AlbumEntity
import com.cachemusic.app.data.db.ArtistEntity
import com.cachemusic.app.data.db.SongEntity

@Composable
fun SearchScreen(
    query: String,
    songs: List<SongEntity>,
    albums: List<AlbumEntity>,
    artists: List<ArtistEntity>,
    allowRemoteArtwork: Boolean,
    onQueryChange: (String) -> Unit,
    onPlaySong: (SongEntity, List<SongEntity>) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(painterResource(R.drawable.ic_clear), contentDescription = "Clear search")
                    }
                }
            },
            placeholder = { Text("Search songs, artists, albums") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .testTag("search_input"),
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (query.isBlank()) {
                item {
                    Text(
                        text = "Search your local CacheMusic index instantaneously with zero network requests.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                if (songs.isNotEmpty()) {
                    item {
                        Text("Songs (${songs.size})", style = MaterialTheme.typography.titleMedium)
                    }
                    items(songs, key = { it.songId }) { song ->
                        SongRowCard(
                            song = song,
                            allowRemoteArtwork = allowRemoteArtwork,
                            onClick = { onPlaySong(song, songs) },
                        )
                    }
                }
                if (albums.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(6.dp))
                        Text("Albums (${albums.size})", style = MaterialTheme.typography.titleMedium)
                    }
                    items(albums, key = { "alb_${it.albumId}" }) { album ->
                        Text(
                            text = "${album.title} — ${album.artistNames}",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                }
                if (artists.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(6.dp))
                        Text("Artists (${artists.size})", style = MaterialTheme.typography.titleMedium)
                    }
                    items(artists, key = { "art_${it.artistId}" }) { artist ->
                        Text(
                            text = "${artist.name} (${artist.songCount} tracks)",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                }
                if (songs.isEmpty() && albums.isEmpty() && artists.isEmpty()) {
                    item {
                        Text(
                            text = "No matching offline tracks found.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}
