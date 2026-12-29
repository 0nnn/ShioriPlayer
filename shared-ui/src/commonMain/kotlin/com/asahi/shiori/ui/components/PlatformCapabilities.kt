package com.asahi.shiori.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Form factor classification shared across Android phone, tablet / Samsung DeX, and Desktop.
 * Shared UI components adapt interaction idioms (e.g., swipe-to-dismiss vs PC collapse + Esc + F11)
 * cleanly from this single source of truth instead of duplicating screens per platform.
 */
enum class ShioriFormFactor {
    PHONE,
    TABLET_DEX,
    DESKTOP;

    val isDesktopClass: Boolean
        get() = this == DESKTOP || this == TABLET_DEX

    val supportsPointerHover: Boolean
        get() = this == DESKTOP || this == TABLET_DEX
}

/**
 * Platform host capabilities bridged into `:shared-ui` so shared screens (NowPlaying, Settings,
 * Library) can invoke window fullscreen, clipboard, external links, or feedback banners without
 * coupling `:shared-ui` to Swing/AWT or Android Context.
 */
@Immutable
data class ShioriPlatformHost(
    val formFactor: ShioriFormFactor = ShioriFormFactor.DESKTOP,
    val isFullscreen: Boolean = false,
    val supportsFullscreenToggle: Boolean = false,
    val onToggleFullscreen: () -> Unit = {},
    val onCopyToClipboard: (label: String, text: String) -> Unit = { _, _ -> },
    val onOpenExternalUrl: (url: String) -> Unit = {},
    val onShowMessage: (message: String) -> Unit = {}
)

val LocalShioriFormFactor = staticCompositionLocalOf { ShioriFormFactor.DESKTOP }

val LocalShioriPlatformHost = staticCompositionLocalOf { ShioriPlatformHost() }
