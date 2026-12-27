package com.asahi.shiori.ui.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.ui.components.CoverQuality
import com.asahi.shiori.ui.components.FlamingoCoverImage
import com.asahi.shiori.ui.components.FlamingoHaptics
import com.asahi.shiori.ui.components.LocalBarBlurEnabled
import com.asahi.shiori.ui.components.LocalHapticEnabled
import com.asahi.shiori.ui.theme.FlamingoTheme
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlin.math.abs

@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun MiniPlayerBar(
    track: Track,
    isPlaying: Boolean,
    hazeState: HazeState,
    expandProgress: Float,
    onExpand: () -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val barBlurEnabled = LocalBarBlurEnabled.current
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current

    val currentOnExpand by rememberUpdatedState(onExpand)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragDelta by rememberUpdatedState(onDragDelta)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    val currentExpandProgress by rememberUpdatedState(expandProgress)
    var barCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(62.dp)
            .onGloballyPositioned { barCoordinates = it }
            .background(colors.cardBackground)
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val coords = barCoordinates
                    val downWinY = coords?.takeIf { it.isAttached }?.localToWindow(down.position)?.y
                        ?: down.position.y
                    var lastWinY = downWinY
                    var dragging = false
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, androidx.compose.ui.geometry.Offset(0f, downWinY))

                    var completed = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            val curWinY = barCoordinates?.takeIf { it.isAttached }
                                ?.localToWindow(change.position)?.y ?: change.position.y

                            if (change.changedToUpIgnoreConsumed()) {
                                if (dragging) {
                                    change.consume()
                                    completed = true
                                    currentOnDragEnd(tracker.calculateVelocity().y)
                                }
                                break
                            }

                            if (change.isConsumed && !dragging) {
                                break
                            }

                            val totalDy = curWinY - downWinY
                            if (!dragging && totalDy < -touchSlop && abs(totalDy) > abs(change.position.x - down.position.x)) {
                                dragging = true
                                currentOnDragStart()
                            }
                            if (dragging) {
                                change.consume()
                                val dy = curWinY - lastWinY
                                tracker.addPosition(change.uptimeMillis, androidx.compose.ui.geometry.Offset(0f, curWinY))
                                if (dy != 0f) {
                                    currentOnDragDelta(dy)
                                }
                            }
                            lastWinY = curWinY
                        }
                    } finally {
                        if (dragging && !completed) {
                            currentOnDragEnd(0f)
                        }
                    }
                }
            }
            .clickable(
                enabled = currentExpandProgress < 0.15f,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { currentOnExpand() }
            )
    ) {
        AnimatedVisibility(
            visible = barBlurEnabled && expandProgress < 0.02f,
            enter = fadeIn(tween(100)),
            exit = fadeOut(tween(100)),
            modifier = Modifier.fillMaxSize()
        ) {
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeEffect(
                        state = hazeState,
                        style = HazeMaterials.regular(colors.cardBackground).copy(blurRadius = 40.dp)
                    )
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 9.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Apple Music–style: soft-cornered artwork with a gentle lift
            FlamingoCoverImage(
                uri = track.artworkUri,
                cornerRadius = 8.dp,
                quality = CoverQuality.THUMB,
                shadowAlpha = 0.18f,
                modifier = Modifier.size(44.dp)
            )
            // Restrained two-level type hierarchy: title + muted artist
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp, end = 8.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = track.title,
                    fontSize = 15.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.15).sp,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (track.artist.isNotBlank()) {
                    Text(
                        text = track.artist,
                        fontSize = 12.5.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.Normal,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                modifier = Modifier.padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clickable(
                            enabled = currentExpandProgress < 0.15f,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = false)
                        ) {
                            FlamingoHaptics.click(view, hapticEnabled)
                            onTogglePlayPause()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = isPlaying,
                        transitionSpec = {
                            (scaleIn(initialScale = 0.3f) + fadeIn()) togetherWith
                                (scaleOut(targetScale = 0.3f) + fadeOut())
                        },
                        label = "mini_player_play_pause"
                    ) { playing ->
                        Icon(
                            painter = painterResource(
                                id = if (playing) {
                                    R.drawable.ic_nowplaying_mp_pause
                                } else {
                                    R.drawable.ic_nowplaying_mp_play
                                }
                            ),
                            contentDescription = stringResource(
                                id = if (playing) R.string.action_pause else R.string.action_play
                            ),
                            tint = colors.onBackground,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Spacer(modifier = Modifier.width(16.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clickable(
                            enabled = currentExpandProgress < 0.15f,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = false)
                        ) {
                            FlamingoHaptics.click(view, hapticEnabled)
                            onNext()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_nowplaying_mp_fforward),
                        contentDescription = stringResource(id = R.string.action_next),
                        tint = colors.onBackground,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
