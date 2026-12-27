package com.asahi.shiori.ui.nowplaying

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sign

enum class LandscapeDragAxis {
    NONE,
    VERTICAL_TRACK,
    HORIZONTAL_QUEUE
}

enum class VerticalTrackSwipeResult {
    NONE,
    NEXT,
    PREVIOUS
}

enum class LandscapeLayoutMode {
    STANDARD_TWO_PANE,
    PURE_VERTICAL_CJK,
    PURE_HORIZONTAL_LYRICS
}

fun resolveLandscapeLayoutMode(
    pureModeEnabled: Boolean,
    verticalCjkEnabled: Boolean,
    verticalEligible: Boolean
): LandscapeLayoutMode = when {
    !pureModeEnabled -> LandscapeLayoutMode.STANDARD_TWO_PANE
    verticalCjkEnabled && verticalEligible -> LandscapeLayoutMode.PURE_VERTICAL_CJK
    else -> LandscapeLayoutMode.PURE_HORIZONTAL_LYRICS
}

fun shouldHideLandscapeSystemBars(
    isNowPlayingExpanded: Boolean,
    isLandscape: Boolean,
    isTablet: Boolean,
    immersiveEnabled: Boolean
): Boolean = isNowPlayingExpanded && isLandscape && !isTablet && immersiveEnabled

fun resolveDragAxis(
    dxPx: Float,
    dyPx: Float,
    touchSlopPx: Float,
    isQueueOpen: Boolean
): LandscapeDragAxis {
    if (hypot(dxPx, dyPx) < touchSlopPx) return LandscapeDragAxis.NONE
    return if (isQueueOpen) {
        if (abs(dxPx) > abs(dyPx) * 1.15f && dxPx < 0f) {
            LandscapeDragAxis.HORIZONTAL_QUEUE
        } else {
            LandscapeDragAxis.NONE
        }
    } else {
        if (abs(dyPx) >= abs(dxPx)) {
            LandscapeDragAxis.VERTICAL_TRACK
        } else if (dxPx > 0f) {
            LandscapeDragAxis.HORIZONTAL_QUEUE
        } else {
            LandscapeDragAxis.NONE
        }
    }
}

fun resolveVerticalTrackSwipe(
    totalDyPx: Float,
    velocityYPxPerSec: Float,
    distanceThresholdPx: Float,
    velocityThresholdPxPerSec: Float
): VerticalTrackSwipeResult = when {
    totalDyPx < -distanceThresholdPx || velocityYPxPerSec < -velocityThresholdPxPerSec ->
        VerticalTrackSwipeResult.NEXT
    totalDyPx > distanceThresholdPx || velocityYPxPerSec > velocityThresholdPxPerSec ->
        VerticalTrackSwipeResult.PREVIOUS
    else -> VerticalTrackSwipeResult.NONE
}

fun resolveQueueOpenTarget(
    currentFraction: Float,
    velocityXPxPerSec: Float,
    wasOpen: Boolean,
    velocityThresholdPxPerSec: Float
): Boolean = when {
    velocityXPxPerSec > velocityThresholdPxPerSec -> true
    velocityXPxPerSec < -velocityThresholdPxPerSec -> false
    !wasOpen -> currentFraction >= 0.32f
    else -> currentFraction >= 0.68f
}

data class LandscapeContentInsets(
    val leftDp: Float,
    val rightDp: Float,
    val topDp: Float,
    val bottomDp: Float,
    val topPillOffsetDp: Float,
    val topStatusStartDp: Float,
    val topStatusEndDp: Float
)

fun resolveLandscapeContentInsets(
    sysTopDp: Float,
    sysBottomDp: Float,
    sysLeftDp: Float,
    sysRightDp: Float,
    cutoutTopDp: Float,
    cutoutBottomDp: Float,
    cutoutLeftDp: Float,
    cutoutRightDp: Float,
    isPhoneImmersive: Boolean
): LandscapeContentInsets {
    val left = maxOf(sysLeftDp, cutoutLeftDp, 0f)
    val right = maxOf(sysRightDp, cutoutRightDp, 0f)
    val rawTop = maxOf(sysTopDp, cutoutTopDp, 0f)
    val rawBottom = maxOf(sysBottomDp, cutoutBottomDp, 0f)
    val top: Float
    val bottom: Float
    if (isPhoneImmersive) {
        val sym = maxOf(rawTop, rawBottom, 24f)
        top = sym
        bottom = sym
    } else if (abs(rawTop - rawBottom) <= 20f) {
        val sym = maxOf(rawTop, rawBottom)
        top = sym
        bottom = sym
    } else {
        top = rawTop
        bottom = rawBottom
    }
    val topPillOffset = if (isPhoneImmersive) {
        maxOf(cutoutTopDp, 0f) + 13.5f
    } else {
        rawTop + 5f
    }
    val topStatusStart = maxOf(left + 12f, 26f)
    val topStatusEnd = maxOf(right + 16f, 26f)
    return LandscapeContentInsets(
        leftDp = left,
        rightDp = right,
        topDp = top,
        bottomDp = bottom,
        topPillOffsetDp = topPillOffset,
        topStatusStartDp = topStatusStart,
        topStatusEndDp = topStatusEnd
    )
}

fun rubberBandOffset(rawPx: Float, maxVisualPx: Float): Float {
    if (maxVisualPx <= 0f || rawPx == 0f) return 0f
    val s = sign(rawPx)
    val a = abs(rawPx)
    // Smooth asymptotic curve approaching maxVisualPx
    return s * maxVisualPx * (a / (a + maxVisualPx * 0.85f))
}
