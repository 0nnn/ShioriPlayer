package com.asahi.shiori.ui.components.effects

import android.graphics.BlurMaskFilter
import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class ShadowType(
    val blur: Dp,
    val offsetYFraction: Float,
    val offsetXFraction: Float,
    val areaWeight: Float
) {
    Large(24.dp, 0.08f, 0f, 0.94f),
    Medium(28.dp, 0.08f, 0f, 0.94f),
    Small(24.dp, 0.11f, 0f, 0.94f)
}

/**
 * Squircle-accurate soft drop shadow matching original Flamingo `DropShadow.kt`.
 * Uses `BlurMaskFilter` on API 28+ hardware canvases, falling back to a subtle
 * soft tint outline on API 27 where hardware `BlurMaskFilter` renders unblurred.
 */
fun Modifier.flamingoDropShadow(
    shape: Shape,
    shadowAlpha: Float,
    shadowType: ShadowType = ShadowType.Large,
    overlay: Boolean = false
): Modifier = if (shadowAlpha <= 0f) {
    this
} else {
    drawWithCache {
        val shadowSize = Size(
            width = size.width * shadowType.areaWeight,
            height = size.height * shadowType.areaWeight
        )
        val shadowOutline = shape.createOutline(shadowSize, layoutDirection, this)
        val blurPx = shadowType.blur.toPx().coerceAtLeast(0.5f)
        val offsetX = shadowType.offsetXFraction * size.width + (size.width * (1f - shadowType.areaWeight)) / 2f
        val offsetY = shadowType.offsetYFraction * size.height + (size.height * (1f - shadowType.areaWeight)) / 2f

        val supportsHwBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        val paint = Paint().apply {
            color = Color.Black.copy(alpha = if (supportsHwBlur) shadowAlpha else shadowAlpha * 0.25f)
            if (overlay) {
                blendMode = BlendMode.Overlay
            }
            if (supportsHwBlur) {
                asFrameworkPaint().maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
            }
        }

        onDrawBehind {
            val canvas = drawContext.canvas
            canvas.save()
            canvas.translate(offsetX, offsetY)
            canvas.drawOutline(shadowOutline, paint)
            canvas.restore()
        }
    }
}
