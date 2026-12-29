package com.asahi.shiori.ui.theme

import androidx.compose.runtime.Composable

/**
 * Platform hook for synchronizing system status/navigation bar icon appearance with
 * [FlamingoTheme] (applied on Android, no-op on Desktop).
 */
@Composable
internal expect fun PlatformSystemBarsEffect(
    useDark: Boolean,
    forceDarkSystemBars: Boolean
)
