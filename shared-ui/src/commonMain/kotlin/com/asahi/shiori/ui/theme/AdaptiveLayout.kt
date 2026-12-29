package com.asahi.shiori.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.max

/**
 * Adaptive window metrics and grid/sidebar layout helpers.
 *
 * The stable pane-width pattern, adaptive sidebar sizing heuristic, and
 * [calculateAdaptiveImageLayout] formula are adapted from XiaoZhi0729/Sonify
 * (https://github.com/XiaoZhi0729/Sonify — `AdaptiveImageLayout.kt` & `SonifyAdaptiveSidebar.kt`).
 */
enum class WindowWidthClass {
    COMPACT,
    MEDIUM,
    EXPANDED
}

@Immutable
data class ShioriWindowMetrics(
    val widthDp: Dp = 412.dp,
    val heightDp: Dp = 915.dp
) {
    val widthClass: WindowWidthClass = when {
        widthDp >= 840.dp -> WindowWidthClass.EXPANDED
        widthDp >= 600.dp -> WindowWidthClass.MEDIUM
        else -> WindowWidthClass.COMPACT
    }

    val isLandscape: Boolean
        get() = widthDp > heightDp

    val isTablet: Boolean
        get() = minOf(widthDp, heightDp) >= 600.dp

    /** True on tablets or large wide windows where the collapsible iPad-style sidebar is shown. */
    val useTabletSidebar: Boolean
        get() = isTablet && widthDp >= 700.dp

    /** True on landscape phones (wide but short) where the compact vertical navigation rail is shown. */
    val useCompactRail: Boolean
        get() = !useTabletSidebar && widthDp >= 600.dp

    /** True whenever navigation moves off the bottom edge (either tablet sidebar or compact rail). */
    val useNavigationRail: Boolean
        get() = useTabletSidebar || useCompactRail

    /** True when Settings renders as a two-pane master-detail split view. */
    val useTwoPaneSettings: Boolean
        get() = widthDp >= 840.dp

    val useTwoPaneNowPlaying: Boolean
        get() = (isLandscape && widthDp >= 600.dp) ||
            (widthDp >= 720.dp && widthDp.value >= heightDp.value * 0.9f)

    val gridColumns: Int
        get() = when {
            widthDp >= 1100.dp -> 5
            widthDp >= 840.dp -> 4
            widthDp >= 600.dp -> 3
            else -> 2
        }
}

/**
 * Computes the adaptive tablet sidebar width based on viewport dimensions.
 * Adapted from `sonifyAdaptiveSidebarWidth` in XiaoZhi0729/Sonify.
 */
fun computeAdaptiveSidebarWidth(widthDp: Dp, heightDp: Dp): Dp {
    val isPortrait = widthDp < heightDp
    val maxWidth = if (isPortrait) 244.dp else 264.dp
    return (widthDp * 0.24f).coerceIn(212.dp, maxWidth)
}

/**
 * Result of dividing an adaptive horizontal rail or grid container into equal-sized cards
 * without shrinking cards below a minimum legible cover size.
 *
 * Adapted from `AdaptiveImageLayout` in XiaoZhi0729/Sonify.
 */
@Immutable
data class AdaptiveImageLayout(
    val itemCount: Int,
    val itemSize: Dp,
    val pageSize: Dp
)

/**
 * Calculates how many square cards fit cleanly inside [containerWidth] while guaranteeing
 * each card is at least [minImageSize], distributing any remaining horizontal width evenly.
 *
 * Adapted from `calculateAdaptiveImageLayout` in XiaoZhi0729/Sonify.
 */
fun calculateAdaptiveImageLayout(
    containerWidth: Dp,
    startPadding: Dp = 0.dp,
    endPadding: Dp = 0.dp,
    minImageSize: Dp = 148.dp,
    spacing: Dp = 14.dp
): AdaptiveImageLayout {
    val safeMinImageSize = minImageSize.coerceAtLeast(1.dp)
    val safeSpacing = spacing.coerceAtLeast(0.dp)
    val availableWidth = (containerWidth - startPadding - endPadding).coerceAtLeast(0.dp)
    val itemCount = max(
        1,
        floor((availableWidth.value + safeSpacing.value) / (safeMinImageSize.value + safeSpacing.value))
            .toInt()
    )
    val itemSize = if (itemCount == 1) {
        availableWidth.coerceAtLeast(safeMinImageSize)
    } else {
        ((availableWidth.value - (itemCount - 1) * safeSpacing.value) / itemCount)
            .coerceAtLeast(safeMinImageSize.value)
            .dp
    }
    return AdaptiveImageLayout(
        itemCount = itemCount,
        itemSize = itemSize,
        pageSize = itemSize + safeSpacing
    )
}

val LocalWindowMetrics = staticCompositionLocalOf { ShioriWindowMetrics() }

/**
 * Stable target width of the primary content pane (Dp) after accounting for the tablet sidebar
 * or navigation rail target state. Kept steady during sidebar collapse/expand animations so
 * grids and horizontal rails do not thrash mid-transition (inspired by XiaoZhi0729/Sonify).
 */
val LocalStablePaneWidthDp = compositionLocalOf { Dp.Unspecified }

/**
 * True when the tablet floating top navigation capsule is visible over the top center of the
 * content pane so [com.asahi.shiori.ui.components.FlamingoTitleBar] suppresses its centered
 * small title to avoid visual overlap (inspired by XiaoZhi0729/Sonify).
 */
val LocalTopTabBarActive = compositionLocalOf { false }
