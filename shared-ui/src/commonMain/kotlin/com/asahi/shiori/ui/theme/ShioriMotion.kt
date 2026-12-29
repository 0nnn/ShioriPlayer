package com.asahi.shiori.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Unified Shiori motion language shared across Android Phone, Samsung DeX, and Desktop.
 * Favors unhurried, lyrical physical deceleration (~460-560ms) over abrupt mechanical snaps.
 */
object ShioriMotion {
    const val SHEET_DURATION_MS = 540
    const val NAV_DURATION_MS = 460
    const val COVER_DRIFT_DURATION_MS = 520
    const val AMBIENT_BLEED_DURATION_MS = 950
    const val LYRIC_FOCUS_DURATION_MS = 580
    const val CARD_POPUP_DURATION_MS = 460
    const val MICRO_INTERACTION_MS = 220

    // Three-beat Rubato stagger offsets (ms)
    const val RUBATO_BEAT_2_DELAY_MS = 45
    const val RUBATO_BEAT_3_DELAY_MS = 95

    // Layer-1 retreat geometry when NowPlaying expands
    const val LAYER1_MIN_SCALE = 0.915f
    val LAYER1_EXPANDED_CORNER_DP = 26.dp

    val LyricalEasing: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val OvershootEasing: Easing = CubicBezierEasing(0.34f, 1.24f, 0.64f, 1f)
    val SilkEasing: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    fun <T> sheetSpring(): SpringSpec<T> = spring(
        dampingRatio = 0.90f,
        stiffness = 220f
    )

    fun <T> navSpring(): SpringSpec<T> = spring(
        dampingRatio = 0.86f,
        stiffness = 280f
    )

    fun <T> bookmarkRibbonSpring(): SpringSpec<T> = spring(
        dampingRatio = 0.72f,
        stiffness = 310f
    )

    fun <T> microSpring(): SpringSpec<T> = spring(
        dampingRatio = 0.82f,
        stiffness = 440f
    )

    fun <T> lyricalTween(durationMs: Int = SHEET_DURATION_MS, delayMs: Int = 0): TweenSpec<T> =
        tween(durationMillis = durationMs, delayMillis = delayMs, easing = LyricalEasing)

    fun layer1ScaleFor(expandProgress: Float): Float {
        val p = expandProgress.coerceIn(0f, 1f)
        return 1f - (1f - LAYER1_MIN_SCALE) * p
    }

    fun layer1CornerFor(expandProgress: Float): Dp {
        val p = expandProgress.coerceIn(0f, 1f)
        return LAYER1_EXPANDED_CORNER_DP * p
    }
}
