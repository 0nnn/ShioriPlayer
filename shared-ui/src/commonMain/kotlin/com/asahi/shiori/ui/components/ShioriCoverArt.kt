package com.asahi.shiori.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme

/**
 * Multiplatform cover artwork component:
 * - Android (`content://` & `file://`): Coil3 `AsyncImage`.
 * - Desktop (`file:` URIs & native Windows/Linux paths): native Skiko decoder with LRU cache.
 */
@Composable
fun ShioriCoverArt(
    artworkUri: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    shape: Shape? = null,
    placeholderIcon: ImageVector = ShioriIcons.MusicNote,
    placeholderIconSize: Dp = 24.dp,
    showHairlineBorder: Boolean = true
) {
    val colors = FlamingoTheme.colors
    val effectiveShape = shape ?: remember(cornerRadius) { FlamingoRoundedCornerShape(cornerRadius) }
    val borderColor = if (colors.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f)

    Box(
        modifier = modifier
            .clip(effectiveShape)
            .background(colors.surfaceElevated, effectiveShape)
            .then(
                if (showHairlineBorder) {
                    Modifier.hairlineBorder(shape = effectiveShape, color = borderColor)
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = placeholderIcon,
            contentDescription = null,
            tint = colors.textSecondary.copy(alpha = 0.55f),
            modifier = Modifier.size(placeholderIconSize)
        )
        if (!artworkUri.isNullOrBlank()) {
            PlatformCoverArtworkImage(
                artworkUri = artworkUri,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
internal expect fun PlatformCoverArtworkImage(
    artworkUri: String,
    contentDescription: String?,
    modifier: Modifier = Modifier
)
