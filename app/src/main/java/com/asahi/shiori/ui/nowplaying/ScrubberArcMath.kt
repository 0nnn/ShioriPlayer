package com.asahi.shiori.ui.nowplaying

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/**
 * Exact circular-arc geometry and position-driven shuttle velocity helpers for the
 * landscape right-edge scrubber track picker.
 *
 * When [bendProgress] is 0, the track degenerates cleanly into the straight vertical rail
 * at [railX] from [centerY] - [halfHeight] to [centerY] + [halfHeight].
 * As [bendProgress] approaches 1, the midpoint bulges leftward by [maxBulgePx] while both
 * endpoints remain anchored on [railX], defining a true circular arc whose center lies to
 * the right of the rail.
 */
data class ScrubberArcGeometry(
    val railX: Float,
    val centerY: Float,
    val halfHeight: Float,
    val bulgePx: Float,
    val radiusPx: Float,
    val circleCenterX: Float,
    val halfAngleRad: Float,
    val isStraight: Boolean
)

object ScrubberArcMath {
    private const val STRAIGHT_EPSILON_PX = 0.75f
    const val DEFAULT_ACTIVE_SPAN_RATIO: Float = 0.90f
    /** Central 66% of the arc (`[-0.66, +0.66]`) is stationary direct pointer selection; outer 34% at tips auto-scrolls the list. */
    const val DEFAULT_EDGE_SCROLL_THRESHOLD: Float = 0.66f
    const val DEFAULT_MIN_TRACKS_PER_SEC: Float = 1.8f
    const val DEFAULT_MAX_TRACKS_PER_SEC: Float = 7.5f

    fun computeArcGeometry(
        railX: Float,
        topY: Float,
        bottomY: Float,
        maxBulgePx: Float,
        bendProgress: Float
    ): ScrubberArcGeometry {
        val safeTop = minOf(topY, bottomY)
        val safeBottom = maxOf(topY, bottomY)
        val halfH = ((safeBottom - safeTop) * 0.5f).coerceAtLeast(1f)
        val centerY = (safeTop + safeBottom) * 0.5f
        val clampedBulge = (maxBulgePx.coerceAtLeast(0f) * bendProgress.coerceIn(0f, 1f))
            .coerceAtMost(halfH * 0.92f)

        if (clampedBulge < STRAIGHT_EPSILON_PX || halfH <= 1f) {
            return ScrubberArcGeometry(
                railX = railX,
                centerY = centerY,
                halfHeight = halfH,
                bulgePx = 0f,
                radiusPx = Float.POSITIVE_INFINITY,
                circleCenterX = Float.POSITIVE_INFINITY,
                halfAngleRad = 0f,
                isStraight = true
            )
        }

        val radius = (halfH * halfH + clampedBulge * clampedBulge) / (2f * clampedBulge)
        val circleCenterX = railX + (radius - clampedBulge)
        val halfAngle = (2.0 * atan2(clampedBulge.toDouble(), halfH.toDouble())).toFloat()
        return ScrubberArcGeometry(
            railX = railX,
            centerY = centerY,
            halfHeight = halfH,
            bulgePx = clampedBulge,
            radiusPx = radius,
            circleCenterX = circleCenterX,
            halfAngleRad = halfAngle,
            isStraight = false
        )
    }

    /**
     * Angular spacing between adjacent song cards along the arc circle.
     */
    fun computeItemAngleStep(geom: ScrubberArcGeometry, itemArcPitchPx: Float): Float {
        if (geom.isStraight || !geom.radiusPx.isFinite()) return 0.16f
        return (itemArcPitchPx / geom.radiusPx).coerceIn(0.06f, 0.34f)
    }

    /**
     * Evaluates a point along the arc for normalized parameter [normalizedT] in [-1f, 1f],
     * where -1 is the top endpoint, 0 is the leftmost apex, and +1 is the bottom endpoint.
     */
    fun pointOnArc(geom: ScrubberArcGeometry, normalizedT: Float): Pair<Float, Float> {
        val t = normalizedT.coerceIn(-1f, 1f)
        if (geom.isStraight) {
            return geom.railX to (geom.centerY + t * geom.halfHeight)
        }
        return pointAtAngle(geom, t * geom.halfAngleRad)
    }

    /**
     * Evaluates a point on the arc circle at signed angle [angleRad] measured from the
     * leftmost apex (negative = upper half, 0 = apex, positive = lower half).
     */
    fun pointAtAngle(geom: ScrubberArcGeometry, angleRad: Float): Pair<Float, Float> {
        if (geom.isStraight || !geom.radiusPx.isFinite()) {
            return geom.railX to geom.centerY
        }
        val x = geom.circleCenterX - geom.radiusPx * cos(angleRad)
        val y = geom.centerY + geom.radiusPx * sin(angleRad)
        return x to y
    }

    /**
     * Computes the signed polar angle of the finger projected onto the circular arc relative
     * to its center of curvature. Negative angles correspond to the upper arc; positive angles
     * to the lower arc. Moving along the circular arc maps linearly to arc-length progress.
     */
    fun fingerAngleRad(geom: ScrubberArcGeometry, fingerX: Float, fingerY: Float): Float {
        if (geom.isStraight || !geom.circleCenterX.isFinite()) return 0f
        val dx = (geom.circleCenterX - fingerX).coerceAtLeast(1f)
        val dy = fingerY - geom.centerY
        return atan2(dy.toDouble(), dx.toDouble()).toFloat()
    }

    /**
     * Maps the finger's polar angle along the arc into a normalized position in [-1f, 1f].
     * - `[-edgeThreshold, +edgeThreshold]`: stationary list, direct 1:1 pointer selection.
     * - `[-1f, -edgeThreshold)` / `(+edgeThreshold, +1f]`: continuous list scroll near tips.
     */
    fun computeArcNormalizedPosition(
        geom: ScrubberArcGeometry,
        fingerAngleRad: Float,
        activeSpanRatio: Float = DEFAULT_ACTIVE_SPAN_RATIO
    ): Float {
        if (geom.isStraight || geom.halfAngleRad <= 1e-4f) return 0f
        val effectiveSpan = (geom.halfAngleRad * activeSpanRatio.coerceIn(0.25f, 1f)).coerceAtLeast(1e-4f)
        return (fingerAngleRad / effectiveSpan).coerceIn(-1f, 1f)
    }

    /**
     * Returns true when [normalizedPos] lies in either outer tip continuous-scroll zone.
     */
    fun isEdgeScrollZone(
        normalizedPos: Float,
        edgeThreshold: Float = DEFAULT_EDGE_SCROLL_THRESHOLD
    ): Boolean {
        val safeThreshold = edgeThreshold.coerceIn(0.20f, 0.90f)
        return abs(normalizedPos.coerceIn(-1f, 1f)) > safeThreshold
    }

    /**
     * Maps the finger's arc angle directly onto the visible song slot sitting beside it.
     * Because [listScrollPos] stays frozen while the finger moves inside the middle zone,
     * pulling back from an edge auto-scroll zone never drags the list backward.
     */
    fun resolveHoveredSlotPos(
        listScrollPos: Float,
        fingerAngleRad: Float,
        itemAngleStep: Float,
        lastIndex: Int
    ): Float {
        val safeStep = itemAngleStep.coerceAtLeast(1e-3f)
        val safeLast = lastIndex.coerceAtLeast(0).toFloat()
        return (listScrollPos + fingerAngleRad / safeStep).coerceIn(0f, safeLast)
    }

    /**
     * Edge auto-scroll velocity in tracks per second.
     * - Inside `[-edgeThreshold, +edgeThreshold]` (middle direct-selection zone): returns `0f`.
     * - Top tip (`< -edgeThreshold`, earlier tracks sit at top): negative velocity (scrolls toward earlier tracks).
     * - Bottom tip (`> +edgeThreshold`, later tracks sit at bottom): positive velocity (scrolls toward later tracks).
     */
    fun computeArcScrollVelocity(
        normalizedPos: Float,
        edgeThreshold: Float = DEFAULT_EDGE_SCROLL_THRESHOLD,
        minTracksPerSec: Float = DEFAULT_MIN_TRACKS_PER_SEC,
        maxTracksPerSec: Float = DEFAULT_MAX_TRACKS_PER_SEC
    ): Float {
        val clamped = normalizedPos.coerceIn(-1f, 1f)
        val mag = abs(clamped)
        val safeThreshold = edgeThreshold.coerceIn(0.20f, 0.90f)
        if (mag <= safeThreshold) return 0f
        val ratio = ((mag - safeThreshold) / (1f - safeThreshold)).coerceIn(0f, 1f)
        val curved = ratio.toDouble().pow(1.65).toFloat()
        val speed = minTracksPerSec + (maxTracksPerSec - minTracksPerSec) * curved
        return sign(clamped) * speed
    }

    /**
     * Returns the visible inner center point inside the concave opening of the arc
     * (the midpoint of the original vertical rail chord).
     */
    fun cancelCenterPoint(geom: ScrubberArcGeometry): Pair<Float, Float> {
        return geom.railX to geom.centerY
    }

    /**
     * Computes `(enterRadiusPx, exitRadiusPx)` around [cancelCenterPoint] such that the
     * entire circular arc (apex and both tips) lies strictly outside the cancel zone.
     */
    fun computeCancelRadii(
        geom: ScrubberArcGeometry,
        minEnterPx: Float,
        maxEnterPx: Float
    ): Pair<Float, Float> {
        val bulge = geom.bulgePx.coerceAtLeast(1f)
        val upperEnterCap = minOf(maxEnterPx, bulge * 0.60f).coerceAtLeast(1f)
        val lowerEnterCap = minOf(minEnterPx, upperEnterCap)
        val enterR = (bulge * 0.46f).coerceIn(lowerEnterCap, upperEnterCap)
        val exitR = (enterR * 1.28f).coerceAtMost(bulge * 0.78f).coerceAtLeast(enterR)
        return enterR to exitR
    }

    /**
     * Radial distance from the finger to the arc's inner center point `(railX, centerY)`.
     * Overshooting to the right of `railX` clamps `dx = 0` so swiping into the right bezel
     * near `centerY` stays cleanly anchored inside the center zone.
     */
    fun distanceToCancelCenter(
        geom: ScrubberArcGeometry,
        fingerX: Float,
        fingerY: Float
    ): Float {
        val dx = (fingerX - geom.railX).coerceAtMost(0f)
        val dy = fingerY - geom.centerY
        return hypot(dx, dy)
    }

    /**
     * Hysteresis cancel-zone evaluator around the arc's inner center point `(railX, centerY)`.
     * Sliding anywhere along the circular arc (including top and bottom tips) remains far
     * outside this zone, while pulling radially inward toward the center point enters cancel.
     */
    fun resolveCancelZone(
        geom: ScrubberArcGeometry,
        fingerX: Float,
        fingerY: Float,
        wasInCancelZone: Boolean,
        enterRadiusPx: Float,
        exitRadiusPx: Float
    ): Boolean {
        val dist = distanceToCancelCenter(geom, fingerX, fingerY)
        val safeExit = exitRadiusPx.coerceAtLeast(enterRadiusPx)
        return if (wasInCancelZone) {
            dist < safeExit
        } else {
            dist <= enterRadiusPx
        }
    }
}
