package com.asahi.shiori.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.asahi.shiori.domain.model.ThemeMode
import com.asahi.shiori.ui.components.LocalHapticEnabled

private val LightMaterialColors = lightColorScheme(
    primary = LightFlamingoColors.primary,
    onPrimary = LightFlamingoColors.background,
    secondary = LightFlamingoColors.groupedBackground,
    onSecondary = LightFlamingoColors.cardBackground,
    tertiary = LightFlamingoColors.primary,
    background = LightFlamingoColors.background,
    onBackground = LightFlamingoColors.onBackground,
    surface = LightFlamingoColors.cardBackground,
    onSurface = LightFlamingoColors.onBackground,
    surfaceVariant = LightFlamingoColors.surfaceElevated,
    onSurfaceVariant = LightFlamingoColors.textSecondary,
    surfaceContainerLowest = LightFlamingoColors.background,
    surfaceContainerLow = LightFlamingoColors.cardBackground,
    surfaceContainer = LightFlamingoColors.surfaceElevated,
    surfaceContainerHigh = LightFlamingoColors.surfaceElevated,
    surfaceContainerHighest = LightFlamingoColors.groupedBackground,
    outline = LightFlamingoColors.divider,
    outlineVariant = LightFlamingoColors.divider
)

private val DarkMaterialColors = darkColorScheme(
    primary = DarkFlamingoColors.primary,
    onPrimary = DarkFlamingoColors.onBackground,
    secondary = DarkFlamingoColors.groupedBackground,
    onSecondary = DarkFlamingoColors.cardBackground,
    tertiary = DarkFlamingoColors.primary,
    background = DarkFlamingoColors.background,
    onBackground = DarkFlamingoColors.onBackground,
    surface = DarkFlamingoColors.cardBackground,
    onSurface = DarkFlamingoColors.onBackground,
    surfaceVariant = DarkFlamingoColors.surfaceElevated,
    onSurfaceVariant = DarkFlamingoColors.textSecondary,
    surfaceContainerLowest = DarkFlamingoColors.background,
    surfaceContainerLow = DarkFlamingoColors.cardBackground,
    surfaceContainer = DarkFlamingoColors.surfaceElevated,
    surfaceContainerHigh = DarkFlamingoColors.surfaceElevated,
    surfaceContainerHighest = DarkFlamingoColors.groupedBackground,
    outline = DarkFlamingoColors.divider,
    outlineVariant = DarkFlamingoColors.divider
)

object FlamingoTheme {
    val colors: FlamingoColors
        @Composable
        @ReadOnlyComposable
        get() = LocalFlamingoColors.current
}

@Composable
fun FlamingoTheme(
    themeMode: ThemeMode = ThemeMode.AUTO,
    hapticEnabled: Boolean = true,
    forceDarkSystemBars: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.AUTO -> systemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val flamingoColors = if (useDark) DarkFlamingoColors else LightFlamingoColors
    val materialColors = if (useDark) DarkMaterialColors else LightMaterialColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            val lightIcons = forceDarkSystemBars || useDark
            controller.isAppearanceLightStatusBars = !lightIcons
            controller.isAppearanceLightNavigationBars = !lightIcons
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
        }
    }

    CompositionLocalProvider(
        LocalFlamingoColors provides flamingoColors,
        LocalHapticEnabled provides hapticEnabled
    ) {
        MaterialTheme(
            colorScheme = materialColors,
            typography = Typography,
            content = content
        )
    }
}

private fun Context.findActivity(): Activity? {
    var cur: Context? = this
    while (cur is ContextWrapper) {
        if (cur is Activity) return cur
        cur = cur.baseContext
    }
    return null
}
