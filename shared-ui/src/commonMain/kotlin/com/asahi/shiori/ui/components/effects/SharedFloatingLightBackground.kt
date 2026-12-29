package com.asahi.shiori.ui.components.effects

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.ShioriMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * Multiplatform offline-preblurred ambient floating-light backdrop shared across Android and Desktop.
 * Mirrors Android's `FloatingLightBackground`: pre-computes a 96x96 3x-saturated StackBlur(25)
 * bitmap once per track on IO, then gently drifts it with zero live per-frame GPU blur cost
 * (runs smoothly at 120Hz–600Hz).
 */
@Composable
fun SharedFloatingLightBackground(
    artworkUri: String?,
    isPlaying: Boolean,
    isVisible: Boolean,
    driftEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val primary = FlamingoTheme.colors.primary
    val ambientBitmap = rememberPlatformAmbientBitmap(
        artworkUri = artworkUri,
        targetSizePx = if (driftEnabled) 96 else 32
    )
    val fallbackBrush = remember(primary) {
        Brush.radialGradient(
            colors = listOf(
                primary.copy(alpha = 0.24f),
                Color(0xFF141822),
                Color(0xFF0A0C10)
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(fallbackBrush)
        )

        val scale = remember { Animatable(1.26f) }
        val offsetXFraction = remember { Animatable(0f) }
        val offsetYFraction = remember { Animatable(0f) }
        val animateMotion = driftEnabled && isPlaying && isVisible && ambientBitmap != null

        LaunchedEffect(animateMotion) {
            if (!animateMotion) return@LaunchedEffect
            val rng = Random.Default
            while (isActive) {
                val targetScale = 1.22f + rng.nextFloat() * 0.22f
                val maxShift = ((targetScale - 1f) * 0.42f).coerceAtMost(0.14f)
                val targetX = (rng.nextFloat() * 2f - 1f) * maxShift
                val targetY = (rng.nextFloat() * 2f - 1f) * maxShift
                val durationMs = 10_000 + rng.nextInt(4_500)
                val spec = tween<Float>(durationMillis = durationMs, easing = FastOutSlowInEasing)

                coroutineScope {
                    launch { scale.animateTo(targetScale, spec) }
                    launch { offsetXFraction.animateTo(targetX, spec) }
                    launch { offsetYFraction.animateTo(targetY, spec) }
                }
            }
        }

        Crossfade(
            targetState = ambientBitmap,
            animationSpec = ShioriMotion.lyricalTween(ShioriMotion.AMBIENT_BLEED_DURATION_MS),
            label = "shared_floating_light_crossfade",
            modifier = Modifier.fillMaxSize()
        ) { bmp ->
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Medium,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (driftEnabled) {
                                scaleX = scale.value
                                scaleY = scale.value
                                translationX = size.width * offsetXFraction.value
                                translationY = size.height * offsetYFraction.value
                            }
                        }
                )
            }
        }
    }
}

@Composable
internal expect fun rememberPlatformAmbientBitmap(
    artworkUri: String?,
    targetSizePx: Int
): ImageBitmap?
