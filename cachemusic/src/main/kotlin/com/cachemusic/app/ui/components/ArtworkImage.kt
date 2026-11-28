package com.cachemusic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.res.painterResource
import com.cachemusic.app.R
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import java.io.File

/**
 * Renders local/cached artwork cleanly with zero automatic network requests unless
 * [allowRemoteArtwork] is explicitly enabled by user settings.
 */
@Composable
fun ArtworkImage(
    cachedArtworkPath: String?,
    localArtworkUri: String?,
    remoteThumbnailUrl: String?,
    allowRemoteArtwork: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
) {
    val context = LocalContext.current
    val localFile = cachedArtworkPath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
    val model: Any? =
        when {
            localFile != null -> localFile
            !localArtworkUri.isNullOrBlank() -> localArtworkUri
            allowRemoteArtwork && !remoteThumbnailUrl.isNullOrBlank() -> remoteThumbnailUrl
            else -> null
        }

    val shape = RoundedCornerShape(cornerRadius)
    if (model == null) {
        ArtworkPlaceholder(modifier = modifier.clip(shape))
    } else {
        val request =
            ImageRequest.Builder(context)
                .data(model)
                .networkCachePolicy(if (allowRemoteArtwork) CachePolicy.ENABLED else CachePolicy.DISABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .build()
        SubcomposeAsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape),
            loading = { ArtworkPlaceholder(Modifier.fillMaxSize()) },
            error = { ArtworkPlaceholder(Modifier.fillMaxSize()) },
        )
    }
}

@Composable
private fun ArtworkPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_music_note),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
            modifier = Modifier.size(24.dp),
        )
    }
}
