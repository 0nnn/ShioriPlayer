package com.asahi.shiori.ui.nowplaying

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.ui.components.CoverQuality
import com.asahi.shiori.ui.components.FlamingoCoverImage
import com.asahi.shiori.ui.components.hairlineBorder
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Full-overlay circular-arc progress rail & outer curved queue wheel shown when the user
 * long-presses the right-edge landscape scrubber and pulls left.
 */
@Composable
internal fun VerticalScrubberArcOverlay(
    isArcActive: Boolean,
    isCancelZone: Boolean,
    bendProgress: Float,
    wheelReveal: Float,
    displayFraction: Float,
    railXInRoot: Float,
    railTopYInRoot: Float,
    railBottomYInRoot: Float,
    maxBulgePx: Float,
    scrollPos: Float,
    selectedDisplayPos: Int,
    itemArcPitchPx: Float,
    fingerAngleRad: Float,
    normalizedThumbPos: Float,
    queue: List<Track>,
    displayIndices: List<Int>,
    currentIndex: Int,
    leftSafeMarginPx: Float,
    modifier: Modifier = Modifier
) {
    if (bendProgress <= 0.004f && wheelReveal <= 0.004f) return

    val density = LocalDensity.current
    val smoothScrollPos = scrollPos
    val smoothSelectedPos by animateFloatAsState(
        targetValue = selectedDisplayPos.toFloat(),
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 880f, visibilityThreshold = 0.002f),
        label = "arc_selected_pos"
    )
    val smoothFingerAngle by animateFloatAsState(
        targetValue = fingerAngleRad,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 920f, visibilityThreshold = 0.001f),
        label = "arc_thumb_angle"
    )
    val smoothNormPos by animateFloatAsState(
        targetValue = normalizedThumbPos,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 700f, visibilityThreshold = 0.002f),
        label = "arc_thumb_norm_pos"
    )
    val cancelDim by animateFloatAsState(
        targetValue = if (isCancelZone) 0.46f else 1f,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "arc_cancel_dim"
    )

    val currentGeom = ScrubberArcMath.computeArcGeometry(
        railX = railXInRoot,
        topY = railTopYInRoot,
        bottomY = railBottomYInRoot,
        maxBulgePx = maxBulgePx,
        bendProgress = bendProgress
    )
    val fullGeom = ScrubberArcMath.computeArcGeometry(
        railX = railXInRoot,
        topY = railTopYInRoot,
        bottomY = railBottomYInRoot,
        maxBulgePx = maxBulgePx,
        bendProgress = 1f
    )

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isShort = maxHeight < 460.dp
        val cardWidth = minOf(maxWidth * 0.44f, 332.dp).coerceAtLeast(204.dp)
        val cardHeight = if (isShort) 52.dp else 58.dp
        val cardWidthPx = with(density) { cardWidth.toPx() }
        val cardHeightPx = with(density) { cardHeight.toPx() }
        val baseOuterGapPx = with(density) { 24.dp.toPx() }
        val fanExtraGapPx = with(density) { 2.5.dp.toPx() }
        val slideOffsetPx = with(density) { 42.dp.toPx() }
        val rowShape = remember { FlamingoRoundedCornerShape(14.dp) }

        // Atmospheric scrim over the blurred lyrics backdrop (lightens in cancel zone)
        val scrimAlpha = (0.36f * wheelReveal * (0.50f + 0.50f * cancelDim)).coerceIn(0f, 0.42f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Black.copy(alpha = scrimAlpha * 0.72f),
                        0.55f to Color.Black.copy(alpha = scrimAlpha),
                        1f to Color.Black.copy(alpha = scrimAlpha * 0.90f)
                    )
                )
        )

        // Outer (left / convex) curved song list
        val itemAngleStep = ScrubberArcMath.computeItemAngleStep(fullGeom, itemArcPitchPx)
        if (wheelReveal > 0.01f && displayIndices.isNotEmpty() && !fullGeom.isStraight) {
            val safeSelectedIdx = selectedDisplayPos.coerceIn(0, displayIndices.lastIndex)
            val minVisible = (floor(smoothScrollPos).toInt() - 5).coerceAtLeast(0)
            val maxVisible = (ceil(smoothScrollPos).toInt() + 5).coerceAtMost(displayIndices.lastIndex)

            for (displayPos in minVisible..maxVisible) {
                val originalIdx = displayIndices.getOrNull(displayPos) ?: continue
                val track = queue.getOrNull(originalIdx) ?: continue
                val offset = displayPos - smoothScrollPos
                val alphaRad = offset * itemAngleStep
                if (abs(alphaRad) > fullGeom.halfAngleRad * 1.16f) continue

                val (arcX, arcY) = ScrubberArcMath.pointAtAngle(fullGeom, alphaRad)
                val focusDist = abs(displayPos - smoothSelectedPos)
                val rawFocus = (1f - focusDist).coerceIn(0f, 1f)
                val smoothFocus = rawFocus * rawFocus * (3f - 2f * rawFocus)
                val edgeRatio = (abs(alphaRad) / fullGeom.halfAngleRad.coerceAtLeast(0.01f)).coerceIn(0f, 1.2f)
                val edgeFade = (1f - ((edgeRatio - 0.72f) / 0.44f).coerceIn(0f, 1f))
                val itemScale = 0.89f + 0.13f * smoothFocus
                val itemAlpha = ((0.64f + 0.36f * smoothFocus) * edgeFade * wheelReveal * cancelDim)
                    .coerceIn(0f, 1f)
                if (itemAlpha <= 0.01f) continue

                val outerGap = baseOuterGapPx + abs(offset) * fanExtraGapPx
                val cardRightX = arcX - outerGap
                val cardLeftX = (cardRightX - cardWidthPx).coerceAtLeast(leftSafeMarginPx)
                val cardTopY = arcY - cardHeightPx * 0.5f
                val isCandidate = displayPos == safeSelectedIdx && !isCancelZone
                val isCurrentPlaying = originalIdx == currentIndex

                key(originalIdx) {
                    Row(
                        modifier = Modifier
                            .graphicsLayer {
                                translationX = cardLeftX + (1f - wheelReveal) * slideOffsetPx
                                translationY = cardTopY
                                scaleX = itemScale
                                scaleY = itemScale
                                alpha = itemAlpha
                                transformOrigin = TransformOrigin(1f, 0.5f)
                            }
                            .width(cardWidth)
                            .height(cardHeight)
                            .clip(rowShape)
                            .background(Color.White.copy(alpha = 0.17f * smoothFocus))
                            .then(
                                if (smoothFocus > 0.30f) {
                                    Modifier.hairlineBorder(
                                        shape = rowShape,
                                        color = Color.White.copy(alpha = 0.26f * smoothFocus),
                                        overlayColor = Color.White.copy(alpha = 0.18f * smoothFocus)
                                    )
                                } else {
                                    Modifier
                                }
                            )
                            .padding(start = 8.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FlamingoCoverImage(
                            uri = track.artworkUri,
                            cornerRadius = 8.dp,
                            quality = CoverQuality.THUMB,
                            shadowAlpha = if (isCandidate) 0.24f else 0f,
                            modifier = Modifier.size(if (isShort) 38.dp else 42.dp)
                        )
                        Spacer(modifier = Modifier.width(11.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                fontSize = if (isShort) 14.sp else 15.sp,
                                lineHeight = if (isShort) 18.sp else 19.sp,
                                fontWeight = if (smoothFocus > 0.45f) FontWeight.SemiBold else FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.66f + 0.34f * smoothFocus),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(1.dp))
                            Text(
                                text = track.artist,
                                fontSize = if (isShort) 11.5.sp else 12.5.sp,
                                lineHeight = if (isShort) 15.sp else 16.sp,
                                color = Color.White.copy(alpha = 0.44f + 0.24f * smoothFocus),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isCurrentPlaying) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.65f + 0.35f * smoothFocus))
                            )
                        }
                    }
                }
            }
        }

        // Morphing progress bar -> leftward circular arc canvas
        val arcPath = remember { Path() }
        val progressPath = remember { Path() }
        val velocityTrailPath = remember { Path() }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val steps = 36
            arcPath.reset()
            for (i in 0..steps) {
                val t = -1f + 2f * (i.toFloat() / steps.toFloat())
                val (px, py) = ScrubberArcMath.pointOnArc(currentGeom, t)
                if (i == 0) arcPath.moveTo(px, py) else arcPath.lineTo(px, py)
            }

            val strokeW = (6f + 2f * bendProgress).dp.toPx()

            // 1. Soft ambient glow behind the bent arc
            if (bendProgress > 0.04f) {
                drawPath(
                    path = arcPath,
                    color = Color.White.copy(alpha = 0.09f * bendProgress * cancelDim),
                    style = Stroke(width = strokeW + 10.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // 2. Primary arc / rail track
            drawPath(
                path = arcPath,
                color = Color.White.copy(alpha = (0.24f + 0.16f * bendProgress) * (0.65f + 0.35f * cancelDim)),
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )

            // 3. Crossfade: top-down playback fill fades out smoothly while arc sheen fades in
            val fillFade = (1f - bendProgress * 1.45f).coerceIn(0f, 1f)
            if (fillFade > 0.01f && displayFraction > 0.002f) {
                val fillSteps = (steps * displayFraction).roundToInt().coerceAtLeast(1)
                progressPath.reset()
                for (i in 0..fillSteps) {
                    val frac = (i.toFloat() / fillSteps.toFloat()) * displayFraction
                    val t = -1f + 2f * frac
                    val (px, py) = ScrubberArcMath.pointOnArc(currentGeom, t)
                    if (i == 0) progressPath.moveTo(px, py) else progressPath.lineTo(px, py)
                }
                drawPath(
                    path = progressPath,
                    color = Color.White.copy(alpha = 0.85f * fillFade),
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }

            val arcCoreAlpha = ((bendProgress - 0.12f) / 0.88f).coerceIn(0f, 1f) * cancelDim
            if (arcCoreAlpha > 0.01f && !currentGeom.isStraight) {
                // 4. Subtle slot tick marks along the arc
                if (displayIndices.isNotEmpty() && !fullGeom.isStraight) {
                    val minTick = (floor(smoothScrollPos).toInt() - 5).coerceAtLeast(0)
                    val maxTick = (ceil(smoothScrollPos).toInt() + 5).coerceAtMost(displayIndices.lastIndex)
                    for (idx in minTick..maxTick) {
                        val offset = idx - smoothScrollPos
                        val ratio = (offset * itemAngleStep) / fullGeom.halfAngleRad.coerceAtLeast(0.01f)
                        if (abs(ratio) > 0.92f) continue
                        val (tx, ty) = ScrubberArcMath.pointOnArc(currentGeom, ratio)
                        val focus = (1f - abs(idx - smoothSelectedPos)).coerceIn(0f, 1f)
                        drawCircle(
                            color = Color.White.copy(alpha = (0.28f + 0.62f * focus) * arcCoreAlpha),
                            radius = (1.5f + 1.6f * focus).dp.toPx(),
                            center = Offset(tx, ty)
                        )
                    }
                }

                // 5. Dynamic pointer tick on the arc facing the directly selected song card
                val selectedRatio = (((smoothSelectedPos - smoothScrollPos) * itemAngleStep) /
                    fullGeom.halfAngleRad.coerceAtLeast(0.01f)).coerceIn(-0.92f, 0.92f)
                val (selX, selY) = ScrubberArcMath.pointOnArc(currentGeom, selectedRatio)
                val pointerLen = 9.dp.toPx()
                val pointerStartX = selX - strokeW * 0.5f - 4.dp.toPx()
                drawLine(
                    color = Color.White.copy(alpha = 0.92f * arcCoreAlpha),
                    start = Offset(pointerStartX, selY),
                    end = Offset(pointerStartX - pointerLen, selY),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round
                )

                // 6. Subtle zone boundary markers separating middle direct-selection band from tip auto-scroll zones
                val edgeThreshold = ScrubberArcMath.DEFAULT_EDGE_SCROLL_THRESHOLD
                val edgeBoundaryAngle = currentGeom.halfAngleRad * ScrubberArcMath.DEFAULT_ACTIVE_SPAN_RATIO * edgeThreshold
                val markerRadius = 2.1.dp.toPx()
                for (sign in floatArrayOf(-1f, 1f)) {
                    val (mx, my) = ScrubberArcMath.pointAtAngle(currentGeom, sign * edgeBoundaryAngle)
                    drawCircle(
                        color = Color.White.copy(alpha = 0.42f * arcCoreAlpha),
                        radius = markerRadius,
                        center = Offset(mx, my)
                    )
                }

                // 7. Directional velocity trail when finger enters either outer tip auto-scroll zone
                val clampedAngle = smoothFingerAngle.coerceIn(
                    -currentGeom.halfAngleRad * 0.94f,
                    currentGeom.halfAngleRad * 0.94f
                )
                val absNorm = abs(smoothNormPos).coerceIn(0f, 1f)
                val edgeIntensity = ((absNorm - edgeThreshold) / (1f - edgeThreshold)).coerceIn(0f, 1f)
                if (edgeIntensity > 0.02f && abs(clampedAngle) > edgeBoundaryAngle) {
                    val startAngle = if (clampedAngle < 0f) -edgeBoundaryAngle else edgeBoundaryAngle
                    val trailSteps = 14
                    velocityTrailPath.reset()
                    for (i in 0..trailSteps) {
                        val frac = i.toFloat() / trailSteps.toFloat()
                        val a = startAngle + (clampedAngle - startAngle) * frac
                        val (tx, ty) = ScrubberArcMath.pointAtAngle(currentGeom, a)
                        if (i == 0) velocityTrailPath.moveTo(tx, ty) else velocityTrailPath.lineTo(tx, ty)
                    }
                    drawPath(
                        path = velocityTrailPath,
                        color = Color.White.copy(alpha = (0.36f + 0.56f * edgeIntensity) * arcCoreAlpha),
                        style = Stroke(width = strokeW * 0.92f, cap = StrokeCap.Round)
                    )
                }

                // 8. Luminous finger bead riding smoothly along the circular arc
                val beadAlpha = if (isCancelZone) 0.25f * arcCoreAlpha else 0.96f * arcCoreAlpha
                val (beadX, beadY) = ScrubberArcMath.pointAtAngle(currentGeom, clampedAngle)
                drawCircle(
                    color = Color.Black.copy(alpha = 0.28f * beadAlpha),
                    radius = 7.5.dp.toPx(),
                    center = Offset(beadX, beadY)
                )
                drawCircle(
                    color = Color.White.copy(alpha = beadAlpha),
                    radius = 5.5.dp.toPx(),
                    center = Offset(beadX, beadY)
                )

                // 8. Inner center-point cancel target (slide inward toward center & release to cancel)
                val (centerX, centerY) = ScrubberArcMath.cancelCenterPoint(fullGeom)
                val cancelFocus = ((1f - cancelDim) / 0.54f).coerceIn(0f, 1f)
                val ringRadius = (11f + 5f * cancelFocus).dp.toPx()
                val coreDotRadius = (3.0f + 1.4f * cancelFocus).dp.toPx()
                val ringReveal = ((bendProgress - 0.15f) / 0.85f).coerceIn(0f, 1f)
                if (ringReveal > 0.01f) {
                    if (cancelFocus > 0.02f) {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.16f * cancelFocus * ringReveal),
                            radius = ringRadius + 5.dp.toPx(),
                            center = Offset(centerX, centerY)
                        )
                    }
                    drawCircle(
                        color = Color.White.copy(alpha = (0.20f + 0.52f * cancelFocus) * ringReveal),
                        radius = ringRadius,
                        center = Offset(centerX, centerY),
                        style = Stroke(width = (1.2f + 0.8f * cancelFocus).dp.toPx())
                    )
                    if (cancelFocus > 0.35f) {
                        val crossHalf = 4.2.dp.toPx() * cancelFocus
                        val crossColor = Color.White.copy(alpha = 0.92f * cancelFocus * ringReveal)
                        val crossW = 1.8.dp.toPx()
                        drawLine(
                            color = crossColor,
                            start = Offset(centerX - crossHalf, centerY - crossHalf),
                            end = Offset(centerX + crossHalf, centerY + crossHalf),
                            strokeWidth = crossW,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = crossColor,
                            start = Offset(centerX + crossHalf, centerY - crossHalf),
                            end = Offset(centerX - crossHalf, centerY + crossHalf),
                            strokeWidth = crossW,
                            cap = StrokeCap.Round
                        )
                    } else {
                        drawCircle(
                            color = Color.White.copy(alpha = (0.34f + 0.32f * cancelFocus) * ringReveal),
                            radius = coreDotRadius,
                            center = Offset(centerX, centerY)
                        )
                    }
                }
            }
        }

        // Subtle cancel hint pill when sliding inward toward the arc's inner center point
        val cancelPillShape = remember { RoundedCornerShape(50) }
        AnimatedVisibility(
            visible = isArcActive && isCancelZone,
            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.90f, animationSpec = tween(180, easing = EaseOutQuart)),
            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.92f, animationSpec = tween(140)),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = with(density) { (maxWidth.toPx() - railXInRoot).coerceAtLeast(0f).toDp() } + 30.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(cancelPillShape)
                    .background(Color.Black.copy(alpha = 0.42f))
                    .hairlineBorder(
                        shape = cancelPillShape,
                        color = Color.White.copy(alpha = 0.22f),
                        overlayColor = Color.White.copy(alpha = 0.14f)
                    )
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.nowplaying_arc_cancel_hint),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.88f)
                )
            }
        }
    }
}
