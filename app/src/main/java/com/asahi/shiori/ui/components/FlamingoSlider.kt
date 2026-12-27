package com.asahi.shiori.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.R
import com.asahi.shiori.ui.theme.FlamingoTheme
import kotlin.math.abs

/**
 * Unified Apple Music / Flamingo slider with:
 * - horizontal touch-slop gating so vertical list scrolling is never hijacked
 * - continuous local drag state so quantized callbacks never lock the thumb
 * - `rememberUpdatedState` callbacks & cancel-safe finish handling
 */
@Composable
fun FlamingoSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    activeTrackColor: Color = FlamingoTheme.colors.primary,
    inactiveTrackColor: Color = FlamingoTheme.colors.controlTrackInactive,
    applyDisabledAlpha: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null
) {
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val externalFraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(externalFraction) }
    val displayFraction = if (isDragging) dragFraction else externalFraction

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val currentStart by rememberUpdatedState(valueRange.start)
    val currentSpan by rememberUpdatedState(span)

    val thumbRadius by animateDpAsState(
        targetValue = if (isDragging) 12.5.dp else 11.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "flamingo_slider_thumb"
    )

    Box(
        modifier = modifier
            .then(if (!enabled && applyDisabledAlpha) Modifier.alpha(0.42f) else Modifier)
            .fillMaxWidth()
            .height(34.dp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val padPx = 13.dp.toPx()
                val touchSlop = viewConfiguration.touchSlop

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPos = down.position
                    var lockedHorizontal = false
                    var cancelledByVertical = false
                    var completedNaturally = false

                    fun computeFraction(x: Float): Float {
                        val trackW = (size.width - padPx * 2f).coerceAtLeast(1f)
                        return ((x - padPx) / trackW).coerceIn(0f, 1f)
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: break
                            if (!change.pressed) {
                                if (!lockedHorizontal && !cancelledByVertical) {
                                    // Quick tap on track: jump cleanly to tapped value
                                    val frac = computeFraction(change.position.x)
                                    dragFraction = frac
                                    currentOnValueChange(currentStart + frac * currentSpan)
                                    completedNaturally = true
                                } else if (lockedHorizontal) {
                                    completedNaturally = true
                                }
                                change.consume()
                                break
                            }
                            if (change.isConsumed) {
                                break
                            }
                            val dx = change.position.x - downPos.x
                            val dy = change.position.y - downPos.y
                            if (!lockedHorizontal) {
                                if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                                    // Yield immediately to parent vertical scrolling
                                    cancelledByVertical = true
                                    break
                                }
                                if (abs(dx) > touchSlop) {
                                    lockedHorizontal = true
                                    isDragging = true
                                    down.consume()
                                } else {
                                    continue
                                }
                            }
                            change.consume()
                            val frac = computeFraction(change.position.x)
                            dragFraction = frac
                            currentOnValueChange(currentStart + frac * currentSpan)
                        }
                    } finally {
                        if (isDragging) {
                            isDragging = false
                        }
                        if (completedNaturally) {
                            currentOnFinished?.invoke()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
        ) {
            val padPx = 13.dp.toPx()
            val startX = padPx
            val endX = (size.width - padPx).coerceAtLeast(startX)
            val cy = size.height * 0.5f
            val trackStroke = 4.5.dp.toPx()
            val thumbX = startX + (endX - startX) * displayFraction

            drawLine(
                color = inactiveTrackColor,
                start = Offset(startX, cy),
                end = Offset(endX, cy),
                strokeWidth = trackStroke,
                cap = StrokeCap.Round
            )
            if (thumbX > startX) {
                drawLine(
                    color = activeTrackColor,
                    start = Offset(startX, cy),
                    end = Offset(thumbX, cy),
                    strokeWidth = trackStroke,
                    cap = StrokeCap.Round
                )
            }

            val r = thumbRadius.toPx()
            drawCircle(
                color = Color.Black.copy(alpha = 0.14f),
                radius = r + 1.5.dp.toPx(),
                center = Offset(thumbX, cy + 1.5.dp.toPx())
            )
            drawCircle(
                color = Color.Black.copy(alpha = 0.08f),
                radius = r + 0.6.dp.toPx(),
                center = Offset(thumbX, cy + 0.5.dp.toPx())
            )
            drawCircle(
                color = Color.White,
                radius = r,
                center = Offset(thumbX, cy)
            )
            // Hairline border keeps white thumb legible on white Light-mode cards
            drawCircle(
                color = Color.Black.copy(alpha = 0.10f),
                radius = r,
                center = Offset(thumbX, cy),
                style = Stroke(width = 0.5.dp.toPx())
            )
        }
    }
}

@Composable
fun FlamingoStepperSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    stepAmount: Float = 1f,
    enabled: Boolean = true
) {
    val colors = FlamingoTheme.colors
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current
    val canDecrease = enabled && value > valueRange.start
    val canIncrease = enabled && value < valueRange.endInclusive

    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clickable(
                    enabled = canDecrease,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    FlamingoHaptics.tick(view, hapticEnabled)
                    onValueChange((value - stepAmount).coerceIn(valueRange.start, valueRange.endInclusive))
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_tips_minus),
                contentDescription = "Decrease",
                tint = colors.textSecondary,
                modifier = Modifier
                    .size(13.dp)
                    .alpha(if (canDecrease) 0.9f else 0.35f)
            )
        }

        FlamingoSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = enabled,
            applyDisabledAlpha = false,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp)
        )

        Box(
            modifier = Modifier
                .size(36.dp)
                .clickable(
                    enabled = canIncrease,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    FlamingoHaptics.tick(view, hapticEnabled)
                    onValueChange((value + stepAmount).coerceIn(valueRange.start, valueRange.endInclusive))
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_tips_plus),
                contentDescription = "Increase",
                tint = colors.textSecondary,
                modifier = Modifier
                    .size(14.dp)
                    .alpha(if (canIncrease) 0.9f else 0.35f)
            )
        }
    }
}

@Composable
fun FlamingoValueSlider(
    title: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    onValueClick: (() -> Unit)? = null
) {
    val colors = FlamingoTheme.colors
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontSize = 16.sp,
                color = colors.onBackground,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueText,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (onValueClick != null && enabled) colors.primary else colors.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .then(
                        if (onValueClick != null && enabled) {
                            Modifier.clickable {
                                FlamingoHaptics.click(view, hapticEnabled)
                                onValueClick()
                            }
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        FlamingoSlider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            enabled = enabled,
            applyDisabledAlpha = false,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}
