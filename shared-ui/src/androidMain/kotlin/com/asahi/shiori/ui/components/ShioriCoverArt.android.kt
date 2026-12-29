package com.asahi.shiori.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage

@Composable
internal actual fun PlatformCoverArtworkImage(
    artworkUri: String,
    contentDescription: String?,
    modifier: Modifier
) {
    AsyncImage(
        model = artworkUri,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}
