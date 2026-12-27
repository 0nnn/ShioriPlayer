package com.asahi.shiori.ui.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LandscapeGestureMathTest {

    @Test
    fun resolveLandscapeLayoutMode_coversAllCombinations() {
        assertEquals(
            LandscapeLayoutMode.STANDARD_TWO_PANE,
            resolveLandscapeLayoutMode(pureModeEnabled = false, verticalCjkEnabled = false, verticalEligible = false)
        )
        assertEquals(
            LandscapeLayoutMode.STANDARD_TWO_PANE,
            resolveLandscapeLayoutMode(pureModeEnabled = false, verticalCjkEnabled = false, verticalEligible = true)
        )
        assertEquals(
            LandscapeLayoutMode.STANDARD_TWO_PANE,
            resolveLandscapeLayoutMode(pureModeEnabled = false, verticalCjkEnabled = true, verticalEligible = false)
        )
        assertEquals(
            LandscapeLayoutMode.STANDARD_TWO_PANE,
            resolveLandscapeLayoutMode(pureModeEnabled = false, verticalCjkEnabled = true, verticalEligible = true)
        )
        assertEquals(
            LandscapeLayoutMode.PURE_HORIZONTAL_LYRICS,
            resolveLandscapeLayoutMode(pureModeEnabled = true, verticalCjkEnabled = false, verticalEligible = false)
        )
        assertEquals(
            LandscapeLayoutMode.PURE_HORIZONTAL_LYRICS,
            resolveLandscapeLayoutMode(pureModeEnabled = true, verticalCjkEnabled = false, verticalEligible = true)
        )
        assertEquals(
            LandscapeLayoutMode.PURE_HORIZONTAL_LYRICS,
            resolveLandscapeLayoutMode(pureModeEnabled = true, verticalCjkEnabled = true, verticalEligible = false)
        )
        assertEquals(
            LandscapeLayoutMode.PURE_VERTICAL_CJK,
            resolveLandscapeLayoutMode(pureModeEnabled = true, verticalCjkEnabled = true, verticalEligible = true)
        )
    }

    @Test
    fun shouldHideLandscapeSystemBars_onlyForExpandedPhoneLandscapeWhenEnabled() {
        assertTrue(
            shouldHideLandscapeSystemBars(
                isNowPlayingExpanded = true,
                isLandscape = true,
                isTablet = false,
                immersiveEnabled = true
            )
        )
        assertFalse(
            shouldHideLandscapeSystemBars(
                isNowPlayingExpanded = false,
                isLandscape = true,
                isTablet = false,
                immersiveEnabled = true
            )
        )
        assertFalse(
            shouldHideLandscapeSystemBars(
                isNowPlayingExpanded = true,
                isLandscape = false,
                isTablet = false,
                immersiveEnabled = true
            )
        )
        assertFalse(
            shouldHideLandscapeSystemBars(
                isNowPlayingExpanded = true,
                isLandscape = true,
                isTablet = true,
                immersiveEnabled = true
            )
        )
        assertFalse(
            shouldHideLandscapeSystemBars(
                isNowPlayingExpanded = true,
                isLandscape = true,
                isTablet = false,
                immersiveEnabled = false
            )
        )
    }

    @Test
    fun resolveDragAxis_respectsSlopAndQueueScrollPriority() {
        val slop = 16f
        assertEquals(LandscapeDragAxis.NONE, resolveDragAxis(dxPx = 8f, dyPx = 8f, touchSlopPx = slop, isQueueOpen = false))
        assertEquals(LandscapeDragAxis.VERTICAL_TRACK, resolveDragAxis(dxPx = 10f, dyPx = -30f, touchSlopPx = slop, isQueueOpen = false))
        assertEquals(LandscapeDragAxis.VERTICAL_TRACK, resolveDragAxis(dxPx = 20f, dyPx = 20f, touchSlopPx = slop, isQueueOpen = false))
        assertEquals(LandscapeDragAxis.HORIZONTAL_QUEUE, resolveDragAxis(dxPx = 30f, dyPx = 5f, touchSlopPx = slop, isQueueOpen = false))
        assertEquals(LandscapeDragAxis.NONE, resolveDragAxis(dxPx = -30f, dyPx = 5f, touchSlopPx = slop, isQueueOpen = false))

        // When queue is open, vertical scroll and right drags must not hijack LazyColumn
        assertEquals(LandscapeDragAxis.NONE, resolveDragAxis(dxPx = -20f, dyPx = -40f, touchSlopPx = slop, isQueueOpen = true))
        assertEquals(LandscapeDragAxis.NONE, resolveDragAxis(dxPx = 40f, dyPx = 0f, touchSlopPx = slop, isQueueOpen = true))
        assertEquals(LandscapeDragAxis.HORIZONTAL_QUEUE, resolveDragAxis(dxPx = -40f, dyPx = 10f, touchSlopPx = slop, isQueueOpen = true))
    }

    @Test
    fun resolveVerticalTrackSwipe_handlesDistanceAndVelocity() {
        assertEquals(
            VerticalTrackSwipeResult.NEXT,
            resolveVerticalTrackSwipe(totalDyPx = -60f, velocityYPxPerSec = 0f, distanceThresholdPx = 56f, velocityThresholdPxPerSec = 420f)
        )
        assertEquals(
            VerticalTrackSwipeResult.PREVIOUS,
            resolveVerticalTrackSwipe(totalDyPx = 60f, velocityYPxPerSec = 0f, distanceThresholdPx = 56f, velocityThresholdPxPerSec = 420f)
        )
        assertEquals(
            VerticalTrackSwipeResult.NEXT,
            resolveVerticalTrackSwipe(totalDyPx = -10f, velocityYPxPerSec = -500f, distanceThresholdPx = 56f, velocityThresholdPxPerSec = 420f)
        )
        assertEquals(
            VerticalTrackSwipeResult.PREVIOUS,
            resolveVerticalTrackSwipe(totalDyPx = 10f, velocityYPxPerSec = 500f, distanceThresholdPx = 56f, velocityThresholdPxPerSec = 420f)
        )
        assertEquals(
            VerticalTrackSwipeResult.NONE,
            resolveVerticalTrackSwipe(totalDyPx = -25f, velocityYPxPerSec = -100f, distanceThresholdPx = 56f, velocityThresholdPxPerSec = 420f)
        )
    }

    @Test
    fun resolveQueueOpenTarget_handlesThresholdsAndFlicks() {
        assertTrue(resolveQueueOpenTarget(currentFraction = 0.1f, velocityXPxPerSec = 500f, wasOpen = false, velocityThresholdPxPerSec = 380f))
        assertFalse(resolveQueueOpenTarget(currentFraction = 0.9f, velocityXPxPerSec = -500f, wasOpen = true, velocityThresholdPxPerSec = 380f))
        assertTrue(resolveQueueOpenTarget(currentFraction = 0.35f, velocityXPxPerSec = 0f, wasOpen = false, velocityThresholdPxPerSec = 380f))
        assertFalse(resolveQueueOpenTarget(currentFraction = 0.25f, velocityXPxPerSec = 0f, wasOpen = false, velocityThresholdPxPerSec = 380f))
        assertTrue(resolveQueueOpenTarget(currentFraction = 0.72f, velocityXPxPerSec = 0f, wasOpen = true, velocityThresholdPxPerSec = 380f))
        assertFalse(resolveQueueOpenTarget(currentFraction = 0.60f, velocityXPxPerSec = 0f, wasOpen = true, velocityThresholdPxPerSec = 380f))
    }

    @Test
    fun rubberBandOffset_isMonotonicAndBounded() {
        val maxVisual = 88f
        assertEquals(0f, rubberBandOffset(0f, maxVisual), 0.001f)
        val small = rubberBandOffset(40f, maxVisual)
        val medium = rubberBandOffset(160f, maxVisual)
        val huge = rubberBandOffset(2000f, maxVisual)
        assertTrue(small > 0f && small < medium && medium < huge && huge < maxVisual)
        assertEquals(-small, rubberBandOffset(-40f, maxVisual), 0.001f)
    }

    @Test
    fun resolveLandscapeContentInsets_symmetrizesPhoneAndPreservesTabletTaskbar() {
        val phoneImmersive = resolveLandscapeContentInsets(
            sysTopDp = 34f, sysBottomDp = 16f, sysLeftDp = 0f, sysRightDp = 0f,
            cutoutTopDp = 0f, cutoutBottomDp = 0f, cutoutLeftDp = 36f, cutoutRightDp = 0f,
            isPhoneImmersive = true
        )
        assertEquals(34f, phoneImmersive.topDp, 1e-4f)
        assertEquals(34f, phoneImmersive.bottomDp, 1e-4f)
        assertEquals(36f, phoneImmersive.leftDp, 1e-4f)
        assertEquals(0f, phoneImmersive.rightDp, 1e-4f)
        assertEquals(13.5f, phoneImmersive.topPillOffsetDp, 1e-4f)
        assertEquals(48f, phoneImmersive.topStatusStartDp, 1e-4f)
        assertEquals(26f, phoneImmersive.topStatusEndDp, 1e-4f)

        val phoneImmersiveZero = resolveLandscapeContentInsets(
            sysTopDp = 0f, sysBottomDp = 0f, sysLeftDp = 0f, sysRightDp = 0f,
            cutoutTopDp = 0f, cutoutBottomDp = 0f, cutoutLeftDp = 0f, cutoutRightDp = 0f,
            isPhoneImmersive = true
        )
        assertEquals(24f, phoneImmersiveZero.topDp, 1e-4f)
        assertEquals(24f, phoneImmersiveZero.bottomDp, 1e-4f)

        val phoneNonImmersive = resolveLandscapeContentInsets(
            sysTopDp = 32f, sysBottomDp = 16f, sysLeftDp = 0f, sysRightDp = 0f,
            cutoutTopDp = 0f, cutoutBottomDp = 0f, cutoutLeftDp = 0f, cutoutRightDp = 0f,
            isPhoneImmersive = false
        )
        assertEquals(32f, phoneNonImmersive.topDp, 1e-4f)
        assertEquals(32f, phoneNonImmersive.bottomDp, 1e-4f)
        assertEquals(37f, phoneNonImmersive.topPillOffsetDp, 1e-4f)

        val tabletTaskbar = resolveLandscapeContentInsets(
            sysTopDp = 24f, sysBottomDp = 56f, sysLeftDp = 0f, sysRightDp = 0f,
            cutoutTopDp = 0f, cutoutBottomDp = 0f, cutoutLeftDp = 0f, cutoutRightDp = 0f,
            isPhoneImmersive = false
        )
        assertEquals(24f, tabletTaskbar.topDp, 1e-4f)
        assertEquals(56f, tabletTaskbar.bottomDp, 1e-4f)

        val topCutout = resolveLandscapeContentInsets(
            sysTopDp = 34f, sysBottomDp = 16f, sysLeftDp = 0f, sysRightDp = 0f,
            cutoutTopDp = 28f, cutoutBottomDp = 0f, cutoutLeftDp = 0f, cutoutRightDp = 0f,
            isPhoneImmersive = true
        )
        assertEquals(41.5f, topCutout.topPillOffsetDp, 1e-4f)
    }
}
