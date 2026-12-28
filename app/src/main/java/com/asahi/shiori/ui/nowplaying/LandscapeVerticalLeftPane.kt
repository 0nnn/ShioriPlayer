package com.asahi.shiori.ui.nowplaying

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.playback.SleepTimerPhase
import com.asahi.shiori.playback.SleepTimerState
import com.asahi.shiori.ui.components.CoverQuality
import com.asahi.shiori.ui.components.FlamingoCoverImage
import com.asahi.shiori.ui.components.FlamingoHaptics
import com.asahi.shiori.ui.components.LocalHapticEnabled
import com.asahi.shiori.ui.components.effects.ShadowType
import com.asahi.shiori.ui.components.effects.overlayEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Left pane for [NowPlayingVerticalLyricLayout]:
 * - Layer A: gesture-driven enlarged cover + title/artist (tap to play/pause, swipe up/down to skip,
 *   long-press cover & slide right without releasing to wind the sleep timer).
 * - Layer B: [CompactLandscapeQueuePane] revealed by swiping left -> right.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LandscapeVerticalLeftPane(
    track: Track,
    isPlaying: Boolean,
    isQueueOpen: Boolean,
    onQueueOpenChange: (Boolean) -> Unit,
    queueBackProgress: Float = 0f,
    queue: List<Track>,
    playOrderIndices: List<Int>,
    currentIndex: Int,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSelectQueueIndex: (Int) -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    leftPaneWidth: Dp,
    coverSize: Dp,
    coverStartPad: Dp,
    coverEndPad: Dp,
    coverTopPad: Dp,
    coverBottomPad: Dp,
    coverInnerVert: Dp,
    queueTopPad: Dp,
    queueBottomPad: Dp,
    isShort: Boolean,
    sleepTimerState: SleepTimerState = SleepTimerState(),
    isSleepTimerWinding: Boolean = false,
    sleepTimerRecoilPulse: Float = 0f,
    rootWindowOrigin: Offset = Offset.Zero,
    onSleepTimerStart: (coverRectInRoot: Rect, fingerInRoot: Offset) -> Unit = { _, _ -> },
    onSleepTimerMove: (fingerInRoot: Offset) -> Unit = {},
    onSleepTimerEnd: () -> Unit = {},
    onSleepTimerCancel: () -> Unit = {},
    coverMorphState: OrientationCoverMorphState? = null,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val hapticEnabled = LocalHapticEnabled.current
    val scope = rememberCoroutineScope()

    val queueRevealAnim = remember { Animatable(if (isQueueOpen) 1f else 0f) }
    var isDraggingQueue by remember { mutableStateOf(false) }
    var lastBackScrub by remember { mutableStateOf(0f) }
    if (queueBackProgress > 0.001f) {
        lastBackScrub = queueBackProgress
    }
    LaunchedEffect(isQueueOpen) {
        if (!isDraggingQueue) {
            val target = if (isQueueOpen) 1f else 0f
            if (!isQueueOpen && lastBackScrub > 0.01f) {
                queueRevealAnim.snapTo((queueRevealAnim.value * (1f - lastBackScrub * 0.65f)).coerceIn(0f, 1f))
                lastBackScrub = 0f
            } else if (isQueueOpen) {
                lastBackScrub = 0f
            }
            if (abs(queueRevealAnim.value - target) > 0.001f) {
                queueRevealAnim.animateTo(
                    targetValue = target,
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f)
                )
            }
        }
    }

    val trackDragOffsetY = remember { Animatable(0f) }
    var trackSlideDirection by remember { mutableIntStateOf(0) }
    LaunchedEffect(track.id) {
        trackDragOffsetY.snapTo(0f)
        delay(320L)
        trackSlideDirection = 0
    }

    var isCoverPressed by remember { mutableStateOf(false) }
    var leftPaneWindowOrigin by remember { mutableStateOf(Offset.Zero) }
    var coverWindowOrigin by remember { mutableStateOf(Offset.Zero) }
    var coverSizePxState by remember { mutableStateOf(Size.Zero) }

    val playStateScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.90f,
        animationSpec = if (isPlaying) {
            SpringSpec(dampingRatio = 0.80f, stiffness = 280f)
        } else {
            SpringSpec(dampingRatio = 0.94f, stiffness = 260f)
        },
        label = "pure_land_cover_play_scale"
    )
    val pressScale by animateFloatAsState(
        targetValue = when {
            isSleepTimerWinding -> 0.92f
            isCoverPressed -> 0.96f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 620f),
        label = "pure_land_cover_press_scale"
    )
    val coverAlpha by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.88f,
        animationSpec = tween(durationMillis = 260, easing = EaseOutQuart),
        label = "pure_land_cover_alpha"
    )

    val leftPaneWidthPx = with(density) { leftPaneWidth.toPx().coerceAtLeast(1f) }
    val maxDragPx = with(density) { 88.dp.toPx() }
    val skipDistanceThresholdPx = with(density) { 56.dp.toPx() }
    val skipVelocityThresholdPx = with(density) { 420.dp.toPx() }
    val queueVelocityThresholdPx = with(density) { 380.dp.toPx() }
    val touchSlopPx = viewConfig.touchSlop

    val curOnNext by rememberUpdatedState(onNext)
    val curOnPrevious by rememberUpdatedState(onPrevious)
    val curOnTogglePlayPause by rememberUpdatedState(onTogglePlayPause)
    val curOnQueueOpenChange by rememberUpdatedState(onQueueOpenChange)
    val curIsQueueOpen by rememberUpdatedState(isQueueOpen)
    val curRootOrigin by rememberUpdatedState(rootWindowOrigin)
    val curOnSleepTimerStart by rememberUpdatedState(onSleepTimerStart)
    val curOnSleepTimerMove by rememberUpdatedState(onSleepTimerMove)
    val curOnSleepTimerEnd by rememberUpdatedState(onSleepTimerEnd)
    val curOnSleepTimerCancel by rememberUpdatedState(onSleepTimerCancel)

    Box(
        modifier = modifier
            .width(leftPaneWidth)
            .fillMaxHeight()
            .clipToBounds()
            .onGloballyPositioned { coords ->
                leftPaneWindowOrigin = coords.positionInWindow()
            }
            .pointerInput(leftPaneWidthPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)
                    val queueOpenAtStart = curIsQueueOpen
                    val coverLocalOrigin = coverWindowOrigin - leftPaneWindowOrigin
                    val coverRectInPane = Rect(coverLocalOrigin, coverSizePxState)
                    val tappedOnCover = !queueOpenAtStart &&
                        coverSizePxState.width > 1f &&
                        coverRectInPane.contains(down.position)
                    if (tappedOnCover) {
                        isCoverPressed = true
                    }

                    val longPressTimeoutMs = 220L
                    val deadlineMs = SystemClock.uptimeMillis() + longPressTimeoutMs
                    var totalDx = 0f
                    var totalDy = 0f
                    var lastPos = down.position
                    var axis = LandscapeDragAxis.NONE
                    var sleepTimerArmed = false
                    var completed = false

                    try {
                        while (true) {
                            val event = if (tappedOnCover && axis == LandscapeDragAxis.NONE && !sleepTimerArmed) {
                                val remaining = (deadlineMs - SystemClock.uptimeMillis()).coerceAtLeast(1L)
                                val timed = withTimeoutOrNull(remaining) { awaitPointerEvent() }
                                if (timed == null) {
                                    sleepTimerArmed = true
                                    val rootOrigin = curRootOrigin
                                    val coverRectInRoot = Rect(coverWindowOrigin - rootOrigin, coverSizePxState)
                                    val fingerInRoot = leftPaneWindowOrigin - rootOrigin + lastPos
                                    curOnSleepTimerStart(coverRectInRoot, fingerInRoot)
                                    continue
                                }
                                timed
                            } else {
                                awaitPointerEvent()
                            }

                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break

                            lastPos = change.position
                            velocityTracker.addPosition(change.uptimeMillis, change.position)

                            if (change.changedToUpIgnoreConsumed()) {
                                if (axis != LandscapeDragAxis.NONE || sleepTimerArmed) {
                                    change.consume()
                                }
                                completed = true
                                break
                            }

                            if (sleepTimerArmed) {
                                change.consume()
                                val fingerInRoot = leftPaneWindowOrigin - curRootOrigin + change.position
                                curOnSleepTimerMove(fingerInRoot)
                                continue
                            }

                            val delta = change.positionChange()
                            totalDx += delta.x
                            totalDy += delta.y

                            if (axis == LandscapeDragAxis.NONE) {
                                axis = resolveDragAxis(
                                    dxPx = totalDx,
                                    dyPx = totalDy,
                                    touchSlopPx = touchSlopPx,
                                    isQueueOpen = queueOpenAtStart
                                )
                                if (axis != LandscapeDragAxis.NONE) {
                                    isCoverPressed = false
                                }
                                if (axis == LandscapeDragAxis.HORIZONTAL_QUEUE) {
                                    isDraggingQueue = true
                                }
                            }

                            when (axis) {
                                LandscapeDragAxis.VERTICAL_TRACK -> {
                                    change.consume()
                                    val visualOffset = rubberBandOffset(totalDy, maxDragPx)
                                    scope.launch { trackDragOffsetY.snapTo(visualOffset) }
                                }

                                LandscapeDragAxis.HORIZONTAL_QUEUE -> {
                                    change.consume()
                                    val base = if (queueOpenAtStart) 1f else 0f
                                    val nextFraction = (base + totalDx / leftPaneWidthPx).coerceIn(0f, 1f)
                                    scope.launch { queueRevealAnim.snapTo(nextFraction) }
                                }

                                LandscapeDragAxis.NONE -> Unit
                            }
                        }
                    } finally {
                        isCoverPressed = false
                        if (sleepTimerArmed) {
                            if (completed) {
                                curOnSleepTimerEnd()
                            } else {
                                curOnSleepTimerCancel()
                            }
                        } else {
                            val velocity = velocityTracker.calculateVelocity()
                            when (axis) {
                                LandscapeDragAxis.VERTICAL_TRACK -> {
                                    val swipeResult = if (completed) {
                                        resolveVerticalTrackSwipe(
                                            totalDyPx = totalDy,
                                            velocityYPxPerSec = velocity.y,
                                            distanceThresholdPx = skipDistanceThresholdPx,
                                            velocityThresholdPxPerSec = skipVelocityThresholdPx
                                        )
                                    } else {
                                        VerticalTrackSwipeResult.NONE
                                    }
                                    when (swipeResult) {
                                        VerticalTrackSwipeResult.NEXT -> {
                                            FlamingoHaptics.tick(view, hapticEnabled)
                                            trackSlideDirection = 1
                                            curOnNext()
                                            scope.launch {
                                                trackDragOffsetY.animateTo(
                                                    0f,
                                                    spring(dampingRatio = 0.86f, stiffness = 360f)
                                                )
                                            }
                                        }

                                        VerticalTrackSwipeResult.PREVIOUS -> {
                                            FlamingoHaptics.tick(view, hapticEnabled)
                                            trackSlideDirection = -1
                                            curOnPrevious()
                                            scope.launch {
                                                trackDragOffsetY.animateTo(
                                                    0f,
                                                    spring(dampingRatio = 0.86f, stiffness = 360f)
                                                )
                                            }
                                        }

                                        VerticalTrackSwipeResult.NONE -> {
                                            scope.launch {
                                                trackDragOffsetY.animateTo(
                                                    0f,
                                                    spring(dampingRatio = 0.78f, stiffness = 380f)
                                                )
                                            }
                                        }
                                    }
                                }

                                LandscapeDragAxis.HORIZONTAL_QUEUE -> {
                                    val targetOpen = if (completed) {
                                        resolveQueueOpenTarget(
                                            currentFraction = queueRevealAnim.value,
                                            velocityXPxPerSec = velocity.x,
                                            wasOpen = queueOpenAtStart,
                                            velocityThresholdPxPerSec = queueVelocityThresholdPx
                                        )
                                    } else {
                                        queueOpenAtStart
                                    }
                                    if (targetOpen != queueOpenAtStart) {
                                        FlamingoHaptics.tick(view, hapticEnabled)
                                    }
                                    isDraggingQueue = false
                                    curOnQueueOpenChange(targetOpen)
                                    scope.launch {
                                        queueRevealAnim.animateTo(
                                            targetValue = if (targetOpen) 1f else 0f,
                                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f)
                                        )
                                    }
                                }

                                LandscapeDragAxis.NONE -> {
                                    isDraggingQueue = false
                                    if (completed && tappedOnCover) {
                                        FlamingoHaptics.click(view, hapticEnabled)
                                        curOnTogglePlayPause()
                                    }
                                }
                            }
                        }
                    }
                }
            }
    ) {
        val reveal = (queueRevealAnim.value * (1f - queueBackProgress * 0.65f)).coerceIn(0f, 1f)
        val coverShiftPx = with(density) { 28.dp.toPx() }

        // Layer A: Cover + Metadata (left-aligned, enlarged, zero buttons)
        if (reveal < 0.99f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = (1f - reveal * 1.15f).coerceIn(0f, 1f)
                        val s = 1f - 0.06f * reveal
                        scaleX = s
                        scaleY = s
                        translationX = reveal * coverShiftPx
                    }
                    .padding(
                        start = coverStartPad,
                        end = coverEndPad,
                        top = coverTopPad + coverInnerVert,
                        bottom = coverBottomPad + coverInnerVert
                    ),
                contentAlignment = Alignment.CenterStart
            ) {
                val dragOffset = trackDragOffsetY.value
                val dragScale = 1f - (abs(dragOffset) / 900f).coerceAtMost(0.05f)
                val slideDir = trackSlideDirection

                AnimatedContent(
                    targetState = track,
                    contentKey = { it.id },
                    transitionSpec = {
                        if (slideDir != 0) {
                            (slideInVertically(tween(260, easing = FastOutSlowInEasing)) { slideDir * it / 3 } +
                                fadeIn(tween(220)) +
                                scaleIn(initialScale = 0.94f, animationSpec = tween(260, easing = EaseOutQuart))) togetherWith
                                (slideOutVertically(tween(220, easing = FastOutSlowInEasing)) { -slideDir * it / 3 } +
                                    fadeOut(tween(160)) +
                                    scaleOut(targetScale = 0.94f, animationSpec = tween(200)))
                        } else {
                            (fadeIn(tween(260)) + scaleIn(initialScale = 0.96f, animationSpec = tween(260))) togetherWith
                                (fadeOut(tween(180)) + scaleOut(targetScale = 0.96f, animationSpec = tween(180)))
                        }
                    },
                    label = "pure_land_track_transition",
                    modifier = Modifier
                        .width(coverSize)
                        .graphicsLayer {
                            translationY = dragOffset
                            scaleX = dragScale
                            scaleY = dragScale
                        }
                ) { item ->
                    Column(
                        modifier = Modifier.width(coverSize),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Box(
                            modifier = Modifier
                                .size(coverSize)
                                .onGloballyPositioned { coords ->
                                    if (item.id == track.id) {
                                        coverWindowOrigin = coords.positionInWindow()
                                        coverSizePxState = Size(
                                            coords.size.width.toFloat(),
                                            coords.size.height.toFloat()
                                        )
                                    }
                                }
                                .graphicsLayer {
                                    val s = playStateScale * pressScale + sleepTimerRecoilPulse * 0.025f
                                    scaleX = s
                                    scaleY = s
                                    alpha = coverAlpha
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            FlamingoCoverImage(
                                uri = item.artworkUri,
                                cornerRadius = 12.dp,
                                quality = CoverQuality.FULL,
                                shadowAlpha = 0.38f,
                                shadowType = ShadowType.Large,
                                shadowOverlay = true,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .orientationCoverAnchor(
                                        morphState = coverMorphState,
                                        cornerRadiusDp = 12.dp,
                                        isActive = item.id == track.id && !isQueueOpen
                                    )
                            )
                        }

                        Spacer(modifier = Modifier.height(if (isShort) 14.dp else 22.dp))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    alpha = coverMorphState?.contentRevealAlpha ?: 1f
                                }
                        ) {
                            Text(
                                text = item.title,
                                fontSize = if (isShort) 17.sp else 20.sp,
                                lineHeight = if (isShort) 21.sp else 24.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.2).sp,
                                color = Color.White.copy(alpha = 0.96f),
                                maxLines = 1,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .basicMarquee(iterations = Int.MAX_VALUE, velocity = 28.dp)
                            )
                            Spacer(modifier = Modifier.height(if (isShort) 2.dp else 4.dp))
                            Text(
                                text = item.artist,
                                fontSize = if (isShort) 14.sp else 16.sp,
                                lineHeight = if (isShort) 18.sp else 20.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.58f),
                                maxLines = 1,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .overlayEffect()
                                    .basicMarquee(iterations = Int.MAX_VALUE, velocity = 28.dp)
                            )
                            if (sleepTimerState.isActive && !isSleepTimerWinding) {
                                Spacer(modifier = Modifier.height(if (isShort) 8.dp else 10.dp))
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.dp)
                                ) {
                                    val cy = size.height * 0.5f
                                    val strokeW = size.height
                                    val frac = if (sleepTimerState.phase == SleepTimerPhase.WAITING_TRACK_END) {
                                        0.08f
                                    } else {
                                        sleepTimerState.remainingFraction.coerceIn(0.03f, 1f)
                                    }
                                    val fillAlpha = if (sleepTimerState.phase == SleepTimerPhase.WAITING_TRACK_END) {
                                        0.72f
                                    } else {
                                        0.56f
                                    }
                                    drawLine(
                                        color = Color.White.copy(alpha = fillAlpha),
                                        start = Offset(0f, cy),
                                        end = Offset(size.width * frac, cy),
                                        strokeWidth = strokeW,
                                        cap = StrokeCap.Round
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Layer B: Compact Queue Panel revealed by left -> right swipe
        if (reveal > 0.01f) {
            CompactLandscapeQueuePane(
                queue = queue,
                playOrderIndices = playOrderIndices,
                currentIndex = currentIndex,
                shuffleEnabled = shuffleEnabled,
                repeatMode = repeatMode,
                isShort = isShort,
                onClose = {
                    FlamingoHaptics.click(view, hapticEnabled)
                    onQueueOpenChange(false)
                },
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                onSelectIndex = onSelectQueueIndex,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = queueTopPad, bottom = queueBottomPad)
                    .graphicsLayer {
                        alpha = reveal.coerceIn(0f, 1f)
                        translationX = -(1f - reveal) * leftPaneWidthPx
                    }
            )
        }
    }
}
