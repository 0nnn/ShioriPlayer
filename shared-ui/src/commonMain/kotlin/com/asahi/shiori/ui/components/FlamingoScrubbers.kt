package com.asahi.shiori.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.ShioriMotion

/**
 * Pure seek geometry helper shared by scrubbers and unit tests.
 */
object ScrubberMath {
    fun fractionForOffset(xPx: Float, widthPx: Float): Float {
        if (widthPx <= 0f || !xPx.isFinite()) return 0f
        return (xPx / widthPx).coerceIn(0f, 1f)
    }

    fun positionMsForFraction(fraction: Float, durationMs: Long): Long {
        if (durationMs <= 0L) return 0L
        return (fraction.coerceIn(0f, 1f) * durationMs.toFloat()).toLong().coerceIn(0L, durationMs)
    }
}

/**
 * Tactile Flamingo pill progress bar (6dp resting -> 10dp hovered/dragged).
 * Smoothly previews progress during drag and commits [onSeekCommit] only on pointer release.
 */
@Composable
fun FlamingoPillScrubber(
    fraction: Float,
    enabled: Boolean,
    onPreviewFraction: (Float) -> Unit,
    onSeekCommit: (Float) -> Unit,
    onDragStateChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    restingHeight: Dp = 6.dp,
    activeHeight: Dp = 10.dp,
    touchHeight: Dp = 24.dp,
    activeColor: Color = FlamingoTheme.colors.primary,
    trackColor: Color = FlamingoTheme.colors.controlTrackInactive,
    alignBottom: Boolean = false
) {
    val hoverSource = remember { MutableInteractionSource() }
    val isHovered by hoverSource.collectIsHoveredAsState()
    var isDragging by remember { mutableStateOf(false) }
    var draftFraction by remember { mutableFloatStateOf(fraction.coerceIn(0f, 1f)) }

    val curOnPreview by rememberUpdatedState(onPreviewFraction)
    val curOnCommit by rememberUpdatedState(onSeekCommit)
    val curOnDragChange by rememberUpdatedState(onDragStateChange)
    val curEnabled by rememberUpdatedState(enabled)

    val displayedFraction = (if (isDragging) draftFraction else fraction).coerceIn(0f, 1f)
    val barHeight by animateDpAsState(
        targetValue = if (isDragging || isHovered) activeHeight else restingHeight,
        animationSpec = ShioriMotion.microSpring(),
        label = "flamingo_scrubber_height"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(touchHeight)
            .hoverable(hoverSource, enabled = enabled)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!curEnabled) return@awaitEachGesture
                    val widthPx = size.width.toFloat()
                    isDragging = true
                    curOnDragChange(true)
                    draftFraction = ScrubberMath.fractionForOffset(down.position.x, widthPx)
                    curOnPreview(draftFraction)
                    down.consume()

                    var committed = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            draftFraction = ScrubberMath.fractionForOffset(change.position.x, widthPx)
                            curOnPreview(draftFraction)
                            change.consume()
                            if (change.changedToUpIgnoreConsumed()) {
                                committed = true
                                isDragging = false
                                curOnDragChange(false)
                                curOnCommit(draftFraction)
                                break
                            }
                        }
                    } finally {
                        if (!committed && isDragging) {
                            isDragging = false
                            curOnDragChange(false)
                        }
                    }
                }
            },
        contentAlignment = if (alignBottom) Alignment.BottomCenter else Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
        ) {
            val radius = size.height / 2f
            val corner = CornerRadius(radius, radius)
            if (trackColor.alpha > 0f) {
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = corner
                )
            }
            val fillW = (size.width * displayedFraction).coerceIn(0f, size.width)
            if (fillW > 0.5f) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset.Zero,
                    size = Size(fillW, size.height),
                    cornerRadius = corner
                )
            }
        }
    }
}

/**
 * Hairline silk-thread scrubber anchored along the bottom of the floating MiniPlayer capsule.
 * Expands gracefully from 2.5dp to 5dp on hover/drag with zero heavy track chrome.
 */
@Composable
fun FlamingoSilkScrubber(
    fraction: Float,
    enabled: Boolean,
    onPreviewFraction: (Float) -> Unit,
    onSeekCommit: (Float) -> Unit,
    onDragStateChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    FlamingoPillScrubber(
        fraction = fraction,
        enabled = enabled,
        onPreviewFraction = onPreviewFraction,
        onSeekCommit = onSeekCommit,
        onDragStateChange = onDragStateChange,
        restingHeight = 2.5.dp,
        activeHeight = 5.dp,
        touchHeight = 14.dp,
        activeColor = colors.primary,
        trackColor = colors.onBackground.copy(alpha = if (colors.isDark) 0.10f else 0.08f),
        alignBottom = true,
        modifier = modifier
    )
}
