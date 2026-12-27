package com.asahi.shiori.ui.nowplaying

import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.R
import com.asahi.shiori.playback.SleepTimerPresets
import com.asahi.shiori.ui.components.FlamingoHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Stable
internal class SleepTimerLandscapeGestureState(
    private val scope: CoroutineScope,
    private val densityPx: (Dp) -> Float
) {
    var isActive by mutableStateOf(false)
        private set
    var inCancelZone by mutableStateOf(true)
        private set
    var selectedPresetIndex by mutableIntStateOf(-1)
        private set
    var selectedMinutes by mutableStateOf<Int?>(null)
        private set
    var tensionFraction by mutableFloatStateOf(0f)
        private set
    var coverRectInRoot by mutableStateOf(Rect.Zero)
        private set

    private val revealAnim = Animatable(0f)
    private val recoilAnim = Animatable(0f)

    val reveal: Float get() = revealAnim.value
    val recoilPulse: Float get() = recoilAnim.value
    val backdropBlurDp: Dp get() = (14f * revealAnim.value).dp

    private var rootWidthPx: Float = 0f

    fun updateRootWidth(widthPx: Float) {
        rootWidthPx = widthPx
    }

    fun handleStart(
        coverRect: Rect,
        fingerInRoot: Offset,
        hapticEnabled: Boolean,
        view: View
    ) {
        coverRectInRoot = coverRect
        isActive = true
        inCancelZone = true
        selectedPresetIndex = -1
        selectedMinutes = null
        tensionFraction = 0f
        FlamingoHaptics.tick(view, hapticEnabled)
        scope.launch {
            revealAnim.animateTo(1f, spring(dampingRatio = 0.84f, stiffness = 460f))
        }
        handleMove(fingerInRoot, hapticEnabled, view)
    }

    fun handleMove(
        fingerInRoot: Offset,
        hapticEnabled: Boolean,
        view: View
    ) {
        if (!isActive) return
        val railStartX = coverRectInRoot.right + densityPx(28.dp)
        val railEndX = (rootWidthPx - densityPx(44.dp)).coerceAtLeast(railStartX + densityPx(120.dp))
        val cancelBoundaryX = coverRectInRoot.right + densityPx(8.dp)

        val result = SleepTimerMath.resolveRulerSelection(
            fingerX = fingerInRoot.x,
            cancelBoundaryX = cancelBoundaryX,
            railStartX = railStartX,
            railEndX = railEndX
        )
        val changedDetent = result.inCancelZone != inCancelZone || result.presetIndex != selectedPresetIndex
        inCancelZone = result.inCancelZone
        selectedPresetIndex = result.presetIndex
        selectedMinutes = result.minutes
        tensionFraction = result.normalizedFraction
        if (changedDetent) {
            FlamingoHaptics.tick(view, hapticEnabled)
        }
    }

    fun handleEnd(
        hapticEnabled: Boolean,
        view: View,
        onStartSleepTimer: (Int) -> Unit,
        onCancelSleepTimer: () -> Unit
    ) {
        if (!isActive) return
        val minutes = if (inCancelZone) null else selectedMinutes
        isActive = false
        if (minutes != null) {
            FlamingoHaptics.click(view, hapticEnabled)
            onStartSleepTimer(minutes)
            scope.launch {
                recoilAnim.snapTo(1f)
                recoilAnim.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 360f))
            }
        } else {
            onCancelSleepTimer()
        }
        scope.launch {
            revealAnim.animateTo(0f, tween(durationMillis = 190, easing = FastOutSlowInEasing))
        }
    }

    fun handleCancel() {
        if (!isActive) return
        isActive = false
        scope.launch {
            revealAnim.animateTo(0f, tween(durationMillis = 160, easing = FastOutSlowInEasing))
        }
    }
}

@Composable
internal fun rememberSleepTimerLandscapeGestureState(): SleepTimerLandscapeGestureState {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    return remember(scope, density) {
        SleepTimerLandscapeGestureState(
            scope = scope,
            densityPx = { dp -> with(density) { dp.toPx() } }
        )
    }
}

/**
 * Scheme-B tension-ribbon & knurled watch-crown ruler overlay for landscape long-press cover gesture.
 * Ultra-minimal copy: numeric readout only ("30 min" / "取消"), relying on tactile spring & tick visual grammar.
 */
@Composable
internal fun SleepTimerLandscapeOverlay(
    state: SleepTimerLandscapeGestureState,
    modifier: Modifier = Modifier
) {
    val reveal = state.reveal
    if (reveal <= 0.004f) return

    val density = LocalDensity.current
    val smoothFraction by animateFloatAsState(
        targetValue = if (state.inCancelZone) 0f else state.tensionFraction,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 560f, visibilityThreshold = 0.001f),
        label = "sleep_timer_tension_fraction"
    )
    val cancelDim by animateFloatAsState(
        targetValue = if (state.inCancelZone) 0.55f else 1f,
        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
        label = "sleep_timer_cancel_dim"
    )

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val cover = state.coverRectInRoot
        if (cover.width <= 1f || widthPx <= 1f) return@BoxWithConstraints

        val railStartX = cover.right + with(density) { 28.dp.toPx() }
        val railEndX = (widthPx - with(density) { 44.dp.toPx() }).coerceAtLeast(railStartX + with(density) { 120.dp.toPx() })
        val railW = (railEndX - railStartX).coerceAtLeast(1f)
        val railY = cover.center.y.coerceIn(heightPx * 0.28f, heightPx * 0.72f)
        val capsulePadX = with(density) { 16.dp.toPx() }
        val capsuleHalfH = with(density) { 28.dp.toPx() }

        // Atmospheric scrim
        val scrimAlpha = (0.54f * reveal * (0.65f + 0.35f * cancelDim)).coerceIn(0f, 0.58f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Black.copy(alpha = scrimAlpha * 0.76f),
                        0.55f to Color.Black.copy(alpha = scrimAlpha),
                        1f to Color.Black.copy(alpha = scrimAlpha * 0.86f)
                    )
                )
        )

        val tensionPath = remember { Path() }
        val harmonicPath = remember { Path() }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = reveal }
        ) {
            val anchorX = cover.right - 4.dp.toPx()
            val capsuleRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx())

            // 1. Liquid-glass ruler capsule
            drawRoundRect(
                color = Color(0xBD181921),
                topLeft = Offset(railStartX - capsulePadX, railY - capsuleHalfH),
                size = Size(railW + capsulePadX * 2f, capsuleHalfH * 2f),
                cornerRadius = capsuleRadius
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.14f),
                topLeft = Offset(railStartX - capsulePadX, railY - capsuleHalfH),
                size = Size(railW + capsulePadX * 2f, capsuleHalfH * 2f),
                cornerRadius = capsuleRadius,
                style = Stroke(width = 0.8.dp.toPx())
            )

            // 2. Knurled crown ticks (4 subdivisions per preset interval = 28 intervals, 29 ticks)
            val presets = SleepTimerPresets.MINUTES
            val subDiv = 4
            val totalIntervals = (presets.size - 1) * subDiv
            val majorHalfH = 8.5.dp.toPx()
            val minorHalfH = 4.dp.toPx()
            for (i in 0..totalIntervals) {
                val t = i.toFloat() / totalIntervals.toFloat()
                val tx = railStartX + railW * t
                val isMajor = i % subDiv == 0
                val lit = !state.inCancelZone && t <= smoothFraction + 0.008f
                val halfH = if (isMajor) majorHalfH else minorHalfH
                val strokeAlpha = when {
                    lit && isMajor -> 0.94f
                    lit -> 0.56f
                    isMajor -> 0.26f
                    else -> 0.12f
                }
                drawLine(
                    color = Color.White.copy(alpha = strokeAlpha),
                    start = Offset(tx, railY - halfH),
                    end = Offset(tx, railY + halfH),
                    strokeWidth = (if (isMajor) 1.5.dp else 1.dp).toPx(),
                    cap = StrokeCap.Round
                )
            }

            // 3. Tension hairspring curve connecting cover right edge -> current notch
            val thumbX = if (state.inCancelZone) cover.center.x else railStartX + railW * smoothFraction
            val bendPx = if (state.inCancelZone) 0f else (10.dp.toPx() + 18.dp.toPx() * smoothFraction)
            tensionPath.rewind()
            tensionPath.moveTo(anchorX, railY)
            tensionPath.quadraticTo(
                (anchorX + thumbX) * 0.5f,
                railY - bendPx,
                thumbX,
                railY
            )
            drawPath(
                path = tensionPath,
                color = Color.White.copy(alpha = if (state.inCancelZone) 0.24f else 0.88f),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )

            // Secondary harmonic counter-coil
            if (!state.inCancelZone && smoothFraction > 0.04f) {
                harmonicPath.rewind()
                harmonicPath.moveTo(anchorX, railY)
                harmonicPath.quadraticTo(
                    (anchorX + thumbX) * 0.5f,
                    railY + bendPx * 0.52f,
                    thumbX,
                    railY
                )
                drawPath(
                    path = harmonicPath,
                    color = Color.White.copy(alpha = 0.26f),
                    style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // 4. Mechanical thumb needle pill
            if (!state.inCancelZone) {
                val pillW = 5.5.dp.toPx()
                val pillH = 28.dp.toPx()
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.24f),
                    topLeft = Offset(thumbX - pillW * 0.9f, railY - pillH * 0.55f),
                    size = Size(pillW * 1.8f, pillH * 1.1f),
                    cornerRadius = CornerRadius(pillW, pillW)
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(thumbX - pillW * 0.5f, railY - pillH * 0.5f),
                    size = Size(pillW, pillH),
                    cornerRadius = CornerRadius(pillW * 0.5f, pillW * 0.5f)
                )
            }
        }

        // Minimal numeric readout above capsule (zero explanatory prose)
        val readoutText = if (state.inCancelZone || state.selectedMinutes == null) {
            stringResource(id = R.string.sleep_timer_cancel_short)
        } else {
            "${state.selectedMinutes} min"
        }
        val readoutCenterX = railStartX + railW * 0.5f
        val readoutTopY = (railY - capsuleHalfH - with(density) { 46.dp.toPx() }).coerceAtLeast(with(density) { 20.dp.toPx() })
        val readoutHalfW = with(density) { 80.dp.toPx() }
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        x = (readoutCenterX - readoutHalfW).roundToInt(),
                        y = readoutTopY.roundToInt()
                    )
                }
                .width(160.dp)
                .graphicsLayer { alpha = reveal },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = readoutText,
                style = TextStyle(
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                    letterSpacing = (-0.4).sp,
                    color = Color.White.copy(alpha = if (state.inCancelZone) 0.46f else 0.96f)
                )
            )
        }

        // Sparse anchor numerals below ruler: 10, 30, 60, 120
        val sparseIndices = listOf(0, 3, 5, 7)
        val presets = SleepTimerPresets.MINUTES
        val labelY = railY + capsuleHalfH + with(density) { 10.dp.toPx() }
        val labelHalfW = with(density) { 18.dp.toPx() }
        for (si in sparseIndices) {
            val mins = presets.getOrNull(si) ?: continue
            val t = si.toFloat() / (presets.size - 1).toFloat()
            val lx = railStartX + railW * t
            val isCurrent = !state.inCancelZone && state.selectedPresetIndex == si
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (lx - labelHalfW).roundToInt(),
                            y = labelY.roundToInt()
                        )
                    }
                    .width(36.dp)
                    .graphicsLayer { alpha = reveal },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$mins",
                    style = TextStyle(
                        fontSize = 12.sp,
                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                        fontFeatureSettings = "tnum",
                        color = Color.White.copy(alpha = if (isCurrent) 0.95f else 0.38f)
                    )
                )
            }
        }
    }
}
