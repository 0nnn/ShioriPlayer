package com.asahi.shiori.ui.components

import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.request.error
import coil3.request.fallback
import coil3.request.placeholder
import coil3.size.Precision
import com.asahi.shiori.R
import com.asahi.shiori.ui.components.effects.ShadowType
import com.asahi.shiori.ui.components.effects.flamingoDropShadow
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape

enum class CoverQuality(val sizePx: Int) {
    THUMB(128),
    MEDIUM(400),
    FULL(1024)
}

@Composable
fun FlamingoCoverImage(
    uri: Uri?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    cornerRadius: Dp = 10.dp,
    shape: Shape? = null,
    quality: CoverQuality = CoverQuality.MEDIUM,
    shadowAlpha: Float = 0f,
    shadowType: ShadowType = ShadowType.Large,
    shadowOverlay: Boolean = false,
    showHairlineBorder: Boolean = true,
    @DrawableRes placeholderRes: Int = R.drawable.placeholder_music_default_artwork
) {
    val context = LocalContext.current
    val defaultShape = remember(cornerRadius) { FlamingoRoundedCornerShape(cornerRadius) }
    val effectiveShape = shape ?: defaultShape
    val cacheKey = uri?.let { "${it}_${quality.name}" }
    val request = remember(context, uri, quality, placeholderRes) {
        ImageRequest.Builder(context)
            .data(uri)
            .apply {
                if (quality == CoverQuality.FULL) {
                    precision(Precision.EXACT)
                    size(quality.sizePx)
                } else {
                    precision(Precision.INEXACT)
                    size(quality.sizePx)
                }
            }
            .placeholderMemoryCacheKey(cacheKey)
            .memoryCacheKey(cacheKey)
            .diskCacheKey(cacheKey)
            .allowHardware(true)
            .crossfade(true)
            .placeholder(placeholderRes)
            .error(placeholderRes)
            .fallback(placeholderRes)
            .build()
    }

    Box(
        modifier = modifier
            .then(
                if (shadowAlpha > 0f) {
                    Modifier.flamingoDropShadow(
                        shape = effectiveShape,
                        shadowAlpha = shadowAlpha,
                        shadowType = shadowType,
                        overlay = shadowOverlay
                    )
                } else {
                    Modifier
                }
            )
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                clip = true
                this.shape = effectiveShape
            }
            .then(if (showHairlineBorder) Modifier.hairlineBorder(effectiveShape) else Modifier)
    ) {
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}
