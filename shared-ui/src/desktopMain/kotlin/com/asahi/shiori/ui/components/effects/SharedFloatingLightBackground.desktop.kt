package com.asahi.shiori.ui.components.effects

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import com.asahi.shiori.ui.components.DesktopCoverArtLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal actual fun rememberPlatformAmbientBitmap(
    artworkUri: String?,
    targetSizePx: Int
): ImageBitmap? {
    var bitmap by remember {
        mutableStateOf(
            artworkUri?.let { DesktopCoverArtLoader.getCachedAmbient(it, targetSizePx) }
        )
    }

    LaunchedEffect(artworkUri, targetSizePx) {
        if (artworkUri.isNullOrBlank()) {
            bitmap = null
            return@LaunchedEffect
        }
        val cached = DesktopCoverArtLoader.getCachedAmbient(artworkUri, targetSizePx)
        if (cached != null) {
            bitmap = cached
            return@LaunchedEffect
        }
        val prepared = withContext(Dispatchers.IO) {
            DesktopCoverArtLoader.loadAmbientSync(artworkUri, targetSizePx)
        }
        if (prepared != null) {
            bitmap = prepared
        }
    }
    return bitmap
}
