package com.asahi.shiori.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

fun Modifier.hairlineBorder(
    shape: Shape,
    color: Color = Color.Gray.copy(alpha = 0.12f),
    overlayColor: Color = Color.Gray.copy(alpha = 0.45f),
    strokeWidth: Dp = 1.dp
): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val stroke = Stroke(width = strokeWidth.toPx())
    onDrawWithContent {
        drawContent()
        drawOutline(
            outline = outline,
            color = color,
            style = stroke
        )
        drawOutline(
            outline = outline,
            color = overlayColor,
            style = stroke,
            blendMode = BlendMode.Overlay
        )
    }
}
