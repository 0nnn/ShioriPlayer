package com.asahi.shiori.ui.theme

import androidx.compose.runtime.Composable

@Composable
internal actual fun PlatformSystemBarsEffect(
    useDark: Boolean,
    forceDarkSystemBars: Boolean
) {
    // Desktop window chrome is managed by the host OS / window frame.
}
