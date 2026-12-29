package com.asahi.shiori.ui.components.effects

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Paint

/**
 * Additive light blending (`BlendMode.Plus`) for translucent NowPlaying controls.
 * Non-`@Composable` so it can be composed directly inside modifier chains without extra slots.
 */
fun Modifier.overlayEffect(): Modifier = this.drawWithCache {
    val overlayPaint = Paint().apply {
        blendMode = BlendMode.Plus
    }
    val rect = Rect(0f, 0f, size.width, size.height)
    onDrawWithContent {
        val canvas = drawContext.canvas
        canvas.saveLayer(rect, overlayPaint)
        drawContent()
        canvas.restore()
    }
}

/**
 * Cutout effect (`BlendMode.DstOut`). Pair with an ancestor using
 * `Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }`.
 */
fun Modifier.cutoutEffect(enabled: Boolean = true): Modifier =
    if (!enabled) this else this.drawWithCache {
        val cutoutPaint = Paint().apply {
            blendMode = BlendMode.DstOut
        }
        val rect = Rect(0f, 0f, size.width, size.height)
        onDrawWithContent {
            val canvas = drawContext.canvas
            canvas.saveLayer(rect, cutoutPaint)
            drawContent()
            canvas.restore()
        }
    }
