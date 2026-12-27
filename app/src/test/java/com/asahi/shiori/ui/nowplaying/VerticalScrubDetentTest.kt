package com.asahi.shiori.ui.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerticalScrubDetentTest {

    @Test
    fun touchDownWithinEnterThresholdStartsSnapped() {
        val state = VerticalScrubDetent.evaluate(
            rawFraction = 0.42f,
            anchorFraction = 0.40f,
            wasSnapped = false,
            enterThreshold = 0.03f,
            exitThreshold = 0.045f
        )
        assertTrue(state.isSnapped)
        assertEquals(0.40f, state.effectiveFraction, 1e-5f)
    }

    @Test
    fun touchDownOutsideEnterThresholdStartsUnsnapped() {
        val state = VerticalScrubDetent.evaluate(
            rawFraction = 0.44f,
            anchorFraction = 0.40f,
            wasSnapped = false,
            enterThreshold = 0.03f,
            exitThreshold = 0.045f
        )
        assertFalse(state.isSnapped)
        assertEquals(0.44f, state.effectiveFraction, 1e-5f)
    }

    @Test
    fun hysteresisMaintainsPreviousStateInsideDeadBand() {
        val stayedSnapped = VerticalScrubDetent.evaluate(
            rawFraction = 0.538f,
            anchorFraction = 0.50f,
            wasSnapped = true,
            enterThreshold = 0.03f,
            exitThreshold = 0.045f
        )
        assertTrue(stayedSnapped.isSnapped)
        assertEquals(0.50f, stayedSnapped.effectiveFraction, 1e-5f)

        val stayedUnsnapped = VerticalScrubDetent.evaluate(
            rawFraction = 0.538f,
            anchorFraction = 0.50f,
            wasSnapped = false,
            enterThreshold = 0.03f,
            exitThreshold = 0.045f
        )
        assertFalse(stayedUnsnapped.isSnapped)
        assertEquals(0.538f, stayedUnsnapped.effectiveFraction, 1e-5f)
    }

    @Test
    fun breakOutPastExitAndReEnterSnap() {
        val brokenOut = VerticalScrubDetent.evaluate(
            rawFraction = 0.55f,
            anchorFraction = 0.50f,
            wasSnapped = true,
            enterThreshold = 0.03f,
            exitThreshold = 0.045f
        )
        assertFalse(brokenOut.isSnapped)
        assertEquals(0.55f, brokenOut.effectiveFraction, 1e-5f)

        val reEntered = VerticalScrubDetent.evaluate(
            rawFraction = 0.525f,
            anchorFraction = 0.50f,
            wasSnapped = false,
            enterThreshold = 0.03f,
            exitThreshold = 0.045f
        )
        assertTrue(reEntered.isSnapped)
        assertEquals(0.50f, reEntered.effectiveFraction, 1e-5f)
    }

    @Test
    fun clampsOutOfRangeRawAndAnchorValues() {
        val low = VerticalScrubDetent.evaluate(
            rawFraction = -0.2f,
            anchorFraction = -0.1f,
            wasSnapped = false,
            enterThreshold = 0.03f
        )
        assertTrue(low.isSnapped)
        assertEquals(0f, low.effectiveFraction, 1e-5f)

        val high = VerticalScrubDetent.evaluate(
            rawFraction = 1.4f,
            anchorFraction = 0.5f,
            wasSnapped = false,
            enterThreshold = 0.03f
        )
        assertFalse(high.isSnapped)
        assertEquals(1f, high.effectiveFraction, 1e-5f)

        val highAnchor = VerticalScrubDetent.evaluate(
            rawFraction = 0.99f,
            anchorFraction = 1.3f,
            wasSnapped = false,
            enterThreshold = 0.03f
        )
        assertTrue(highAnchor.isSnapped)
        assertEquals(1f, highAnchor.effectiveFraction, 1e-5f)
    }

    @Test
    fun computeThresholdsBoundedAcrossHeights() {
        val (phoneEnter, phoneExit) = VerticalScrubDetent.computeThresholds(
            trackHeightPx = 320f,
            enterDpPx = 38f,
            exitDpPx = 54f
        )
        assertEquals(0.08f, phoneEnter, 1e-5f)
        assertEquals(0.115f, phoneExit, 1e-5f)

        val (midEnter, midExit) = VerticalScrubDetent.computeThresholds(
            trackHeightPx = 850f,
            enterDpPx = 38f,
            exitDpPx = 54f
        )
        assertTrue(midEnter in 0.018f..0.08f)
        assertTrue(midExit > midEnter && midExit <= 0.115f)
        assertEquals(38f / 850f, midEnter, 1e-5f)
        assertEquals(54f / 850f, midExit, 1e-5f)

        val (tabletEnter, tabletExit) = VerticalScrubDetent.computeThresholds(
            trackHeightPx = 2800f,
            enterDpPx = 28f,
            exitDpPx = 40f
        )
        assertEquals(0.018f, tabletEnter, 1e-5f)
        assertEquals(0.026f, tabletExit, 1e-5f)

        val (zeroEnter, zeroExit) = VerticalScrubDetent.computeThresholds(
            trackHeightPx = 0f,
            enterDpPx = 28f,
            exitDpPx = 40f
        )
        assertEquals(0.08f, zeroEnter, 1e-5f)
        assertEquals(0.115f, zeroExit, 1e-5f)
    }

    @Test
    fun computePausedLengthScale_targetsCompactPillWithinBounds() {
        val phoneScale = VerticalScrubDetent.computePausedLengthScale(
            nominalHeightPx = 880f,
            pausedPillHeightPx = 95f,
            minHeightPx = 32f
        )
        assertEquals(95f / 880f, phoneScale, 1e-5f)

        val tinyScale = VerticalScrubDetent.computePausedLengthScale(
            nominalHeightPx = 200f,
            pausedPillHeightPx = 120f,
            minHeightPx = 24f
        )
        assertEquals(0.30f, tinyScale, 1e-5f)

        val hugeScale = VerticalScrubDetent.computePausedLengthScale(
            nominalHeightPx = 3000f,
            pausedPillHeightPx = 90f,
            minHeightPx = 24f
        )
        assertEquals(0.04f, hugeScale, 1e-5f)
    }

    @Test
    fun resolveTargetLengthScale_collapsesOnlyWhenPausedAndIdle() {
        val pausedScale = VerticalScrubDetent.computePausedLengthScale(880f, 95f, 32f)
        assertEquals(1f, VerticalScrubDetent.resolveTargetLengthScale(isPlaying = true, isDragging = false, pausedLengthScale = pausedScale), 1e-5f)
        assertEquals(1f, VerticalScrubDetent.resolveTargetLengthScale(isPlaying = true, isDragging = true, pausedLengthScale = pausedScale), 1e-5f)
        assertEquals(1f, VerticalScrubDetent.resolveTargetLengthScale(isPlaying = false, isDragging = true, pausedLengthScale = pausedScale), 1e-5f)
        assertEquals(1f, VerticalScrubDetent.resolveTargetLengthScale(isPlaying = false, isDragging = false, pausedLengthScale = pausedScale, isArmed = true), 1e-5f)
        assertEquals(pausedScale, VerticalScrubDetent.resolveTargetLengthScale(isPlaying = false, isDragging = false, pausedLengthScale = pausedScale), 1e-5f)
    }

    @Test
    fun topDownCoordinateMapping_roundTripsAndClamps() {
        val top = 12f
        val height = 400f
        assertEquals(0f, VerticalScrubDetent.yToTopDownFraction(top, top, height), 1e-5f)
        assertEquals(1f, VerticalScrubDetent.yToTopDownFraction(top + height, top, height), 1e-5f)
        assertEquals(0.5f, VerticalScrubDetent.yToTopDownFraction(top + height * 0.5f, top, height), 1e-5f)
        assertEquals(0f, VerticalScrubDetent.yToTopDownFraction(top - 80f, top, height), 1e-5f)
        assertEquals(1f, VerticalScrubDetent.yToTopDownFraction(top + height + 80f, top, height), 1e-5f)

        listOf(0f, 0.25f, 0.37f, 0.75f, 1f).forEach { frac ->
            val y = VerticalScrubDetent.topDownFractionToY(frac, top, height)
            val back = VerticalScrubDetent.yToTopDownFraction(y, top, height)
            assertEquals(frac, back, 1e-5f)
        }
    }

    @Test
    fun computeCenteredPillBounds_preservesSymmetryAndCenterInvariant() {
        val canvasH = 600f
        val headroom = 12f
        val nominalH = canvasH - headroom * 2f

        val full = VerticalScrubDetent.computeCenteredPillBounds(canvasH, headroom, 1f, 15f)
        assertEquals(headroom, full.topPx, 1e-4f)
        assertEquals(canvasH - full.bottomPx, full.topPx, 1e-4f)
        assertEquals(nominalH, full.heightPx, 1e-4f)

        val pausedScale = VerticalScrubDetent.computePausedLengthScale(nominalH, 90f, 15f)
        val paused = VerticalScrubDetent.computeCenteredPillBounds(canvasH, headroom, pausedScale, 15f)
        assertEquals(90f, paused.heightPx, 1e-3f)
        assertEquals(canvasH * 0.5f, paused.topPx + paused.heightPx * 0.5f, 1e-4f)
        assertEquals(canvasH - paused.bottomPx, paused.topPx, 1e-4f)

        val overshoot = VerticalScrubDetent.computeCenteredPillBounds(canvasH, headroom, 1.015f, 15f)
        assertEquals(canvasH * 0.5f, overshoot.topPx + overshoot.heightPx * 0.5f, 1e-4f)
        assertEquals(canvasH - overshoot.bottomPx, overshoot.topPx, 1e-4f)
        assertTrue(overshoot.topPx > 0f && overshoot.bottomPx < canvasH)
    }
}
