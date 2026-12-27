package com.asahi.shiori.ui.nowplaying

import kotlin.math.abs

data class ScrubDetentState(
    val effectiveFraction: Float,
    val isSnapped: Boolean
)

data class CenteredPillBounds(
    val topPx: Float,
    val heightPx: Float
) {
    val bottomPx: Float get() = topPx + heightPx
}

/**
 * Hysteresis magnetic detent and top-down pill geometry helper for vertical lyric progress scrubbing.
 * Keeps the scrubber snapped to the live playback anchor when dragging near it,
 * so releasing inside the detent cancels seeking without jumping playback.
 */
object VerticalScrubDetent {
    const val PAUSED_PILL_HEIGHT_DP: Float = 36f

    fun computePausedLengthScale(
        nominalHeightPx: Float,
        pausedPillHeightPx: Float,
        minHeightPx: Float
    ): Float {
        val safeNominal = nominalHeightPx.coerceAtLeast(1f)
        val maxPaused = (safeNominal * 0.30f).coerceAtLeast(1f)
        val targetH = pausedPillHeightPx.coerceIn(minHeightPx.coerceAtMost(maxPaused), maxPaused)
        return (targetH / safeNominal).coerceIn(0.04f, 0.30f)
    }

    fun resolveTargetLengthScale(
        isPlaying: Boolean,
        isDragging: Boolean,
        pausedLengthScale: Float,
        isArmed: Boolean = false
    ): Float = if (isPlaying || isDragging || isArmed) 1f else pausedLengthScale.coerceIn(0.04f, 0.30f)

    fun yToTopDownFraction(
        yPx: Float,
        trackTopPx: Float,
        trackHeightPx: Float
    ): Float = ((yPx - trackTopPx) / trackHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)

    fun topDownFractionToY(
        fraction: Float,
        trackTopPx: Float,
        trackHeightPx: Float
    ): Float = trackTopPx + trackHeightPx.coerceAtLeast(1f) * fraction.coerceIn(0f, 1f)

    fun computeCenteredPillBounds(
        canvasHeightPx: Float,
        headroomPx: Float,
        lengthScale: Float,
        minHeightPx: Float
    ): CenteredPillBounds {
        val safeCanvasH = canvasHeightPx.coerceAtLeast(1f)
        val nominalH = (safeCanvasH - headroomPx * 2f).coerceAtLeast(1f)
        val minH = minHeightPx.coerceIn(1f, safeCanvasH)
        val pillH = (nominalH * lengthScale).coerceIn(minH, safeCanvasH)
        val topPx = (safeCanvasH - pillH) * 0.5f
        return CenteredPillBounds(topPx = topPx, heightPx = pillH)
    }

    fun evaluate(
        rawFraction: Float,
        anchorFraction: Float,
        wasSnapped: Boolean,
        enterThreshold: Float,
        exitThreshold: Float = (enterThreshold * 1.45f).coerceAtLeast(enterThreshold)
    ): ScrubDetentState {
        val clampedRaw = rawFraction.coerceIn(0f, 1f)
        val clampedAnchor = anchorFraction.coerceIn(0f, 1f)
        val dist = abs(clampedRaw - clampedAnchor)
        val snapped = if (wasSnapped) dist <= exitThreshold else dist <= enterThreshold
        return ScrubDetentState(
            effectiveFraction = if (snapped) clampedAnchor else clampedRaw,
            isSnapped = snapped
        )
    }

    fun computeThresholds(
        trackHeightPx: Float,
        enterDpPx: Float,
        exitDpPx: Float
    ): Pair<Float, Float> {
        val safeHeight = trackHeightPx.coerceAtLeast(1f)
        val enter = (enterDpPx / safeHeight).coerceIn(0.018f, 0.08f)
        val exit = (exitDpPx / safeHeight).coerceIn(enter + 0.008f, 0.115f)
        return enter to exit
    }
}
