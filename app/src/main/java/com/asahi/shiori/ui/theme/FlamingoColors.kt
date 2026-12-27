package com.asahi.shiori.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class FlamingoColors(
    val primary: Color,
    val background: Color,
    val groupedBackground: Color,
    val cardBackground: Color,
    val surfaceElevated: Color,
    val onBackground: Color,
    val textSecondary: Color,
    val divider: Color,
    val controlTrackInactive: Color,
    val switchTrackOff: Color,
    val switchTrackOn: Color,
    val isDark: Boolean
)

val LightFlamingoColors = FlamingoColors(
    primary = Color(0xFFF54047),
    background = Color(0xFFFFFFFF),
    groupedBackground = Color(0xFFF2F1F6),
    cardBackground = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFF5F5F7),
    onBackground = Color(0xFF000000),
    textSecondary = Color(0xFF88878E),
    divider = Color(0x1F000000),
    controlTrackInactive = Color(0x24000000),
    switchTrackOff = Color(0xFFE5E5EA),
    switchTrackOn = Color(0xFF34C759),
    isDark = false
)

val DarkFlamingoColors = FlamingoColors(
    primary = Color(0xFFE64366),
    background = Color(0xFF000000),
    groupedBackground = Color(0xFF000002),
    cardBackground = Color(0xFF1C1C1E),
    surfaceElevated = Color(0xFF2C2C2E),
    onBackground = Color(0xFFFFFFFF),
    textSecondary = Color(0xFF8E8D93),
    divider = Color(0x24FFFFFF),
    controlTrackInactive = Color(0x2EFFFFFF),
    switchTrackOff = Color(0xFF39393D),
    switchTrackOn = Color(0xFF30D158),
    isDark = true
)

val LocalFlamingoColors = staticCompositionLocalOf { LightFlamingoColors }
