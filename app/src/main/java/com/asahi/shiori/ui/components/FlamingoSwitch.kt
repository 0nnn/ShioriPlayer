package com.asahi.shiori.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.asahi.shiori.ui.theme.FlamingoTheme

@Composable
fun FlamingoSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    applyDisabledAlpha: Boolean = true
) {
    val colors = FlamingoTheme.colors
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var isDragging by remember { mutableStateOf(false) }
    var dragAccumX by remember { mutableFloatStateOf(0f) }
    val curChecked by rememberUpdatedState(checked)
    val curOnChange by rememberUpdatedState(onCheckedChange)

    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.switchTrackOn else colors.switchTrackOff,
        animationSpec = tween(durationMillis = 180),
        label = "flamingo_switch_track"
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (isPressed || isDragging) 28.dp else 24.dp,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
        label = "flamingo_switch_thumb_w"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) (48.dp - thumbWidth - 2.dp) else 2.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 500f),
        label = "flamingo_switch_thumb_x"
    )

    Box(
        modifier = modifier
            .then(if (!enabled && applyDisabledAlpha) Modifier.alpha(0.45f) else Modifier)
            .size(width = 48.dp, height = 28.dp)
            .clip(CircleShape)
            .background(trackColor)
            .then(
                if (onCheckedChange != null && enabled) {
                    Modifier.pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                isDragging = true
                                dragAccumX = 0f
                            },
                            onDragEnd = { isDragging = false },
                            onDragCancel = { isDragging = false },
                            onHorizontalDrag = { _, dragAmount ->
                                dragAccumX += dragAmount
                                val threshold = 18f
                                if (!curChecked && dragAccumX > threshold) {
                                    dragAccumX = 0f
                                    FlamingoHaptics.click(view, hapticEnabled)
                                    curOnChange?.invoke(true)
                                } else if (curChecked && dragAccumX < -threshold) {
                                    dragAccumX = 0f
                                    FlamingoHaptics.click(view, hapticEnabled)
                                    curOnChange?.invoke(false)
                                }
                            }
                        )
                    }
                } else {
                    Modifier
                }
            )
            .then(
                if (onCheckedChange != null) {
                    Modifier.toggleable(
                        value = checked,
                        enabled = enabled,
                        role = Role.Switch,
                        interactionSource = interactionSource,
                        indication = null,
                        onValueChange = { next ->
                            FlamingoHaptics.click(view, hapticEnabled)
                            onCheckedChange(next)
                        }
                    )
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(width = thumbWidth, height = 24.dp)
                .shadow(
                    elevation = 2.5.dp,
                    shape = CircleShape,
                    ambientColor = Color.Black.copy(alpha = 0.24f),
                    spotColor = Color.Black.copy(alpha = 0.26f)
                )
                .background(Color.White, CircleShape)
        )
    }
}
