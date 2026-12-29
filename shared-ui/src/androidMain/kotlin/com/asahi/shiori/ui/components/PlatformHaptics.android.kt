package com.asahi.shiori.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

@Composable
actual fun rememberPlatformHapticClick(): () -> Unit {
    val view = LocalView.current
    val enabled = LocalHapticEnabled.current
    return remember(view, enabled) {
        {
            if (enabled) {
                val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    HapticFeedbackConstants.CONFIRM
                } else {
                    HapticFeedbackConstants.VIRTUAL_KEY
                }
                view.performHapticFeedback(constant)
            }
        }
    }
}

@Composable
actual fun rememberPlatformHapticTick(): () -> Unit {
    val view = LocalView.current
    val enabled = LocalHapticEnabled.current
    return remember(view, enabled) {
        {
            if (enabled) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
        }
    }
}

@Composable
actual fun rememberPlatformHapticLongClick(): () -> Unit {
    val view = LocalView.current
    val enabled = LocalHapticEnabled.current
    return remember(view, enabled) {
        {
            if (enabled) {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
        }
    }
}

actual fun platformSupportsBlur(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
