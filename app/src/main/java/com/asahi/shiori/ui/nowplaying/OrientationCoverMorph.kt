package com.asahi.shiori.ui.nowplaying

import android.content.Context
import android.net.Uri
import android.os.Build
import android.view.Surface
import android.view.View
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.request.error
import coil3.request.fallback
import coil3.request.placeholder
import coil3.size.Precision
import com.asahi.shiori.R
import com.asahi.shiori.ui.components.CoverQuality
import kotlinx.coroutines.launch

internal data class CoverBoundsPx(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
    val isValid: Boolean get() = width > 1f && height > 1f
}

internal data class MappedCoverStart(
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    val rotationZ: Float
)

internal data class MappedProgressStart(
    val centerX: Float,
    val centerY: Float,
    val length: Float,
    val thickness: Float,
    val startDirDeg: Float
)

/**
 * Maps a cover rect recorded in [oldRotation] viewport coordinates into [newRotation]
 * viewport coordinates using physical screen-glass invariance, along with the initial
 * [MappedCoverStart.rotationZ] needed to match the cover's pre-rotation orientation on glass.
 */
internal fun mapCoverRectAcrossRotation(
    sourceRect: CoverBoundsPx,
    sourceViewportWidth: Float,
    sourceViewportHeight: Float,
    targetViewportWidth: Float,
    targetViewportHeight: Float,
    oldRotation: Int,
    newRotation: Int,
    initialRotationOffset: Float = 0f
): MappedCoverStart {
    val sw = sourceViewportWidth.coerceAtLeast(1f)
    val sh = sourceViewportHeight.coerceAtLeast(1f)
    val u = sourceRect.centerX / sw
    val v = sourceRect.centerY / sh
    val deltaSteps = ((newRotation - oldRotation) % 4 + 4) % 4
    val (newU, newV, baseRotZ) = when (deltaSteps) {
        1 -> Triple(v, 1f - u, -90f)
        2 -> Triple(1f - u, 1f - v, 180f)
        3 -> Triple(1f - v, u, 90f)
        else -> Triple(u, v, 0f)
    }
    val combinedRot = normalizeAngleDegrees(baseRotZ + initialRotationOffset)
    return MappedCoverStart(
        centerX = newU * targetViewportWidth,
        centerY = newV * targetViewportHeight,
        width = sourceRect.width,
        height = sourceRect.height,
        rotationZ = combinedRot
    )
}

/**
 * Maps a capsule progress bar from [oldRotation] into [newRotation] viewport coordinates.
 * [sourceDirDeg] is 0° for horizontal left-to-right bars and 90° for vertical top-to-bottom bars.
 */
internal fun mapProgressBarAcrossRotation(
    sourceRect: CoverBoundsPx,
    sourceDirDeg: Float,
    sourceViewportWidth: Float,
    sourceViewportHeight: Float,
    targetViewportWidth: Float,
    targetViewportHeight: Float,
    oldRotation: Int,
    newRotation: Int
): MappedProgressStart {
    val mapped = mapCoverRectAcrossRotation(
        sourceRect = sourceRect,
        sourceViewportWidth = sourceViewportWidth,
        sourceViewportHeight = sourceViewportHeight,
        targetViewportWidth = targetViewportWidth,
        targetViewportHeight = targetViewportHeight,
        oldRotation = oldRotation,
        newRotation = newRotation
    )
    val length = maxOf(sourceRect.width, sourceRect.height)
    val thickness = minOf(sourceRect.width, sourceRect.height)
    return MappedProgressStart(
        centerX = mapped.centerX,
        centerY = mapped.centerY,
        length = length,
        thickness = thickness,
        startDirDeg = normalizeAngleDegrees(sourceDirDeg + mapped.rotationZ)
    )
}

/**
 * Returns the minimal capsule axis rotation in [-90, 90] from [startDirDeg] to [targetDirDeg]
 * (avoiding ugly 180° end-over-end flips) and whether the fill direction along that axis reverses.
 */
internal fun resolveCapsuleAxisTransition(
    startDirDeg: Float,
    targetDirDeg: Float
): Pair<Float, Boolean> {
    val rawDelta = normalizeAngleDegrees(startDirDeg - targetDirDeg)
    return when {
        rawDelta > 90f -> (rawDelta - 180f) to true
        rawDelta < -90f -> (rawDelta + 180f) to true
        else -> rawDelta to false
    }
}

internal fun normalizeAngleDegrees(degrees: Float): Float {
    var a = degrees % 360f
    if (a > 180f) a -= 360f
    if (a <= -180f) a += 360f
    return a
}

internal fun currentDisplayRotation(view: View): Int {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        view.display?.rotation ?: Surface.ROTATION_0
    } else {
        @Suppress("DEPRECATION")
        (view.context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
            ?.defaultDisplay?.rotation ?: Surface.ROTATION_0
    }
}

private data class CoverAnchorSnapshot(
    val rect: CoverBoundsPx,
    val cornerRadiusDp: Dp,
    val viewportWidth: Float,
    val viewportHeight: Float,
    val rotationOffset: Float = 0f
)

private data class ProgressAnchorSnapshot(
    val rect: CoverBoundsPx,
    val dirDeg: Float,
    val trackAlpha: Float,
    val fillAlpha: Float,
    val viewportWidth: Float,
    val viewportHeight: Float
)

private data class PendingCoverTransition(
    val source: CoverAnchorSnapshot,
    val oldRotation: Int,
    val newRotation: Int
)

private data class PendingProgressTransition(
    val source: ProgressAnchorSnapshot,
    val oldRotation: Int,
    val newRotation: Int
)

internal class ActiveCoverFlight(
    val start: MappedCoverStart,
    var targetRect: CoverBoundsPx,
    val startCornerDp: Dp,
    var targetCornerDp: Dp
)

internal class ActiveProgressFlight(
    val startCenterX: Float,
    val startCenterY: Float,
    val startLength: Float,
    val startThickness: Float,
    val startTrackAlpha: Float,
    val startFillAlpha: Float,
    var targetCenterX: Float,
    var targetCenterY: Float,
    var targetLength: Float,
    var targetThickness: Float,
    var targetDirDeg: Float,
    var targetTrackAlpha: Float,
    var targetFillAlpha: Float,
    var startAxisDeltaDeg: Float,
    var isFillReversed: Boolean
)

class OrientationCoverMorphState {
    var rootCoords: LayoutCoordinates? = null

    private var committedIsLandscape: Boolean? = null
    private var committedRotation: Int = Surface.ROTATION_0
    private var lastAnchor: CoverAnchorSnapshot? = null
    private var lastProgressAnchor: ProgressAnchorSnapshot? = null
    private var pendingTransition: PendingCoverTransition? = null
    private var pendingProgressTransition: PendingProgressTransition? = null

    internal var activeFlight by mutableStateOf<ActiveCoverFlight?>(null)
        private set

    internal var activeProgressFlight by mutableStateOf<ActiveProgressFlight?>(null)
        private set

    var isOverlayMounted by mutableStateOf(false)
        private set

    var isCoverHidden by mutableStateOf(false)
        private set

    var isProgressHidden by mutableStateOf(false)
        private set

    var isTransitioning by mutableStateOf(false)
        private set

    var transitionEpoch by mutableIntStateOf(0)
        private set

    var contentRevealAlpha by mutableFloatStateOf(1f)
        internal set

    var currentFlightProgress: Float = 1f
        internal set

    fun syncOrientation(isVisible: Boolean, isLandscape: Boolean, displayRotation: Int) {
        val prevLandscape = committedIsLandscape
        if (prevLandscape == null) {
            committedIsLandscape = isLandscape
            committedRotation = displayRotation
            return
        }
        if (!isVisible) {
            committedIsLandscape = isLandscape
            committedRotation = displayRotation
            reset()
            return
        }
        if (prevLandscape != isLandscape) {
            val oldRot = committedRotation
            committedIsLandscape = isLandscape
            committedRotation = displayRotation
            beginTransition(oldRotation = oldRot, newRotation = displayRotation)
        } else if (committedRotation != displayRotation) {
            committedRotation = displayRotation
        }
    }

    fun clearAnchor() {
        if (!isOverlayMounted) {
            lastAnchor = null
        }
    }

    fun clearProgressAnchor() {
        if (!isOverlayMounted) {
            lastProgressAnchor = null
        }
    }

    private fun beginTransition(oldRotation: Int, newRotation: Int) {
        val coverSource = captureCurrentCoverSource()
        val progressSource = captureCurrentProgressSource()
        activeFlight = null
        activeProgressFlight = null
        transitionEpoch++
        contentRevealAlpha = 0f
        isTransitioning = true

        if (coverSource != null) {
            pendingTransition = PendingCoverTransition(
                source = coverSource,
                oldRotation = oldRotation,
                newRotation = newRotation
            )
            isCoverHidden = true
        } else {
            pendingTransition = null
            isCoverHidden = false
        }

        if (progressSource != null) {
            pendingProgressTransition = PendingProgressTransition(
                source = progressSource,
                oldRotation = oldRotation,
                newRotation = newRotation
            )
            isProgressHidden = true
        } else {
            pendingProgressTransition = null
            isProgressHidden = false
        }

        val hasAnyFlight = coverSource != null || progressSource != null
        currentFlightProgress = if (hasAnyFlight) 0f else 1f
        isOverlayMounted = hasAnyFlight
    }

    private fun captureCurrentCoverSource(): CoverAnchorSnapshot? {
        val running = activeFlight
        val root = rootCoords
        if (running != null && root != null && root.isAttached) {
            val p = currentFlightProgress.coerceIn(0f, 1f)
            val cx = lerp(running.start.centerX, running.targetRect.centerX, p)
            val cy = lerp(running.start.centerY, running.targetRect.centerY, p)
            val w = lerp(running.start.width, running.targetRect.width, p)
            val h = lerp(running.start.height, running.targetRect.height, p)
            val rect = CoverBoundsPx(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f)
            if (rect.isValid) {
                return CoverAnchorSnapshot(
                    rect = rect,
                    cornerRadiusDp = lerp(running.startCornerDp.value, running.targetCornerDp.value, p).dp,
                    viewportWidth = root.size.width.toFloat(),
                    viewportHeight = root.size.height.toFloat(),
                    rotationOffset = lerp(running.start.rotationZ, 0f, p)
                )
            }
        }
        return lastAnchor
    }

    private fun captureCurrentProgressSource(): ProgressAnchorSnapshot? {
        val running = activeProgressFlight
        val root = rootCoords
        if (running != null && root != null && root.isAttached) {
            val p = currentFlightProgress.coerceIn(0f, 1f)
            val cx = lerp(running.startCenterX, running.targetCenterX, p)
            val cy = lerp(running.startCenterY, running.targetCenterY, p)
            val len = lerp(running.startLength, running.targetLength, p)
            val thick = lerp(running.startThickness, running.targetThickness, p)
            val dir = normalizeAngleDegrees(running.targetDirDeg + lerp(running.startAxisDeltaDeg, 0f, p))
            val isVert = kotlin.math.abs(dir) > 45f && kotlin.math.abs(dir) < 135f
            val w = if (isVert) thick else len
            val h = if (isVert) len else thick
            val rect = CoverBoundsPx(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f)
            if (rect.isValid) {
                return ProgressAnchorSnapshot(
                    rect = rect,
                    dirDeg = dir,
                    trackAlpha = lerp(running.startTrackAlpha, running.targetTrackAlpha, p),
                    fillAlpha = lerp(running.startFillAlpha, running.targetFillAlpha, p),
                    viewportWidth = root.size.width.toFloat(),
                    viewportHeight = root.size.height.toFloat()
                )
            }
        }
        return lastProgressAnchor
    }

    fun onAnchorPositioned(coords: LayoutCoordinates, cornerRadiusDp: Dp, isActive: Boolean) {
        if (!isActive || !coords.isAttached) return
        val root = rootCoords ?: return
        if (!root.isAttached) return
        val vpW = root.size.width.toFloat()
        val vpH = root.size.height.toFloat()
        if (vpW <= 1f || vpH <= 1f) return

        val box = root.localBoundingBoxOf(coords, clipBounds = false)
        val rect = CoverBoundsPx(box.left, box.top, box.right, box.bottom)
        if (!rect.isValid) return

        val pending = pendingTransition
        if (pending != null) {
            val mapped = mapCoverRectAcrossRotation(
                sourceRect = pending.source.rect,
                sourceViewportWidth = pending.source.viewportWidth,
                sourceViewportHeight = pending.source.viewportHeight,
                targetViewportWidth = vpW,
                targetViewportHeight = vpH,
                oldRotation = pending.oldRotation,
                newRotation = pending.newRotation,
                initialRotationOffset = pending.source.rotationOffset
            )
            activeFlight = ActiveCoverFlight(
                start = mapped,
                targetRect = rect,
                startCornerDp = pending.source.cornerRadiusDp,
                targetCornerDp = cornerRadiusDp
            )
            pendingTransition = null
            lastAnchor = CoverAnchorSnapshot(rect, cornerRadiusDp, vpW, vpH)
            return
        }

        val running = activeFlight
        if (running != null) {
            // Track minor target shifts (e.g., system bar insets settling on Frame 2)
            running.targetRect = rect
            running.targetCornerDp = cornerRadiusDp
        }
        lastAnchor = CoverAnchorSnapshot(rect, cornerRadiusDp, vpW, vpH)
    }

    fun onProgressAnchorPositioned(
        coords: LayoutCoordinates,
        isVertical: Boolean,
        insetTopPx: Float,
        insetBottomPx: Float,
        trackAlpha: Float,
        fillAlpha: Float,
        isActive: Boolean
    ) {
        if (!isActive || !coords.isAttached) return
        val root = rootCoords ?: return
        if (!root.isAttached) return
        val vpW = root.size.width.toFloat()
        val vpH = root.size.height.toFloat()
        if (vpW <= 1f || vpH <= 1f) return

        val box = root.localBoundingBoxOf(coords, clipBounds = false)
        val rect = CoverBoundsPx(
            left = box.left,
            top = box.top + insetTopPx,
            right = box.right,
            bottom = (box.bottom - insetBottomPx).coerceAtLeast(box.top + insetTopPx + 1f)
        )
        if (!rect.isValid) return

        val targetDirDeg = if (isVertical) 90f else 0f
        val targetLen = maxOf(rect.width, rect.height)
        val targetThick = minOf(rect.width, rect.height)

        val pending = pendingProgressTransition
        if (pending != null) {
            val mapped = mapProgressBarAcrossRotation(
                sourceRect = pending.source.rect,
                sourceDirDeg = pending.source.dirDeg,
                sourceViewportWidth = pending.source.viewportWidth,
                sourceViewportHeight = pending.source.viewportHeight,
                targetViewportWidth = vpW,
                targetViewportHeight = vpH,
                oldRotation = pending.oldRotation,
                newRotation = pending.newRotation
            )
            val (axisDeltaDeg, isReversed) = resolveCapsuleAxisTransition(
                startDirDeg = mapped.startDirDeg,
                targetDirDeg = targetDirDeg
            )
            activeProgressFlight = ActiveProgressFlight(
                startCenterX = mapped.centerX,
                startCenterY = mapped.centerY,
                startLength = mapped.length,
                startThickness = mapped.thickness,
                startTrackAlpha = pending.source.trackAlpha,
                startFillAlpha = pending.source.fillAlpha,
                targetCenterX = rect.centerX,
                targetCenterY = rect.centerY,
                targetLength = targetLen,
                targetThickness = targetThick,
                targetDirDeg = targetDirDeg,
                targetTrackAlpha = trackAlpha,
                targetFillAlpha = fillAlpha,
                startAxisDeltaDeg = axisDeltaDeg,
                isFillReversed = isReversed
            )
            pendingProgressTransition = null
            lastProgressAnchor = ProgressAnchorSnapshot(rect, targetDirDeg, trackAlpha, fillAlpha, vpW, vpH)
            return
        }

        val running = activeProgressFlight
        if (running != null) {
            running.targetCenterX = rect.centerX
            running.targetCenterY = rect.centerY
            running.targetLength = targetLen
            running.targetThickness = targetThick
            running.targetTrackAlpha = trackAlpha
            running.targetFillAlpha = fillAlpha
        }
        lastProgressAnchor = ProgressAnchorSnapshot(rect, targetDirDeg, trackAlpha, fillAlpha, vpW, vpH)
    }

    fun clearUnresolvedPendingTargets(epoch: Int) {
        if (transitionEpoch != epoch) return
        if (activeFlight == null) {
            pendingTransition = null
            isCoverHidden = false
        }
        if (activeProgressFlight == null) {
            pendingProgressTransition = null
            isProgressHidden = false
        }
        if (activeFlight == null && activeProgressFlight == null) {
            isOverlayMounted = false
            currentFlightProgress = 1f
        }
    }

    fun finishFlightIfEpoch(epoch: Int) {
        if (transitionEpoch != epoch) return
        pendingTransition = null
        pendingProgressTransition = null
        activeFlight = null
        activeProgressFlight = null
        currentFlightProgress = 1f
        isCoverHidden = false
        isProgressHidden = false
        isOverlayMounted = false
    }

    fun finishTransitionIfEpoch(epoch: Int) {
        if (transitionEpoch != epoch) return
        contentRevealAlpha = 1f
        isTransitioning = false
    }

    fun reset() {
        pendingTransition = null
        pendingProgressTransition = null
        activeFlight = null
        activeProgressFlight = null
        lastAnchor = null
        lastProgressAnchor = null
        currentFlightProgress = 1f
        contentRevealAlpha = 1f
        isCoverHidden = false
        isProgressHidden = false
        isOverlayMounted = false
        isTransitioning = false
    }
}

internal fun Modifier.orientationCoverAnchor(
    morphState: OrientationCoverMorphState?,
    cornerRadiusDp: Dp,
    isActive: Boolean = true
): Modifier {
    if (morphState == null) return this
    return this
        .onGloballyPositioned { coords ->
            morphState.onAnchorPositioned(coords, cornerRadiusDp, isActive)
        }
        .graphicsLayer {
            if (isActive && morphState.isCoverHidden) {
                alpha = 0f
            }
        }
}

internal fun Modifier.orientationProgressAnchor(
    morphState: OrientationCoverMorphState?,
    isVertical: Boolean,
    insetTopPx: Float = 0f,
    insetBottomPx: Float = 0f,
    trackAlpha: Float = 0.24f,
    fillAlpha: Float = 0.92f,
    isActive: Boolean = true
): Modifier {
    if (morphState == null) return this
    return this
        .onGloballyPositioned { coords ->
            morphState.onProgressAnchorPositioned(
                coords = coords,
                isVertical = isVertical,
                insetTopPx = insetTopPx,
                insetBottomPx = insetBottomPx,
                trackAlpha = trackAlpha,
                fillAlpha = fillAlpha,
                isActive = isActive
            )
        }
        .graphicsLayer {
            if (isActive && morphState.isProgressHidden) {
                alpha = 0f
            }
        }
}

@Composable
internal fun OrientationCoverFlightOverlay(
    artworkUri: Uri?,
    progressFractionProvider: () -> Float,
    morphState: OrientationCoverMorphState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val fullKey = artworkUri?.let { "${it}_${CoverQuality.FULL.name}" }
    val coverRequest = remember(context, artworkUri) {
        ImageRequest.Builder(context)
            .data(artworkUri)
            .precision(Precision.EXACT)
            .size(CoverQuality.FULL.sizePx)
            .placeholderMemoryCacheKey(fullKey)
            .memoryCacheKey(fullKey)
            .diskCacheKey(fullKey)
            .allowHardware(true)
            .crossfade(false)
            .placeholder(R.drawable.placeholder_music_default_artwork)
            .error(R.drawable.placeholder_music_default_artwork)
            .fallback(R.drawable.placeholder_music_default_artwork)
            .build()
    }
    // Keep painter warm while NowPlayingScreen is alive so Frame 1 draws immediately with zero flash
    val coverPainter = rememberAsyncImagePainter(model = coverRequest)

    val epoch = morphState.transitionEpoch
    val flightProgress = remember(epoch) {
        Animatable(if (epoch > 0 && morphState.isOverlayMounted) 0f else 1f)
    }
    val contentReveal = remember(epoch) {
        Animatable(if (epoch > 0) 0f else 1f)
    }

    LaunchedEffect(epoch) {
        if (epoch == 0) {
            morphState.contentRevealAlpha = 1f
            return@LaunchedEffect
        }
        val contentJob = launch {
            try {
                contentReveal.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 220, delayMillis = 25, easing = FastOutSlowInEasing)
                ) {
                    if (morphState.transitionEpoch == epoch) {
                        morphState.contentRevealAlpha = value
                    }
                }
            } finally {
                if (morphState.transitionEpoch == epoch) {
                    morphState.contentRevealAlpha = 1f
                }
            }
        }

        if (morphState.isOverlayMounted) {
            // Wait for Frame 1 layout pass so onAnchorPositioned / onProgressAnchorPositioned populate flights
            withFrameNanos { }
            morphState.clearUnresolvedPendingTargets(epoch)
            if (morphState.activeFlight != null || morphState.activeProgressFlight != null) {
                try {
                    flightProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = SpringSpec(dampingRatio = 0.88f, stiffness = 270f)
                    ) {
                        if (morphState.transitionEpoch == epoch) {
                            morphState.currentFlightProgress = value
                        }
                    }
                } finally {
                    morphState.finishFlightIfEpoch(epoch)
                }
            }
        }
        contentJob.join()
        morphState.finishTransitionIfEpoch(epoch)
    }

    if (morphState.isOverlayMounted) {
        val coverClipPath = remember { Path() }
        val pillClipPath = remember { Path() }
        Box(
            modifier = modifier
                .fillMaxSize()
                .drawBehind {
                    val p = flightProgress.value.coerceIn(0f, 1f)

                    // 1. Flying progress bar capsule (zero extra saveLayer, drawn in canonical horizontal space)
                    val barFlight = morphState.activeProgressFlight
                    if (barFlight != null) {
                        val cx = lerp(barFlight.startCenterX, barFlight.targetCenterX, p)
                        val cy = lerp(barFlight.startCenterY, barFlight.targetCenterY, p)
                        val len = lerp(barFlight.startLength, barFlight.targetLength, p).coerceAtLeast(1f)
                        val thick = lerp(barFlight.startThickness, barFlight.targetThickness, p).coerceAtLeast(1f)
                        val rot = barFlight.targetDirDeg + lerp(barFlight.startAxisDeltaDeg, 0f, p)
                        val trackA = lerp(barFlight.startTrackAlpha, barFlight.targetTrackAlpha, p)
                        val fillA = lerp(barFlight.startFillAlpha, barFlight.targetFillAlpha, p)
                        val frac = progressFractionProvider().coerceIn(0f, 1f)
                        val radius = CornerRadius(thick * 0.5f, thick * 0.5f)

                        withTransform({
                            translate(cx, cy)
                            rotate(rot, pivot = Offset.Zero)
                            translate(-len * 0.5f, -thick * 0.5f)
                        }) {
                            pillClipPath.rewind()
                            pillClipPath.addRoundRect(RoundRect(0f, 0f, len, thick, radius))
                            clipPath(pillClipPath) {
                                drawRoundRect(
                                    color = Color.White.copy(alpha = trackA),
                                    topLeft = Offset.Zero,
                                    size = Size(len, thick),
                                    cornerRadius = radius
                                )
                                val fillLen = len * frac
                                if (fillLen > 0f) {
                                    if (barFlight.isFillReversed) {
                                        val oldAlpha = fillA * (1f - p)
                                        val newAlpha = fillA * p
                                        if (oldAlpha > 0.01f) {
                                            drawRect(
                                                color = Color.White.copy(alpha = oldAlpha),
                                                topLeft = Offset(len - fillLen, 0f),
                                                size = Size(fillLen, thick)
                                            )
                                        }
                                        if (newAlpha > 0.01f) {
                                            drawRect(
                                                color = Color.White.copy(alpha = newAlpha),
                                                topLeft = Offset.Zero,
                                                size = Size(fillLen, thick)
                                            )
                                        }
                                    } else {
                                        drawRect(
                                            color = Color.White.copy(alpha = fillA),
                                            topLeft = Offset.Zero,
                                            size = Size(fillLen, thick)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 2. Flying album cover
                    val flight = morphState.activeFlight ?: return@drawBehind
                    val cx = lerp(flight.start.centerX, flight.targetRect.centerX, p)
                    val cy = lerp(flight.start.centerY, flight.targetRect.centerY, p)
                    val w = lerp(flight.start.width, flight.targetRect.width, p).coerceAtLeast(1f)
                    val h = lerp(flight.start.height, flight.targetRect.height, p).coerceAtLeast(1f)
                    val rot = lerp(flight.start.rotationZ, 0f, p)
                    val cornerPx = lerp(flight.startCornerDp.toPx(), flight.targetCornerDp.toPx(), p)
                    val corner = CornerRadius(cornerPx, cornerPx)

                    withTransform({
                        translate(cx, cy)
                        rotate(rot, pivot = Offset.Zero)
                        translate(-w * 0.5f, -h * 0.5f)
                    }) {
                        val outerPad = 5.dp.toPx()
                        val outerShiftY = 4.dp.toPx()
                        drawRoundRect(
                            color = Color.Black.copy(alpha = 0.14f),
                            topLeft = Offset(-outerPad, -outerPad + outerShiftY),
                            size = Size(w + outerPad * 2f, h + outerPad * 2f),
                            cornerRadius = CornerRadius(cornerPx + outerPad * 0.5f, cornerPx + outerPad * 0.5f)
                        )
                        val innerPad = 2.dp.toPx()
                        val innerShiftY = 2.dp.toPx()
                        drawRoundRect(
                            color = Color.Black.copy(alpha = 0.18f),
                            topLeft = Offset(-innerPad, -innerPad + innerShiftY),
                            size = Size(w + innerPad * 2f, h + innerPad * 2f),
                            cornerRadius = CornerRadius(cornerPx + innerPad * 0.5f, cornerPx + innerPad * 0.5f)
                        )

                        coverClipPath.rewind()
                        coverClipPath.addRoundRect(RoundRect(0f, 0f, w, h, corner))
                        clipPath(coverClipPath) {
                            val src = coverPainter.intrinsicSize
                            if (src.isSpecified && src.width > 0f && src.height > 0f) {
                                val scale = maxOf(w / src.width, h / src.height)
                                val drawW = src.width * scale
                                val drawH = src.height * scale
                                translate((w - drawW) * 0.5f, (h - drawH) * 0.5f) {
                                    with(coverPainter) { draw(Size(drawW, drawH)) }
                                }
                            } else {
                                with(coverPainter) { draw(Size(w, h)) }
                            }
                        }

                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.14f),
                            topLeft = Offset.Zero,
                            size = Size(w, h),
                            cornerRadius = corner,
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
        )
    }
}
