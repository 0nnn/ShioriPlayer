package com.asahi.shiori.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.model.AudioQuality
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme

/**
 * Multiplatform Shiori audio-quality pill badge matching Android's MusicQualityIndicator.
 */
@Composable
fun ShioriQualityBadge(
    quality: AudioQuality,
    onDarkSurface: Boolean = false,
    modifier: Modifier = Modifier
) {
    val strings = LocalShioriStrings.current
    val colors = FlamingoTheme.colors
    val label = when {
        quality.isHiRes -> strings.qualityHiRes
        quality.isLossless -> strings.qualityLossless
        else -> return
    }
    val bg = if (onDarkSurface) {
        Color.White.copy(alpha = 0.14f)
    } else {
        colors.primary.copy(alpha = if (colors.isDark) 0.18f else 0.10f)
    }
    val fg = if (onDarkSurface) Color.White.copy(alpha = 0.88f) else colors.primary

    Row(
        modifier = modifier
            .height(22.dp)
            .clip(FlamingoRoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Canvas(modifier = Modifier.width(12.dp).height(10.dp)) {
            val heights = floatArrayOf(0.45f, 0.95f, 0.65f, 0.90f, 0.40f)
            val step = size.width / (heights.size - 1)
            val centerY = size.height / 2f
            heights.forEachIndexed { idx, ratio ->
                val x = idx * step
                val half = (size.height * ratio) / 2f
                drawLine(
                    color = fg,
                    start = Offset(x, centerY - half),
                    end = Offset(x, centerY + half),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 11.sp,
            color = fg
        )
    }
}

/**
 * Authentic Flamingo / Apple Music bold rounded Play & Shuffle hero action button.
 */
@Composable
fun FlamingoHeroActionButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    val shape = remember { FlamingoRoundedCornerShape(12.dp) }
    val bg = if (hovered) {
        colors.onBackground.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
    } else {
        colors.surfaceElevated
    }

    Box(
        modifier = modifier
            .height(46.dp)
            .clip(shape)
            .background(bg, shape)
            .hoverable(hoverSource)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(19.dp)
            )
            Text(
                text = label,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
                maxLines = 1
            )
        }
    }
}
