package com.asahi.shiori.ui.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class ScrubberArcMathTest {

    @Test
    fun computeArcGeometry_degeneratesCleanlyWhenStraight() {
        val geom = ScrubberArcMath.computeArcGeometry(
            railX = 1000f,
            topY = 100f,
            bottomY = 700f,
            maxBulgePx = 120f,
            bendProgress = 0f
        )
        assertTrue(geom.isStraight)
        assertEquals(1000f, geom.railX, 1e-4f)
        assertEquals(400f, geom.centerY, 1e-4f)
        assertEquals(300f, geom.halfHeight, 1e-4f)

        val (topX, topY) = ScrubberArcMath.pointOnArc(geom, -1f)
        val (midX, midY) = ScrubberArcMath.pointOnArc(geom, 0f)
        val (botX, botY) = ScrubberArcMath.pointOnArc(geom, 1f)
        assertEquals(1000f, topX, 1e-4f)
        assertEquals(100f, topY, 1e-4f)
        assertEquals(1000f, midX, 1e-4f)
        assertEquals(400f, midY, 1e-4f)
        assertEquals(1000f, botX, 1e-4f)
        assertEquals(700f, botY, 1e-4f)
    }

    @Test
    fun computeArcGeometry_hitsExactEndpointsAndLeftwardApexOnTrueCircle() {
        val railX = 1000f
        val topY = 100f
        val bottomY = 700f
        val bulge = 120f
        val geom = ScrubberArcMath.computeArcGeometry(
            railX = railX,
            topY = topY,
            bottomY = bottomY,
            maxBulgePx = bulge,
            bendProgress = 1f
        )
        assertFalse(geom.isStraight)

        val (topX, topYRes) = ScrubberArcMath.pointOnArc(geom, -1f)
        val (midX, midYRes) = ScrubberArcMath.pointOnArc(geom, 0f)
        val (botX, botYRes) = ScrubberArcMath.pointOnArc(geom, 1f)

        assertEquals(railX, topX, 1e-3f)
        assertEquals(topY, topYRes, 1e-3f)
        assertEquals(railX - bulge, midX, 1e-3f)
        assertEquals(400f, midYRes, 1e-3f)
        assertEquals(railX, botX, 1e-3f)
        assertEquals(bottomY, botYRes, 1e-3f)

        for (i in -10..10) {
            val (px, py) = ScrubberArcMath.pointOnArc(geom, i / 10f)
            val dist = hypot(px - geom.circleCenterX, py - geom.centerY)
            assertEquals(geom.radiusPx, dist, 1e-2f)
        }
    }

    @Test
    fun computeArcNormalizedPosition_mapsApexToZeroAndTipsToUnitBounds() {
        val geom = ScrubberArcMath.computeArcGeometry(1000f, 100f, 700f, 120f, 1f)
        assertEquals(0f, ScrubberArcMath.computeArcNormalizedPosition(geom, 0f), 1e-5f)
        assertEquals(-1f, ScrubberArcMath.computeArcNormalizedPosition(geom, -geom.halfAngleRad), 1e-5f)
        assertEquals(1f, ScrubberArcMath.computeArcNormalizedPosition(geom, geom.halfAngleRad), 1e-5f)
        val upperHalf = ScrubberArcMath.computeArcNormalizedPosition(geom, -geom.halfAngleRad * 0.45f)
        val lowerHalf = ScrubberArcMath.computeArcNormalizedPosition(geom, geom.halfAngleRad * 0.45f)
        assertEquals(-0.5f, upperHalf, 1e-3f)
        assertEquals(0.5f, lowerHalf, 1e-3f)
    }

    @Test
    fun hybridArc_middleZoneDirectlySelectsStationaryCardsAndTipsScrollSameDirection() {
        val geom = ScrubberArcMath.computeArcGeometry(1000f, 100f, 700f, 120f, 1f)
        val step = ScrubberArcMath.computeItemAngleStep(geom, itemArcPitchPx = 120f)
        assertTrue(step in 0.06f..0.34f)

        // Inside middle direct-selection zone [-0.66, +0.66] -> zero auto-scroll velocity (list stays frozen)
        assertFalse(ScrubberArcMath.isEdgeScrollZone(0f))
        assertFalse(ScrubberArcMath.isEdgeScrollZone(0.66f))
        assertFalse(ScrubberArcMath.isEdgeScrollZone(-0.66f))
        assertEquals(0f, ScrubberArcMath.computeArcScrollVelocity(0f), 1e-5f)
        assertEquals(0f, ScrubberArcMath.computeArcScrollVelocity(0.50f), 1e-5f)
        assertEquals(0f, ScrubberArcMath.computeArcScrollVelocity(-0.66f), 1e-5f)

        // Direct pointer selection: finger angle maps 1:1 to visible card slot without moving listScrollPos.
        // Upper arc (negative angle) selects earlier tracks (< listScrollPos); lower arc (positive) selects later tracks.
        assertEquals(10f, ScrubberArcMath.resolveHoveredSlotPos(10f, 0f, step, 50), 1e-4f)
        assertEquals(8f, ScrubberArcMath.resolveHoveredSlotPos(10f, -2f * step, step, 50), 1e-4f)
        assertEquals(12f, ScrubberArcMath.resolveHoveredSlotPos(10f, 2f * step, step, 50), 1e-4f)
        assertEquals(0f, ScrubberArcMath.resolveHoveredSlotPos(1f, -4f * step, step, 50), 1e-4f)
        assertEquals(50f, ScrubberArcMath.resolveHoveredSlotPos(49f, 4f * step, step, 50), 1e-4f)

        // Outer tips (> 0.66) engage monotonic continuous scrolling in the SAME direction:
        // Top tip (< -0.66) scrolls toward earlier tracks (negative velocity);
        // Bottom tip (> +0.66) scrolls toward later tracks (positive velocity).
        assertTrue(ScrubberArcMath.isEdgeScrollZone(-0.72f))
        assertTrue(ScrubberArcMath.isEdgeScrollZone(0.72f))
        val slowDown = ScrubberArcMath.computeArcScrollVelocity(0.72f)
        val midDown = ScrubberArcMath.computeArcScrollVelocity(0.86f)
        val fastDown = ScrubberArcMath.computeArcScrollVelocity(1.0f)
        assertTrue(slowDown > 0f && slowDown < midDown && midDown < fastDown)
        assertEquals(ScrubberArcMath.DEFAULT_MAX_TRACKS_PER_SEC, fastDown, 1e-4f)

        val slowUp = ScrubberArcMath.computeArcScrollVelocity(-0.72f)
        val fastUp = ScrubberArcMath.computeArcScrollVelocity(-1.0f)
        assertEquals(-slowDown, slowUp, 1e-5f)
        assertEquals(-fastDown, fastUp, 1e-5f)
        assertTrue(abs(fastUp) <= ScrubberArcMath.DEFAULT_MAX_TRACKS_PER_SEC + 1e-4f)
    }

    @Test
    fun resolveCancelZone_neverTriggersAlongEntireCircularArcIncludingTips() {
        val geom = ScrubberArcMath.computeArcGeometry(
            railX = 1000f,
            topY = 100f,
            bottomY = 700f,
            maxBulgePx = 120f,
            bendProgress = 1f
        )
        val (enterR, exitR) = ScrubberArcMath.computeCancelRadii(geom, minEnterPx = 30f, maxEnterPx = 70f)

        // Tracing every single point along the circular arc from top tip (-1) to bottom tip (+1)
        // must remain strictly outside the center cancel zone.
        for (i in -20..20) {
            val t = i / 20f
            val (px, py) = ScrubberArcMath.pointOnArc(geom, t)
            assertFalse(
                "Arc point t=$t ($px, $py) should never trigger cancel",
                ScrubberArcMath.resolveCancelZone(geom, px, py, wasInCancelZone = false, enterR, exitR)
            )
        }
    }

    @Test
    fun resolveCancelZone_triggersWhenSlidingInwardTowardCenterPointWithHysteresis() {
        val geom = ScrubberArcMath.computeArcGeometry(
            railX = 1000f,
            topY = 100f,
            bottomY = 700f,
            maxBulgePx = 120f,
            bendProgress = 1f
        )
        val (enterR, exitR) = ScrubberArcMath.computeCancelRadii(geom, minEnterPx = 30f, maxEnterPx = 70f)
        val (cx, cy) = ScrubberArcMath.cancelCenterPoint(geom)
        assertEquals(1000f, cx, 1e-4f)
        assertEquals(400f, cy, 1e-4f)

        // On the apex (left of center by 120px) -> outside cancel
        assertFalse(ScrubberArcMath.resolveCancelZone(geom, cx - 120f, cy, wasInCancelZone = false, enterR, exitR))
        // Mid-way inward between exitR and enterR -> still outside when not yet in cancel
        val midR = (enterR + exitR) * 0.5f
        assertFalse(ScrubberArcMath.resolveCancelZone(geom, cx - midR, cy, wasInCancelZone = false, enterR, exitR))
        // Inside enterR (approaching diagonally from upper arc) -> enters cancel
        assertTrue(ScrubberArcMath.resolveCancelZone(geom, cx - enterR * 0.5f, cy - enterR * 0.5f, wasInCancelZone = false, enterR, exitR))
        // Overshooting slightly past right edge near centerY -> stays inside cancel
        assertTrue(ScrubberArcMath.resolveCancelZone(geom, cx + 25f, cy + enterR * 0.4f, wasInCancelZone = false, enterR, exitR))
        // Moving back out into hysteresis band -> remains in cancel
        assertTrue(ScrubberArcMath.resolveCancelZone(geom, cx - midR, cy, wasInCancelZone = true, enterR, exitR))
        // Moving out beyond exitR -> exits cancel
        assertFalse(ScrubberArcMath.resolveCancelZone(geom, cx - exitR - 4f, cy, wasInCancelZone = true, enterR, exitR))
    }
}
