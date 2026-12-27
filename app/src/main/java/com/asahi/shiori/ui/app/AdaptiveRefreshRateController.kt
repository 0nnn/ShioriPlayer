package com.asahi.shiori.ui.app

import android.app.Activity
import android.os.Build
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay

/**
 * Experimental adaptive refresh rate (ARR) hint controller.
 *
 * Boosts to high refresh rate while the user is actively interacting (touch/drag/fling)
 * and steps down to normal/low refresh rate during idle ambient playback to reduce power
 * draw on 120 Hz+ panels. Restores system default immediately when disabled or disposed.
 */
@Composable
fun rememberAdaptiveRefreshRateModifier(
    enabled: Boolean,
    isNowPlayingExpanded: Boolean,
    isPlaying: Boolean,
    hasAmbientMotion: Boolean,
    view: View,
    activity: Activity?,
    rotationBoostKey: Any? = null
): Modifier {
    var lastTouchMs by remember { mutableLongStateOf(0L) }
    var isTouchingOrHot by remember { mutableStateOf(false) }
    var lastRotationKey by remember { mutableStateOf(rotationBoostKey) }
    var isRotationBoosting by remember { mutableStateOf(false) }

    LaunchedEffect(rotationBoostKey) {
        if (lastRotationKey == rotationBoostKey) return@LaunchedEffect
        lastRotationKey = rotationBoostKey
        isRotationBoosting = true
        delay(ROTATION_BOOST_HOLD_MS)
        isRotationBoosting = false
    }

    LaunchedEffect(enabled, lastTouchMs) {
        if (!enabled) {
            isTouchingOrHot = false
            return@LaunchedEffect
        }
        if (lastTouchMs == 0L) return@LaunchedEffect
        isTouchingOrHot = true
        delay(INTERACTION_HOLD_MS)
        isTouchingOrHot = false
    }

    DisposableEffect(
        enabled,
        isTouchingOrHot,
        isRotationBoosting,
        isNowPlayingExpanded,
        isPlaying,
        hasAmbientMotion,
        view,
        activity
    ) {
        if (isRotationBoosting) {
            applyRefreshRateHint(
                view = view,
                activity = activity,
                isHighDemand = true,
                isIdleStatic = false
            )
        } else if (enabled) {
            applyRefreshRateHint(
                view = view,
                activity = activity,
                isHighDemand = isTouchingOrHot,
                isIdleStatic = isNowPlayingExpanded && !isPlaying && !hasAmbientMotion
            )
        } else {
            resetRefreshRateHint(view = view, activity = activity)
        }
        onDispose {
            if (enabled || isRotationBoosting) {
                resetRefreshRateHint(view = view, activity = activity)
            }
        }
    }

    return if (enabled) {
        Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial)
                    lastTouchMs = System.nanoTime()
                }
            }
        }
    } else {
        Modifier
    }
}

private fun applyRefreshRateHint(
    view: View,
    activity: Activity?,
    isHighDemand: Boolean,
    isIdleStatic: Boolean
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        val category = when {
            isHighDemand -> View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
            isIdleStatic -> View.REQUESTED_FRAME_RATE_CATEGORY_LOW
            else -> View.REQUESTED_FRAME_RATE_CATEGORY_NORMAL
        }
        view.setRequestedFrameRate(category)
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val window = activity?.window ?: return
        val targetHz = if (isHighDemand) 0f else 60f
        if (window.attributes.preferredRefreshRate != targetHz) {
            val lp = window.attributes
            lp.preferredRefreshRate = targetHz
            window.attributes = lp
        }
    }
}

private fun resetRefreshRateHint(view: View, activity: Activity?) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        view.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT)
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val window = activity?.window ?: return
        if (window.attributes.preferredRefreshRate != 0f) {
            val lp = window.attributes
            lp.preferredRefreshRate = 0f
            window.attributes = lp
        }
    }
}

private const val INTERACTION_HOLD_MS = 1500L
private const val ROTATION_BOOST_HOLD_MS = 650L
