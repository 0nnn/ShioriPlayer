package com.asahi.shiori.ui.nowplaying

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot

private enum class ScrubberGesturePhase {
    PENDING,
    TAP,
    SCRUBBING,
    ARMED,
    ARC_PICKER,
    IGNORED
}

@Composable
internal fun VerticalProgressScrubber(
    displayFraction: Float,
    currentAnchorFraction: Float,
    isPlaying: Boolean,
    isDragging: Boolean,
    isArmed: Boolean,
    hideStraightRail: Boolean,
    isSnappedToCurrent: Boolean,
    rootWindowOrigin: Offset,
    onScrubberPositioned: (windowOrigin: Offset, sizePx: Size) -> Unit,
    onQuickTap: () -> Unit,
    onArmStart: () -> Unit,
    onArmEnd: () -> Unit,
    onArcStart: (fingerInRoot: Offset) -> Unit,
    onArcMove: (fingerInRoot: Offset) -> Unit,
    onArcEnd: () -> Unit,
    onArcCancel: () -> Unit,
    onDragStart: (rawFraction: Float, trackHeightPx: Float) -> Unit,
    onDragMove: (rawFraction: Float, trackHeightPx: Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    coverMorphState: OrientationCoverMorphState? = null,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val headroomDp = 4.dp
    val headroomPx = with(density) { headroomDp.toPx() }
    val pausedPillHeightPx = with(density) { VerticalScrubDetent.PAUSED_PILL_HEIGHT_DP.dp.toPx() }
    val arcEnterPx = with(density) { 22.dp.toPx() }
    val exclusionMaxHeightPx = with(density) { 200.dp.toPx() }
    val touchSlopPx = viewConfig.touchSlop
    var trackHeightPxState by remember { mutableFloatStateOf(0f) }
    var scrubberWindowOriginState by remember { mutableStateOf(Offset.Zero) }

    val pausedScale = VerticalScrubDetent.computePausedLengthScale(
        nominalHeightPx = (trackHeightPxState - headroomPx * 2f).coerceAtLeast(1f),
        pausedPillHeightPx = pausedPillHeightPx,
        minHeightPx = with(density) { 12.dp.toPx() }
    )
    val targetLengthScale = VerticalScrubDetent.resolveTargetLengthScale(
        isPlaying = isPlaying,
        isDragging = isDragging,
        pausedLengthScale = pausedScale,
        isArmed = isArmed
    )
    val lengthScale by animateFloatAsState(
        targetValue = targetLengthScale,
        animationSpec = when {
            isArmed -> spring(dampingRatio = 0.76f, stiffness = 360f, visibilityThreshold = 0.0005f)
            isDragging -> spring(dampingRatio = 0.85f, stiffness = 380f, visibilityThreshold = 0.0005f)
            isPlaying -> spring(dampingRatio = 0.80f, stiffness = 215f, visibilityThreshold = 0.0005f)
            else -> spring(dampingRatio = 0.94f, stiffness = 240f, visibilityThreshold = 0.0005f)
        },
        label = "v_scrubber_length_scale"
    )
    val activeWidth by animateDpAsState(
        targetValue = when {
            isDragging -> 10.dp
            isArmed -> 8.dp
            isPlaying -> 5.dp
            else -> 6.dp
        },
        animationSpec = if (isDragging || isArmed) {
            spring(dampingRatio = 0.76f, stiffness = 420f)
        } else {
            spring(dampingRatio = 0.82f, stiffness = 300f)
        },
        label = "v_scrubber_width"
    )

    val fractionAnim = remember { Animatable(displayFraction.coerceIn(0f, 1f)) }
    LaunchedEffect(displayFraction, isDragging, isSnappedToCurrent) {
        val target = displayFraction.coerceIn(0f, 1f)
        val dist = abs(target - fractionAnim.value)
        when {
            isDragging -> {
                val spec = if (isSnappedToCurrent) {
                    spring<Float>(dampingRatio = 0.84f, stiffness = 850f)
                } else {
                    spring<Float>(dampingRatio = 0.96f, stiffness = 2200f)
                }
                fractionAnim.animateTo(target, spec)
            }
            dist <= 0.003f && abs(fractionAnim.velocity) < 0.05f -> {
                fractionAnim.snapTo(target)
            }
            else -> {
                fractionAnim.animateTo(target, spring(dampingRatio = 0.92f, stiffness = 340f))
            }
        }
    }
    val visualFraction = fractionAnim.value.coerceIn(0f, 1f)

    var recentlyUsed by remember { mutableStateOf(false) }
    var interactionEpoch by remember { mutableIntStateOf(0) }
    val isInteracting = isDragging || isArmed || hideStraightRail
    LaunchedEffect(isInteracting, interactionEpoch) {
        if (isInteracting) {
            recentlyUsed = true
        } else if (recentlyUsed) {
            delay(2500L)
            recentlyUsed = false
        }
    }
    val isProminent = !isPlaying || isInteracting || recentlyUsed
    val alphaFadeDurationMs = if (isProminent) 180 else 550

    val trackBgAlpha by animateFloatAsState(
        targetValue = when {
            isArmed -> 0.30f
            isDragging -> 0.26f
            isProminent -> 0.24f
            else -> 0.10f
        },
        animationSpec = tween(durationMillis = alphaFadeDurationMs, easing = FastOutSlowInEasing),
        label = "v_scrubber_track_alpha"
    )
    val fillAlpha by animateFloatAsState(
        targetValue = when {
            isArmed -> 0.92f
            isDragging && isSnappedToCurrent -> 0.86f
            isDragging -> 0.52f
            isProminent -> 0.84f
            else -> 0.34f
        },
        animationSpec = tween(durationMillis = alphaFadeDurationMs, easing = FastOutSlowInEasing),
        label = "v_scrubber_fill_alpha"
    )
    val cursorAlpha by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "v_scrubber_cursor_alpha"
    )
    val cursorHeight by animateDpAsState(
        targetValue = if (isSnappedToCurrent) 4.8.dp else 3.5.dp,
        animationSpec = spring(dampingRatio = 0.74f, stiffness = 500f),
        label = "v_scrubber_cursor_height"
    )

    val curIsPlaying by rememberUpdatedState(isPlaying)
    val curRootOrigin by rememberUpdatedState(rootWindowOrigin)
    val curOnScrubberPositioned by rememberUpdatedState(onScrubberPositioned)
    val curOnQuickTap by rememberUpdatedState(onQuickTap)
    val curOnArmStart by rememberUpdatedState(onArmStart)
    val curOnArmEnd by rememberUpdatedState(onArmEnd)
    val curOnArcStart by rememberUpdatedState(onArcStart)
    val curOnArcMove by rememberUpdatedState(onArcMove)
    val curOnArcEnd by rememberUpdatedState(onArcEnd)
    val curOnArcCancel by rememberUpdatedState(onArcCancel)
    val curOnDragStart by rememberUpdatedState(onDragStart)
    val curOnDragMove by rememberUpdatedState(onDragMove)
    val curOnDragEnd by rememberUpdatedState(onDragEnd)
    val curOnDragCancel by rememberUpdatedState(onDragCancel)

    Box(
        modifier = modifier
            .width(40.dp)
            .fillMaxHeight()
            .onGloballyPositioned { coords ->
                val winPos = coords.positionInWindow()
                scrubberWindowOriginState = winPos
                curOnScrubberPositioned(
                    winPos,
                    Size(coords.size.width.toFloat(), coords.size.height.toFloat())
                )
            }
            .systemGestureExclusion { coords ->
                val w = coords.size.width.toFloat()
                val h = coords.size.height.toFloat()
                val bandH = minOf(h, exclusionMaxHeightPx)
                val top = (h - bandH) * 0.5f
                Rect(0f, top, w, top + bandH)
            }
            .pointerInput(headroomPx, touchSlopPx, arcEnterPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val nominalTop = headroomPx
                    val nominalH = (size.height.toFloat() - headroomPx * 2f).coerceAtLeast(1f)
                    fun compute(y: Float): Float =
                        VerticalScrubDetent.yToTopDownFraction(y, nominalTop, nominalH)

                    val wasPlayingAtDown = curIsPlaying
                    val longPressTimeoutMs = 200L
                    val deadlineMs = SystemClock.uptimeMillis() + longPressTimeoutMs
                    var phase = ScrubberGesturePhase.PENDING
                    var lastPos = down.position
                    var completed = false

                    try {
                        // Phase 1: Distinguish quick tap, immediate play-only vertical scrub, or long-press arm
                        while (phase == ScrubberGesturePhase.PENDING) {
                            val remaining = (deadlineMs - SystemClock.uptimeMillis()).coerceAtLeast(1L)
                            val event = withTimeoutOrNull(remaining) { awaitPointerEvent() }
                            if (event == null) {
                                phase = ScrubberGesturePhase.ARMED
                                curOnArmStart()
                                if (lastPos.x - down.position.x <= -arcEnterPx) {
                                    phase = ScrubberGesturePhase.ARC_PICKER
                                    curOnArcStart((scrubberWindowOriginState - curRootOrigin) + lastPos)
                                }
                                break
                            }
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            lastPos = change.position

                            if (change.changedToUpIgnoreConsumed()) {
                                change.consume()
                                val travel = hypot(lastPos.x - down.position.x, lastPos.y - down.position.y)
                                if (travel < touchSlopPx) {
                                    phase = ScrubberGesturePhase.TAP
                                    completed = true
                                } else {
                                    phase = ScrubberGesturePhase.IGNORED
                                }
                                break
                            }

                            change.consume()
                            val dx = lastPos.x - down.position.x
                            val dy = lastPos.y - down.position.y
                            if (hypot(dx, dy) >= touchSlopPx) {
                                when {
                                    wasPlayingAtDown && abs(dy) >= abs(dx) * 1.1f -> {
                                        phase = ScrubberGesturePhase.SCRUBBING
                                        curOnDragStart(compute(lastPos.y), nominalH)
                                    }
                                    dx < 0f && abs(dx) > abs(dy) * 1.25f -> {
                                        // Holding + starting leftward pull: keep waiting until long-press arms
                                    }
                                    else -> {
                                        // Paused vertical drag or rightward nudge: never scrub while paused
                                        phase = ScrubberGesturePhase.IGNORED
                                    }
                                }
                            }
                        }

                        // Phase 2: Continue gesture according to locked phase
                        if (phase == ScrubberGesturePhase.ARMED ||
                            phase == ScrubberGesturePhase.SCRUBBING ||
                            phase == ScrubberGesturePhase.ARC_PICKER ||
                            phase == ScrubberGesturePhase.IGNORED
                        ) {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                    ?: break
                                lastPos = change.position

                                if (change.changedToUpIgnoreConsumed()) {
                                    change.consume()
                                    completed = true
                                    break
                                }

                                change.consume()
                                val dx = lastPos.x - down.position.x
                                val dy = lastPos.y - down.position.y

                                when (phase) {
                                    ScrubberGesturePhase.ARMED -> {
                                        if (dx <= -arcEnterPx) {
                                            phase = ScrubberGesturePhase.ARC_PICKER
                                            curOnArcStart((scrubberWindowOriginState - curRootOrigin) + lastPos)
                                        } else if (wasPlayingAtDown && abs(dy) >= touchSlopPx * 1.2f && abs(dy) > abs(dx) * 1.4f) {
                                            curOnArmEnd()
                                            phase = ScrubberGesturePhase.SCRUBBING
                                            curOnDragStart(compute(lastPos.y), nominalH)
                                        }
                                    }

                                    ScrubberGesturePhase.SCRUBBING -> {
                                        curOnDragMove(compute(lastPos.y), nominalH)
                                    }

                                    ScrubberGesturePhase.ARC_PICKER -> {
                                        curOnArcMove((scrubberWindowOriginState - curRootOrigin) + lastPos)
                                    }

                                    ScrubberGesturePhase.IGNORED,
                                    ScrubberGesturePhase.PENDING,
                                    ScrubberGesturePhase.TAP -> Unit
                                }
                            }
                        }
                    } finally {
                        when (phase) {
                            ScrubberGesturePhase.TAP -> {
                                if (completed) {
                                    recentlyUsed = true
                                    interactionEpoch++
                                    curOnQuickTap()
                                }
                            }
                            ScrubberGesturePhase.SCRUBBING -> {
                                if (completed) curOnDragEnd() else curOnDragCancel()
                            }
                            ScrubberGesturePhase.ARMED -> {
                                curOnArmEnd()
                            }
                            ScrubberGesturePhase.ARC_PICKER -> {
                                if (completed) curOnArcEnd() else curOnArcCancel()
                            }
                            ScrubberGesturePhase.PENDING,
                            ScrubberGesturePhase.IGNORED -> Unit
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val pillPath = remember { Path() }
        val minPausedPillPx = with(density) { 12.dp.toPx() }
        val targetTrackA = if (isProminent) 0.24f else 0.10f
        val targetFillA = if (isProminent) 0.84f else 0.34f
        Canvas(
            modifier = Modifier
                .width(activeWidth)
                .fillMaxHeight()
                .onGloballyPositioned { coords ->
                    if (coverMorphState == null) return@onGloballyPositioned
                    val canvasH = coords.size.height.toFloat()
                    val (insetTop, insetBottom) = if (canvasH > 1f) {
                        val scaleForH = if (isPlaying || isDragging || isArmed) {
                            1f
                        } else {
                            VerticalScrubDetent.computePausedLengthScale(
                                nominalHeightPx = (canvasH - headroomPx * 2f).coerceAtLeast(1f),
                                pausedPillHeightPx = pausedPillHeightPx,
                                minHeightPx = minPausedPillPx
                            )
                        }
                        val b = VerticalScrubDetent.computeCenteredPillBounds(
                            canvasHeightPx = canvasH,
                            headroomPx = headroomPx,
                            lengthScale = scaleForH,
                            minHeightPx = coords.size.width.toFloat().coerceAtLeast(1f)
                        )
                        b.topPx to (canvasH - b.bottomPx).coerceAtLeast(0f)
                    } else {
                        headroomPx to headroomPx
                    }
                    coverMorphState.onProgressAnchorPositioned(
                        coords = coords,
                        isVertical = true,
                        insetTopPx = insetTop,
                        insetBottomPx = insetBottom,
                        trackAlpha = targetTrackA,
                        fillAlpha = targetFillA,
                        isActive = !hideStraightRail
                    )
                }
                .graphicsLayer {
                    alpha = when {
                        hideStraightRail -> 0f
                        coverMorphState?.isProgressHidden == true -> 0f
                        else -> coverMorphState?.contentRevealAlpha ?: 1f
                    }
                }
        ) {
            if (size.height > 1f && abs(trackHeightPxState - size.height) > 0.5f) {
                trackHeightPxState = size.height
            }
            val bounds = VerticalScrubDetent.computeCenteredPillBounds(
                canvasHeightPx = size.height,
                headroomPx = headroomPx,
                lengthScale = lengthScale,
                minHeightPx = size.width
            )
            val radius = CornerRadius(size.width * 0.5f, size.width * 0.5f)
            pillPath.reset()
            pillPath.addRoundRect(RoundRect(0f, bounds.topPx, size.width, bounds.bottomPx, radius))
            clipPath(pillPath) {
                // 1. Background track
                drawRoundRect(
                    color = Color.White.copy(alpha = trackBgAlpha),
                    topLeft = Offset(0f, bounds.topPx),
                    size = Size(size.width, bounds.heightPx),
                    cornerRadius = radius
                )

                // 2. Filled progress bar (top-to-bottom)
                val fillH = bounds.heightPx * visualFraction
                if (fillH > 0f) {
                    drawRect(
                        color = Color.White.copy(alpha = fillAlpha),
                        topLeft = Offset(0f, bounds.topPx),
                        size = Size(size.width, fillH)
                    )
                }

                // 3. Inner white current-playback cursor (visible only while dragging)
                if (cursorAlpha > 0.01f) {
                    val cursorH = cursorHeight.toPx()
                    val cursorW = (size.width - 2.4.dp.toPx()).coerceAtLeast(3.dp.toPx())
                    val minCy = bounds.topPx + cursorH * 0.5f + 2.dp.toPx()
                    val maxCy = (bounds.bottomPx - cursorH * 0.5f - 2.dp.toPx()).coerceAtLeast(minCy)
                    val rawCy = VerticalScrubDetent.topDownFractionToY(
                        fraction = currentAnchorFraction,
                        trackTopPx = bounds.topPx,
                        trackHeightPx = bounds.heightPx
                    )
                    val cy = rawCy.coerceIn(minCy, maxCy)
                    val cx = size.width * 0.5f

                    val haloPad = 1.4.dp.toPx()
                    val haloW = cursorW + haloPad * 2f
                    val haloH = cursorH + haloPad * 2f
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.28f * cursorAlpha),
                        topLeft = Offset(cx - haloW * 0.5f, cy - haloH * 0.5f),
                        size = Size(haloW, haloH),
                        cornerRadius = CornerRadius(haloH * 0.5f, haloH * 0.5f)
                    )

                    drawRoundRect(
                        color = Color.White.copy(alpha = cursorAlpha),
                        topLeft = Offset(cx - cursorW * 0.5f, cy - cursorH * 0.5f),
                        size = Size(cursorW, cursorH),
                        cornerRadius = CornerRadius(cursorH * 0.5f, cursorH * 0.5f)
                    )
                }
            }
        }
    }
}
