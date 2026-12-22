package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.domain.model.ArtworkSpec
import com.example.ui.theme.SurfaceBorderStrong
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextTertiary

@Composable
fun AlbumArtwork(
    artwork: ArtworkSpec,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    showHairlineBorder: Boolean = true,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val borderModifier = if (showHairlineBorder) {
        Modifier.border(width = 0.5.dp, color = SurfaceBorderStrong.copy(alpha = 0.55f), shape = shape)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(SurfaceCard)
            .then(borderModifier),
        contentAlignment = Alignment.Center,
    ) {
        when (artwork) {
            is ArtworkSpec.LocalUri -> {
                val context = LocalContext.current
                val request = remember(artwork.uri, context) {
                    ImageRequest.Builder(context)
                        .data(artwork.uri)
                        .crossfade(true)
                        .build()
                }
                SubcomposeAsyncImage(
                    model = request,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = { AzureusArtworkPlaceholder() },
                    error = { AzureusArtworkPlaceholder() },
                )
            }

            is ArtworkSpec.Drawable -> {
                Image(
                    painter = painterResource(id = artwork.resId),
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            ArtworkSpec.Placeholder -> {
                AzureusArtworkPlaceholder()
            }
        }
    }
}

@Composable
fun AzureusArtworkPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SurfaceCard),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = TextTertiary.copy(alpha = 0.72f),
            modifier = Modifier
                .size(28.dp),
        )
    }
}
