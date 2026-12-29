package com.asahi.shiori.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

actual class PlatformBarBlurState

@Composable
actual fun rememberPlatformBarBlurState(key: Any?): PlatformBarBlurState =
    remember(key) { PlatformBarBlurState() }

actual fun Modifier.platformBarBlurSource(
    state: PlatformBarBlurState,
    enabled: Boolean
): Modifier = this

@Composable
actual fun Modifier.platformBarBlurBackdrop(
    state: PlatformBarBlurState?,
    surfaceColor: Color,
    enabled: Boolean
): Modifier = this.background(surfaceColor.copy(alpha = 0.94f))

actual fun Modifier.platformOverScrollVertical(): Modifier = this

@Composable
actual fun rememberPlatformOverscrollFlingBehavior(
    getScrollState: () -> ScrollableState
): FlingBehavior = ScrollableDefaults.flingBehavior()

@Composable
actual fun platformStatusBarTopPadding(): Dp = 0.dp
