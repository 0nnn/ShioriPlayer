package com.asahi.shiori.ui.nowplaying

import android.view.View
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.playback.findActiveLyricIndex
import com.asahi.shiori.ui.components.FlamingoHaptics
import com.asahi.shiori.ui.components.LocalHapticEnabled
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * State holder & gesture controller for the landscape vertical progress scrubber
 * and its long-press circular-arc shuttle track picker.
 */
@Stable
internal class VerticalScrubberArcState(
    initialExternalProgress: Float,
    initialPositionMs: Long,
    initialDisplayPos: Int,
    private val enterThresholdPx: Float,
    private val exitThresholdPx: Float,
    private val scrubberHeadroomPx: Float,
    private val minBulgePx: Float,
    private val maxBulgeLimitPx: Float,
    private val shortHeightThresholdPx: Float,
    private val shortPitchPx: Float,
    private val regularPitchPx: Float,
    private val arcCancelMinEnterRadiusPx: Float,
    private val arcCancelMaxEnterRadiusPx: Float,
    private val arcCancelReverseThresholdPx: Float
) {
    // Scrubbing state
    var isSeeking by mutableStateOf(false)
        internal set
    var isSnappedToCurrent by mutableStateOf(false)
        internal set
    var seekFraction by mutableFloatStateOf(initialExternalProgress)
        internal set
    var pendingSeekTargetMs by mutableStateOf<Long?>(null)
        internal set
    var livePosDuringDragMs by mutableLongStateOf(initialPositionMs)
        internal set

    // Coordinate geometry in window space
    var rootWindowOrigin by mutableStateOf(Offset.Zero)
        private set
    var rootWidthPx by mutableFloatStateOf(0f)
        private set
    var rootHeightPx by mutableFloatStateOf(0f)
        private set
    var scrubberWindowOrigin by mutableStateOf(Offset.Zero)
        private set
    var scrubberSizePx by mutableStateOf(Size.Zero)
        private set

    // Arc shuttle picker state
    var isScrubberArmed by mutableStateOf(false)
        internal set
    var isArcPickerOpen by mutableStateOf(false)
        internal set
    var isArcCancelZone by mutableStateOf(false)
        internal set
    var isArcCancelArmed by mutableStateOf(false)
        internal set
    var isArcEdgeScrolling by mutableStateOf(false)
        internal set
    var arcStartDistToCenter by mutableFloatStateOf(0f)
        internal set
    var arcScrollPos by mutableFloatStateOf(initialDisplayPos.toFloat())
        internal set
    var arcSelectedDisplayPos by mutableIntStateOf(initialDisplayPos)
        internal set
    var arcFingerAngleRad by mutableFloatStateOf(0f)
        internal set
    var arcNormalizedThumbPos by mutableFloatStateOf(0f)
        internal set
    var arcVelocityTracksPerSec by mutableFloatStateOf(0f)
        internal set
    var arcLastHapticIdx by mutableIntStateOf(initialDisplayPos)
        internal set

    // Live animated values synced from rememberVerticalScrubberArcState
    var arcBendProgress by mutableFloatStateOf(0f)
        internal set
    var arcWheelReveal by mutableFloatStateOf(0f)
        internal set
    var arcBackdropBlurDp by mutableStateOf(0.dp)
        internal set

    // Latest external values synced each composition
    var safeDurationMs: Long = 1L
        internal set
    var positionMs: Long = initialPositionMs
        internal set
    var externalProgress: Float = initialExternalProgress
        internal set
    var displayIndices: List<Int> = emptyList()
        internal set
    var activeDisplayPos: Int = initialDisplayPos
        internal set
    var currentIndex: Int = 0
        internal set
    var hapticEnabled: Boolean = true
        internal set
    lateinit var view: View
        internal set
    lateinit var positionProvider: () -> Long
        internal set
    lateinit var onSeek: (Long) -> Unit
        internal set
    lateinit var onTogglePlayPause: () -> Unit
        internal set
    lateinit var onSelectArcQueueIndex: (Int) -> Unit
        internal set

    val railOriginInRoot: Offset get() = scrubberWindowOrigin - rootWindowOrigin
    val railCenterXInRoot: Float get() = railOriginInRoot.x + scrubberSizePx.width * 0.5f
    val railTopYInRoot: Float get() = railOriginInRoot.y + scrubberHeadroomPx
    val railBottomYInRoot: Float
        get() = railOriginInRoot.y + (scrubberSizePx.height - scrubberHeadroomPx)
            .coerceAtLeast(scrubberHeadroomPx + 1f)
    val railSpanPx: Float get() = (railBottomYInRoot - railTopYInRoot).coerceAtLeast(1f)
    val maxBulgePx: Float
        get() = minOf(rootWidthPx * 0.16f, railSpanPx * 0.28f)
            .coerceIn(minBulgePx, maxBulgeLimitPx)
    val arcItemPitchPx: Float
        get() = if (rootHeightPx > 0f && rootHeightPx < shortHeightThresholdPx) shortPitchPx else regularPitchPx

    val currentAnchorFraction: Float
        get() = ((if (isSeeking) livePosDuringDragMs else positionMs).toFloat() / safeDurationMs.toFloat())
            .coerceIn(0f, 1f)

    val activePreviewMs: Long?
        get() = when {
            isSeeking && !isSnappedToCurrent -> (seekFraction * safeDurationMs).toLong().coerceIn(0L, safeDurationMs)
            pendingSeekTargetMs != null -> pendingSeekTargetMs
            else -> null
        }

    val displayFraction: Float
        get() = when {
            isSeeking && isSnappedToCurrent -> currentAnchorFraction
            isSeeking -> seekFraction
            pendingSeekTargetMs != null -> (pendingSeekTargetMs!!.toFloat() / safeDurationMs.toFloat()).coerceIn(0f, 1f)
            else -> externalProgress
        }

    val hideStraightRail: Boolean
        get() = isArcPickerOpen || arcBendProgress > 0.004f

    fun clearPendingSeek() {
        pendingSeekTargetMs = null
    }

    fun onRootPositioned(origin: Offset, widthPx: Float, heightPx: Float) {
        rootWindowOrigin = origin
        rootWidthPx = widthPx
        rootHeightPx = heightPx
    }

    fun onScrubberPositioned(winPos: Offset, sz: Size) {
        scrubberWindowOrigin = winPos
        scrubberSizePx = sz
    }

    fun resetArcState() {
        isArcPickerOpen = false
        isArcCancelZone = false
        isArcCancelArmed = false
        isArcEdgeScrolling = false
        isScrubberArmed = false
        arcVelocityTracksPerSec = 0f
        arcNormalizedThumbPos = 0f
    }

    fun handleQuickTap() {
        FlamingoHaptics.click(view, hapticEnabled)
        onTogglePlayPause()
    }

    fun handleArmStart() {
        FlamingoHaptics.tick(view, hapticEnabled)
        isScrubberArmed = true
    }

    fun handleArmEnd() {
        isScrubberArmed = false
    }

    fun handleArcStart(fingerInRoot: Offset) {
        FlamingoHaptics.tick(view, hapticEnabled)
        val lastIdx = displayIndices.lastIndex.coerceAtLeast(0)
        val startIdx = activeDisplayPos.coerceIn(0, lastIdx)
        val geom = currentFullArcGeometry()
        val (_, exitR) = ScrubberArcMath.computeCancelRadii(
            geom = geom,
            minEnterPx = arcCancelMinEnterRadiusPx,
            maxEnterPx = arcCancelMaxEnterRadiusPx
        )
        val initDist = ScrubberArcMath.distanceToCancelCenter(geom, fingerInRoot.x, fingerInRoot.y)
        val initialAngle = ScrubberArcMath.fingerAngleRad(geom, fingerInRoot.x, fingerInRoot.y)
        val initialNorm = ScrubberArcMath.computeArcNormalizedPosition(geom, initialAngle)
        val step = ScrubberArcMath.computeItemAngleStep(geom, arcItemPitchPx)
        val inEdge = ScrubberArcMath.isEdgeScrollZone(initialNorm)
        // Position the curved list so the currently playing track opens right beside the finger
        val initialSlotOffset = (initialAngle / step).coerceIn(-2.2f, 2.2f)
        val initListPos = (startIdx - initialSlotOffset).coerceIn(0f, lastIdx.toFloat())
        arcScrollPos = initListPos
        arcSelectedDisplayPos = startIdx
        arcLastHapticIdx = startIdx
        arcFingerAngleRad = initialAngle
        arcNormalizedThumbPos = initialNorm
        isArcEdgeScrolling = inEdge
        arcVelocityTracksPerSec = if (inEdge) ScrubberArcMath.computeArcScrollVelocity(initialNorm) else 0f
        arcStartDistToCenter = initDist
        isArcCancelArmed = initDist >= exitR
        isArcCancelZone = false
        isArcPickerOpen = true
    }

    fun handleArcMove(fingerInRoot: Offset) {
        val geom = currentFullArcGeometry()
        val (enterR, exitR) = ScrubberArcMath.computeCancelRadii(
            geom = geom,
            minEnterPx = arcCancelMinEnterRadiusPx,
            maxEnterPx = arcCancelMaxEnterRadiusPx
        )
        val distToCenter = ScrubberArcMath.distanceToCancelCenter(geom, fingerInRoot.x, fingerInRoot.y)
        if (!isArcCancelArmed) {
            if (distToCenter >= exitR ||
                (distToCenter <= enterR && distToCenter <= (arcStartDistToCenter - arcCancelReverseThresholdPx).coerceAtLeast(0f))
            ) {
                isArcCancelArmed = true
            }
        }
        val prevCancel = isArcCancelZone
        val nowCancel = if (isArcCancelArmed) {
            ScrubberArcMath.resolveCancelZone(
                geom = geom,
                fingerX = fingerInRoot.x,
                fingerY = fingerInRoot.y,
                wasInCancelZone = prevCancel,
                enterRadiusPx = enterR,
                exitRadiusPx = exitR
            )
        } else {
            false
        }
        if (nowCancel != prevCancel) {
            FlamingoHaptics.tick(view, hapticEnabled)
            isArcCancelZone = nowCancel
        }
        val angle = ScrubberArcMath.fingerAngleRad(geom, fingerInRoot.x, fingerInRoot.y)
        val normPos = ScrubberArcMath.computeArcNormalizedPosition(geom, angle)
        arcFingerAngleRad = angle
        if (nowCancel) {
            isArcEdgeScrolling = false
            arcNormalizedThumbPos = 0f
            arcVelocityTracksPerSec = 0f
        } else {
            arcNormalizedThumbPos = normPos
            val nowEdge = ScrubberArcMath.isEdgeScrollZone(normPos)
            if (nowEdge != isArcEdgeScrolling) {
                isArcEdgeScrolling = nowEdge
                if (nowEdge) {
                    FlamingoHaptics.tick(view, hapticEnabled)
                }
            }
            arcVelocityTracksPerSec = if (nowEdge) {
                ScrubberArcMath.computeArcScrollVelocity(normPos)
            } else {
                0f
            }
            val lastIdx = displayIndices.lastIndex.coerceAtLeast(0)
            val step = ScrubberArcMath.computeItemAngleStep(geom, arcItemPitchPx)
            val hovered = ScrubberArcMath.resolveHoveredSlotPos(
                listScrollPos = arcScrollPos,
                fingerAngleRad = angle,
                itemAngleStep = step,
                lastIndex = lastIdx
            ).roundToInt().coerceIn(0, lastIdx)
            arcSelectedDisplayPos = hovered
            if (hovered != arcLastHapticIdx) {
                FlamingoHaptics.tick(view, hapticEnabled)
                arcLastHapticIdx = hovered
            }
        }
    }

    fun handleArcEnd() {
        val shouldCommit = isArcPickerOpen && !isArcCancelZone
        val indices = displayIndices
        if (shouldCommit && indices.isNotEmpty()) {
            val targetDisplayPos = arcSelectedDisplayPos.coerceIn(0, indices.lastIndex)
            val targetOriginalIdx = indices[targetDisplayPos]
            if (targetOriginalIdx != currentIndex) {
                FlamingoHaptics.click(view, hapticEnabled)
                onSelectArcQueueIndex(targetOriginalIdx)
            }
        }
        resetArcState()
    }

    fun handleDragStart(raw: Float, trackHeightPx: Float) {
        pendingSeekTargetMs = null
        val startLivePos = positionProvider().coerceIn(0L, safeDurationMs)
        livePosDuringDragMs = startLivePos
        val anchor = (startLivePos.toFloat() / safeDurationMs.toFloat()).coerceIn(0f, 1f)
        val (enterT, exitT) = VerticalScrubDetent.computeThresholds(
            trackHeightPx = trackHeightPx,
            enterDpPx = enterThresholdPx,
            exitDpPx = exitThresholdPx
        )
        val state = VerticalScrubDetent.evaluate(
            rawFraction = raw,
            anchorFraction = anchor,
            wasSnapped = false,
            enterThreshold = enterT,
            exitThreshold = exitT
        )
        isSeeking = true
        isSnappedToCurrent = state.isSnapped
        seekFraction = state.effectiveFraction
    }

    fun handleDragMove(raw: Float, trackHeightPx: Float) {
        val anchor = (livePosDuringDragMs.toFloat() / safeDurationMs.toFloat()).coerceIn(0f, 1f)
        val (enterT, exitT) = VerticalScrubDetent.computeThresholds(
            trackHeightPx = trackHeightPx,
            enterDpPx = enterThresholdPx,
            exitDpPx = exitThresholdPx
        )
        val prevSnapped = isSnappedToCurrent
        val state = VerticalScrubDetent.evaluate(
            rawFraction = raw,
            anchorFraction = anchor,
            wasSnapped = prevSnapped,
            enterThreshold = enterT,
            exitThreshold = exitT
        )
        if (!prevSnapped && state.isSnapped) {
            FlamingoHaptics.tick(view, hapticEnabled)
        }
        isSnappedToCurrent = state.isSnapped
        seekFraction = state.effectiveFraction
    }

    fun handleDragEnd() {
        val snapped = isSnappedToCurrent
        val target = (seekFraction * safeDurationMs).toLong().coerceIn(0L, safeDurationMs)
        isSeeking = false
        isSnappedToCurrent = false
        if (!snapped) {
            pendingSeekTargetMs = target
            FlamingoHaptics.tick(view, hapticEnabled)
            onSeek(target)
        }
    }

    fun handleDragCancel() {
        isSeeking = false
        isSnappedToCurrent = false
    }

    internal fun currentFullArcGeometry() = ScrubberArcMath.computeArcGeometry(
        railX = railCenterXInRoot,
        topY = railTopYInRoot,
        bottomY = railBottomYInRoot,
        maxBulgePx = maxBulgePx,
        bendProgress = 1f
    )
}

@Composable
internal fun rememberVerticalScrubberArcState(
    trackId: String,
    effectiveLyricOffsetMs: Int,
    isPlaying: Boolean,
    isVisible: Boolean,
    positionMs: Long,
    durationMs: Long,
    positionProvider: () -> Long,
    activeLyricIndex: Int,
    lyrics: ParsedLyrics,
    displayIndices: List<Int>,
    activeDisplayPos: Int,
    currentIndex: Int,
    onSeek: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSelectArcQueueIndex: (Int) -> Unit
): VerticalScrubberArcState {
    val view = LocalView.current
    val density = LocalDensity.current
    val hapticEnabled = LocalHapticEnabled.current

    val safeDuration = durationMs.coerceAtLeast(1L)
    val externalProgress = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    val state = remember(density) {
        with(density) {
            VerticalScrubberArcState(
                initialExternalProgress = externalProgress,
                initialPositionMs = positionMs.coerceIn(0L, safeDuration),
                initialDisplayPos = activeDisplayPos,
                enterThresholdPx = 14.dp.toPx(),
                exitThresholdPx = 20.dp.toPx(),
                scrubberHeadroomPx = 4.dp.toPx(),
                minBulgePx = 68.dp.toPx(),
                maxBulgeLimitPx = 136.dp.toPx(),
                shortHeightThresholdPx = 460.dp.toPx(),
                shortPitchPx = 56.dp.toPx(),
                regularPitchPx = 64.dp.toPx(),
                arcCancelMinEnterRadiusPx = 26.dp.toPx(),
                arcCancelMaxEnterRadiusPx = 54.dp.toPx(),
                arcCancelReverseThresholdPx = 10.dp.toPx()
            )
        }
    }

    state.safeDurationMs = safeDuration
    state.positionMs = positionMs
    state.externalProgress = externalProgress
    state.displayIndices = displayIndices
    state.activeDisplayPos = activeDisplayPos
    state.currentIndex = currentIndex
    state.hapticEnabled = hapticEnabled
    state.view = view
    state.positionProvider = positionProvider
    state.onSeek = onSeek
    state.onTogglePlayPause = onTogglePlayPause
    state.onSelectArcQueueIndex = onSelectArcQueueIndex

    LaunchedEffect(trackId) {
        state.pendingSeekTargetMs = null
        state.isSeeking = false
        state.isSnappedToCurrent = false
    }

    LaunchedEffect(positionMs, state.isSeeking, safeDuration) {
        if (!state.isSeeking) {
            state.livePosDuringDragMs = positionMs.coerceIn(0L, safeDuration)
        }
    }

    LaunchedEffect(state.isSeeking, isPlaying, safeDuration) {
        while (state.isSeeking && isPlaying) {
            withFrameNanos {
                state.livePosDuringDragMs = state.positionProvider().coerceIn(0L, safeDuration)
            }
        }
    }

    LaunchedEffect(state.pendingSeekTargetMs, activeLyricIndex, positionMs, trackId, effectiveLyricOffsetMs) {
        val pending = state.pendingSeekTargetMs ?: return@LaunchedEffect
        val expectedIdx = findActiveLyricIndex(
            lyrics.lines,
            (pending + effectiveLyricOffsetMs).coerceAtLeast(0L)
        )
        if (activeLyricIndex == expectedIdx && abs(positionMs - pending) < 1500L) {
            state.pendingSeekTargetMs = null
        } else {
            delay(380L)
            state.pendingSeekTargetMs = null
        }
    }

    LaunchedEffect(isVisible) {
        if (!isVisible) {
            state.resetArcState()
        }
    }

    // Edge auto-scroll loop: runs ONLY while finger is held in top/bottom tip zone.
    LaunchedEffect(state.isArcPickerOpen) {
        if (!state.isArcPickerOpen) return@LaunchedEffect
        var startNanos = 0L
        var lastFrameNanos = 0L
        while (state.isArcPickerOpen) {
            withFrameNanos { frameNanos ->
                if (startNanos == 0L) {
                    startNanos = frameNanos
                    lastFrameNanos = frameNanos
                    return@withFrameNanos
                }
                val dtSec = ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastFrameNanos = frameNanos
                if (dtSec <= 0f || state.isArcCancelZone) return@withFrameNanos
                if (!state.isArcEdgeScrolling || abs(state.arcVelocityTracksPerSec) <= 0.001f) return@withFrameNanos

                val indices = state.displayIndices
                if (indices.isEmpty()) return@withFrameNanos
                val lastIdx = indices.lastIndex

                val elapsedSec = (frameNanos - startNanos) / 1_000_000_000f
                val entryRamp = (elapsedSec / 0.11f).coerceIn(0f, 1f)
                val velocity = state.arcVelocityTracksPerSec * entryRamp
                val nextScroll = (state.arcScrollPos + velocity * dtSec).coerceIn(0f, lastIdx.toFloat())
                state.arcScrollPos = nextScroll

                val geom = state.currentFullArcGeometry()
                val step = ScrubberArcMath.computeItemAngleStep(geom, state.arcItemPitchPx)
                val hovered = ScrubberArcMath.resolveHoveredSlotPos(
                    listScrollPos = nextScroll,
                    fingerAngleRad = state.arcFingerAngleRad,
                    itemAngleStep = step,
                    lastIndex = lastIdx
                ).roundToInt().coerceIn(0, lastIdx)
                state.arcSelectedDisplayPos = hovered
                if (hovered != state.arcLastHapticIdx) {
                    FlamingoHaptics.tick(state.view, state.hapticEnabled)
                    state.arcLastHapticIdx = hovered
                }
            }
        }
    }

    val bendProgress by animateFloatAsState(
        targetValue = when {
            state.isArcPickerOpen && !state.isArcCancelZone -> 1f
            state.isArcPickerOpen && state.isArcCancelZone -> 0.34f
            else -> 0f
        },
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 320f, visibilityThreshold = 0.001f),
        label = "scrubber_arc_bend"
    )
    val wheelReveal by animateFloatAsState(
        targetValue = if (state.isArcPickerOpen) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 340f, visibilityThreshold = 0.001f),
        label = "scrubber_arc_wheel_reveal"
    )
    val backdropBlurDp: Dp by animateDpAsState(
        targetValue = when {
            state.isArcPickerOpen && !state.isArcCancelZone -> 22.dp
            state.isArcPickerOpen && state.isArcCancelZone -> 9.dp
            else -> 0.dp
        },
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "scrubber_arc_backdrop_blur"
    )

    state.arcBendProgress = bendProgress
    state.arcWheelReveal = wheelReveal
    state.arcBackdropBlurDp = backdropBlurDp

    return state
}
