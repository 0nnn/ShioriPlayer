package com.asahi.shiori.ui.lyrics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

@Composable
fun InterludeDots(
    visible: Boolean,
    progressProvider: () -> Float,
    color: Color = Color.White,
    alignEnd: Boolean = false,
    isPlaying: Boolean = true,
    modifier: Modifier = Modifier
) {
    val origin = if (alignEnd) TransformOrigin(1f, 0.25f) else TransformOrigin(0f, 0.25f)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(420, easing = FastOutSlowInEasing)) +
            expandVertically(tween(320, easing = FastOutSlowInEasing)) +
            scaleIn(
                initialScale = 0.86f,
                transformOrigin = origin,
                animationSpec = tween(420, easing = FastOutSlowInEasing)
            ),
        exit = fadeOut(tween(280, easing = FastOutSlowInEasing)) +
            shrinkVertically(tween(280, easing = FastOutSlowInEasing)) +
            scaleOut(
                targetScale = 0.86f,
                transformOrigin = origin,
                animationSpec = tween(280, easing = FastOutSlowInEasing)
            ),
        modifier = modifier
    ) {
        val scale = if (isPlaying) {
            val infiniteTransition = rememberInfiniteTransition(label = "interlude_breathe")
            val animatedScale by infiniteTransition.animateFloat(
                initialValue = 0.96f,
                targetValue = 1.06f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1600, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "interlude_scale"
            )
            animatedScale
        } else {
            1f
        }

        Box(
            modifier = Modifier
                .padding(top = 8.dp, bottom = 10.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = if (alignEnd) TransformOrigin(1f, 0.5f) else TransformOrigin(0f, 0.5f)
                },
            contentAlignment = if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            // Single Canvas reading progressProvider inside draw scope (zero recompositions per frame)
            Canvas(modifier = Modifier.size(width = 51.dp, height = 11.dp)) {
                val p = progressProvider().coerceIn(0f, 1f)
                val radius = 5.5.dp.toPx()
                val gap = 9.dp.toPx()
                val cy = size.height * 0.5f
                for (i in 0 until 3) {
                    val start = i / 3f
                    val local = ((p - start) * 3f).coerceIn(0f, 1f)
                    val dotAlpha = 0.28f + 0.67f * local
                    val cx = radius + i * (radius * 2f + gap)
                    drawCircle(
                        color = color.copy(alpha = dotAlpha),
                        radius = radius,
                        center = Offset(cx, cy)
                    )
                }
            }
        }
    }
}
