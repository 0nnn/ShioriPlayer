package com.asahi.shiori.ui.components

import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

/**
 * Platform-bridged frosted bar blur holder (Haze on Android, lightweight solid/translucent backdrop on Desktop).
 */
expect class PlatformBarBlurState

@Composable
expect fun rememberPlatformBarBlurState(key: Any?): PlatformBarBlurState

expect fun Modifier.platformBarBlurSource(
    state: PlatformBarBlurState,
    enabled: Boolean
): Modifier

@Composable
expect fun Modifier.platformBarBlurBackdrop(
    state: PlatformBarBlurState?,
    surfaceColor: Color,
    enabled: Boolean
): Modifier

/**
 * Platform vertical overscroll spring modifier (Cormor spring overscroll on Android, no-op on Desktop).
 */
expect fun Modifier.platformOverScrollVertical(): Modifier

@Composable
expect fun rememberPlatformOverscrollFlingBehavior(
    getScrollState: () -> ScrollableState
): FlingBehavior

@Composable
expect fun platformStatusBarTopPadding(): Dp
