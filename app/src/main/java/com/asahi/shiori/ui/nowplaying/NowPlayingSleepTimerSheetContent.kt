package com.asahi.shiori.ui.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.R
import com.asahi.shiori.playback.SleepTimerPhase
import com.asahi.shiori.playback.SleepTimerPresets
import com.asahi.shiori.playback.SleepTimerState
import com.asahi.shiori.ui.components.FlamingoHaptics
import com.asahi.shiori.ui.components.LocalHapticEnabled
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Scheme-B portrait More-sheet subpage: horizontal knurled watch-crown ratchet wheel + 4 quick chips.
 * Minimal numeric copy with zero verbose prose.
 */
@Composable
internal fun MoreMenuSleepTimerContent(
    sleepTimerState: SleepTimerState,
    onStartSleepTimer: (Int) -> Unit,
    onCancelSleepTimer: () -> Unit,
    onDismiss: () -> Unit
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val hapticEnabled = LocalHapticEnabled.current
    val scope = rememberCoroutineScope()

    val presets = SleepTimerPresets.MINUTES
    val initialIndex = remember(sleepTimerState.phase, sleepTimerState.totalDurationMs) {
        if (sleepTimerState.isActive && sleepTimerState.totalDurationMs > 0L) {
            SleepTimerMath.nearestPresetIndex((sleepTimerState.totalDurationMs / 60_000L).toInt(), presets)
        } else {
            SleepTimerMath.nearestPresetIndex(SleepTimerPresets.DEFAULT_MINUTES, presets)
        }
    }

    var selectedIdx by remember { mutableIntStateOf(initialIndex) }
    var userEditedDial by remember { mutableStateOf(false) }
    val visualIdxAnim = remember { Animatable(initialIndex.toFloat()) }

    LaunchedEffect(selectedIdx) {
        if (abs(visualIdxAnim.value - selectedIdx.toFloat()) > 0.01f) {
            visualIdxAnim.animateTo(
                targetValue = selectedIdx.toFloat(),
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 460f)
            )
        }
    }

    val waitEndLabel = stringResource(id = R.string.sleep_timer_wait_track_end_short)
    val readoutText = when {
        userEditedDial || !sleepTimerState.isActive -> "${presets[selectedIdx]} min"
        sleepTimerState.phase == SleepTimerPhase.WAITING_TRACK_END -> waitEndLabel
        else -> SleepTimerMath.formatRemainingCompact(sleepTimerState.remainingMs)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = readoutText,
            style = TextStyle(
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
                letterSpacing = (-0.3).sp,
                color = Color.White.copy(alpha = 0.96f)
            )
        )

        // Horizontal knurled watch-crown ratchet wheel
        val pxPerStep = with(density) { 46.dp.toPx() }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.05f))
                .border(
                    width = 0.6.dp,
                    color = Color.White.copy(alpha = 0.11f),
                    shape = RoundedCornerShape(12.dp)
                )
                .pointerInput(presets, pxPerStep) {
                    var dragAccum = 0f
                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragAccum = visualIdxAnim.value
                            userEditedDial = true
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            // Natural crown drag: dragging left advances time, dragging right decreases
                            dragAccum = (dragAccum - dragAmount / pxPerStep)
                                .coerceIn(0f, presets.lastIndex.toFloat())
                            scope.launch { visualIdxAnim.snapTo(dragAccum) }
                            val snapped = dragAccum.roundToInt().coerceIn(0, presets.lastIndex)
                            if (snapped != selectedIdx) {
                                selectedIdx = snapped
                                FlamingoHaptics.tick(view, hapticEnabled)
                            }
                        },
                        onDragEnd = {
                            scope.launch {
                                visualIdxAnim.animateTo(
                                    targetValue = selectedIdx.toFloat(),
                                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 500f)
                                )
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                visualIdxAnim.animateTo(
                                    targetValue = selectedIdx.toFloat(),
                                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 500f)
                                )
                            }
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val centerX = w * 0.5f
                val ticksCenterY = h * 0.58f
                val visualPos = visualIdxAnim.value
                val norm = (visualPos / presets.lastIndex.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

                // Top hairline tension progress bar
                val barPad = 16.dp.toPx()
                val barY = 14.dp.toPx()
                val barW = (w - barPad * 2f).coerceAtLeast(1f)
                drawLine(
                    color = Color.White.copy(alpha = 0.14f),
                    start = Offset(barPad, barY),
                    end = Offset(barPad + barW, barY),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.84f),
                    start = Offset(barPad, barY),
                    end = Offset(barPad + barW * norm, barY),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )

                // Knurled crown ticks (4 subdivisions per step)
                val subDiv = 4
                val totalSub = presets.lastIndex * subDiv
                val majorHalfH = 14.dp.toPx()
                val minorHalfH = 6.5.dp.toPx()
                for (i in 0..totalSub) {
                    val stepPos = i.toFloat() / subDiv.toFloat()
                    val x = centerX + (stepPos - visualPos) * pxPerStep
                    if (x < 6.dp.toPx() || x > w - 6.dp.toPx()) continue
                    val distNorm = (abs(x - centerX) / (w * 0.5f)).coerceIn(0f, 1f)
                    val edgeFade = (1f - distNorm * 1.05f).coerceIn(0.06f, 1f)
                    val isMajor = i % subDiv == 0
                    val halfH = if (isMajor) majorHalfH else minorHalfH
                    drawLine(
                        color = Color.White.copy(alpha = edgeFade * if (isMajor) 0.84f else 0.34f),
                        start = Offset(x, ticksCenterY - halfH),
                        end = Offset(x, ticksCenterY + halfH),
                        strokeWidth = (if (isMajor) 1.5.dp else 1.dp).toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Centered precision hairline needle
                drawLine(
                    color = Color.White,
                    start = Offset(centerX, ticksCenterY - 19.dp.toPx()),
                    end = Offset(centerX, ticksCenterY + 19.dp.toPx()),
                    strokeWidth = 2.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        // 4 quick duration chips (15m / 30m / 45m / 60m)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (mins in SleepTimerPresets.QUICK_CHIPS_MINUTES) {
                val idx = presets.indexOf(mins)
                val isSelected = idx == selectedIdx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color.White.copy(alpha = if (isSelected) 0.24f else 0.11f))
                        .border(
                            width = 0.5.dp,
                            color = Color.White.copy(alpha = if (isSelected) 0.36f else 0.15f),
                            shape = RoundedCornerShape(9.dp)
                        )
                        .clickable {
                            if (idx >= 0) {
                                selectedIdx = idx
                                userEditedDial = true
                                FlamingoHaptics.tick(view, hapticEnabled)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${mins}m",
                        style = TextStyle(
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                            color = Color.White.copy(alpha = if (isSelected) 0.98f else 0.82f)
                        )
                    )
                }
            }
        }

        // Action row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (sleepTimerState.isActive) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color.White.copy(alpha = 0.11f))
                        .border(
                            width = 0.5.dp,
                            color = Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(9.dp)
                        )
                        .clickable {
                            FlamingoHaptics.click(view, hapticEnabled)
                            onCancelSleepTimer()
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(id = R.string.sleep_timer_cancel_short),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.86f)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color.White.copy(alpha = 0.90f))
                    .clickable {
                        FlamingoHaptics.click(view, hapticEnabled)
                        onStartSleepTimer(presets[selectedIdx])
                        onDismiss()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(
                        id = if (sleepTimerState.isActive) {
                            R.string.sleep_timer_update_short
                        } else {
                            R.string.sleep_timer_start_short
                        }
                    ),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF17171E)
                )
            }
        }
    }
}
