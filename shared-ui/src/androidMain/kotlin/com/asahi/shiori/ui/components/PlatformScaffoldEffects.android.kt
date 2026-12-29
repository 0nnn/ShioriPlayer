package com.asahi.shiori.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cormor.overscroll.core.overScrollVertical
import com.cormor.overscroll.core.rememberOverscrollFlingBehavior
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials

actual class PlatformBarBlurState(val hazeState: HazeState)

@Composable
actual fun rememberPlatformBarBlurState(key: Any?): PlatformBarBlurState =
    remember(key) { PlatformBarBlurState(HazeState()) }

actual fun Modifier.platformBarBlurSource(
    state: PlatformBarBlurState,
    enabled: Boolean
): Modifier = if (enabled) this.hazeSource(state.hazeState) else this

@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
actual fun Modifier.platformBarBlurBackdrop(
    state: PlatformBarBlurState?,
    surfaceColor: Color,
    enabled: Boolean
): Modifier = if (enabled && state != null) {
    this.hazeEffect(
        state = state.hazeState,
        style = HazeMaterials.thick(surfaceColor).copy(
            blurRadius = 32.dp,
            backgroundColor = surfaceColor,
            tints = listOf(HazeTint(surfaceColor.copy(alpha = 0.7f)))
        )
    )
} else {
    this.background(surfaceColor)
}

actual fun Modifier.platformOverScrollVertical(): Modifier = this.overScrollVertical()

@Composable
actual fun rememberPlatformOverscrollFlingBehavior(
    getScrollState: () -> ScrollableState
): FlingBehavior = rememberOverscrollFlingBehavior(getScrollState = getScrollState)

@Composable
actual fun platformStatusBarTopPadding(): Dp =
    WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
