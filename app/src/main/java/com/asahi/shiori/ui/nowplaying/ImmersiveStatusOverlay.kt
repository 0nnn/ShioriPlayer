package com.asahi.shiori.ui.nowplaying

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.asahi.shiori.ui.components.effects.overlayEffect
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Immutable
data class AmbientSystemStatus(
    val timeText: String,
    val batteryPercent: Int,
    val isCharging: Boolean
)

fun formatAmbientClock(
    nowMillis: Long,
    is24Hour: Boolean,
    locale: Locale = Locale.getDefault()
): String {
    val pattern = if (is24Hour) "HH:mm" else "h:mm"
    return SimpleDateFormat(pattern, locale).format(Date(nowMillis))
}

fun parseBatteryStatus(
    level: Int,
    scale: Int,
    status: Int,
    plugged: Int
): Pair<Int, Boolean> {
    val percent = if (level >= 0 && scale > 0) {
        ((level * 100f) / scale.toFloat()).roundToInt().coerceIn(0, 100)
    } else {
        -1
    }
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        (status == BatteryManager.BATTERY_STATUS_FULL && plugged != 0)
    return percent to charging
}

private fun readCurrentAmbientStatus(context: Context, batteryIntent: Intent? = null): AmbientSystemStatus {
    val is24Hour = DateFormat.is24HourFormat(context)
    val timeText = formatAmbientClock(System.currentTimeMillis(), is24Hour)
    val intent = batteryIntent ?: runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    val (percent, charging) = if (intent != null) {
        parseBatteryStatus(
            level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1),
            scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
            status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1),
            plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        )
    } else {
        -1 to false
    }
    return AmbientSystemStatus(
        timeText = timeText,
        batteryPercent = percent,
        isCharging = charging
    )
}

@Composable
fun rememberAmbientSystemStatus(enabled: Boolean): AmbientSystemStatus {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var status by remember(context, enabled) {
        mutableStateOf(
            if (enabled) readCurrentAmbientStatus(context) else AmbientSystemStatus("", -1, false)
        )
    }

    DisposableEffect(enabled, context, lifecycleOwner) {
        if (!enabled) {
            return@DisposableEffect onDispose {}
        }
        status = readCurrentAmbientStatus(context)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val batteryIntent = if (intent?.action == Intent.ACTION_BATTERY_CHANGED) intent else null
                status = readCurrentAmbientStatus(context, batteryIntent)
            }
        }
        runCatching {
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                status = readCurrentAmbientStatus(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    return status
}

@Composable
fun ImmersiveStatusOverlay(
    visible: Boolean,
    dimmed: Boolean,
    topPillOffsetDp: Dp,
    cutoutTopDp: Dp,
    startPaddingDp: Dp,
    endPaddingDp: Dp,
    modifier: Modifier = Modifier
) {
    val status = rememberAmbientSystemStatus(enabled = visible)
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val focusAlpha by animateFloatAsState(
        targetValue = if (dimmed) 0.42f else 1f,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "ambient_status_focus_alpha"
    )

    val topPadding = (topPillOffsetDp - 8.25.dp).coerceAtLeast(cutoutTopDp + 2.dp)
    val physicalPadding = PaddingValues(
        start = if (isRtl) endPaddingDp else startPaddingDp,
        end = if (isRtl) startPaddingDp else endPaddingDp,
        top = topPadding
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(300, easing = FastOutSlowInEasing)) +
            slideInVertically(tween(320, easing = EaseOutQuart)) { -it / 2 },
        exit = fadeOut(tween(180, easing = FastOutSlowInEasing)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(physicalPadding)
                .height(20.dp)
                .graphicsLayer { alpha = focusAlpha },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Top-left minimalist clock
            AnimatedContent(
                targetState = status.timeText,
                transitionSpec = {
                    (fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                        slideInVertically(tween(260, easing = EaseOutQuart)) { it / 4 }) togetherWith
                        (fadeOut(tween(160, easing = FastOutSlowInEasing)) +
                            slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { -it / 4 })
                },
                label = "ambient_clock_tick"
            ) { clockText ->
                Text(
                    text = clockText,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.4.sp,
                    color = Color.White.copy(alpha = 0.64f),
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    modifier = Modifier.overlayEffect()
                )
            }

            // Top-right minimalist battery percentage + custom capsule icon
            if (status.batteryPercent in 0..100) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    AnimatedVisibility(
                        visible = status.isCharging,
                        enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.75f, animationSpec = tween(220, easing = EaseOutQuart)),
                        exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.75f, animationSpec = tween(160))
                    ) {
                        AmbientChargingGlyph(
                            color = Color(0xD96AE89C),
                            modifier = Modifier.size(width = 7.dp, height = 10.dp)
                        )
                    }
                    Text(
                        text = "${status.batteryPercent}%",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.60f),
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                        modifier = Modifier.overlayEffect()
                    )
                    AmbientBatteryGlyph(
                        percent = status.batteryPercent,
                        isCharging = status.isCharging,
                        modifier = Modifier.size(width = 22.dp, height = 10.5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AmbientChargingGlyph(
    color: Color,
    modifier: Modifier = Modifier
) {
    val boltPath = remember { Path() }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        boltPath.reset()
        boltPath.moveTo(w * 0.60f, 0f)
        boltPath.lineTo(w * 0.12f, h * 0.56f)
        boltPath.lineTo(w * 0.48f, h * 0.56f)
        boltPath.lineTo(w * 0.36f, h)
        boltPath.lineTo(w * 0.90f, h * 0.42f)
        boltPath.lineTo(w * 0.54f, h * 0.42f)
        boltPath.close()
        drawPath(path = boltPath, color = color)
    }
}

@Composable
private fun AmbientBatteryGlyph(
    percent: Int,
    isCharging: Boolean,
    modifier: Modifier = Modifier
) {
    val fillFraction by animateFloatAsState(
        targetValue = (percent.coerceIn(0, 100) / 100f),
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 260f),
        label = "ambient_battery_fill"
    )
    val fillColor by animateColorAsState(
        targetValue = when {
            isCharging -> Color(0xD96AE89C)
            percent <= 15 -> Color(0xE0FF6B6B)
            percent <= 20 -> Color(0xE0FFB84D)
            else -> Color.White.copy(alpha = 0.78f)
        },
        animationSpec = tween(durationMillis = 300),
        label = "ambient_battery_color"
    )

    Canvas(modifier = modifier) {
        val strokePx = 1.1.dp.toPx()
        val bodyW = 19.5.dp.toPx().coerceAtMost(size.width - 2.dp.toPx())
        val bodyH = size.height
        val cornerPx = 2.8.dp.toPx()
        val halfStroke = strokePx * 0.5f
        val outlineColor = Color.White.copy(alpha = 0.50f)

        // Outer rounded battery frame
        drawRoundRect(
            color = outlineColor,
            topLeft = Offset(halfStroke, halfStroke),
            size = Size(bodyW - strokePx, bodyH - strokePx),
            cornerRadius = CornerRadius(cornerPx, cornerPx),
            style = Stroke(width = strokePx)
        )

        // Positive terminal nub on the right
        val nubX = bodyW + 1.4.dp.toPx()
        val nubHalfH = (4.2.dp.toPx() * 0.5f).coerceAtMost(bodyH * 0.35f)
        val centerY = bodyH * 0.5f
        drawLine(
            color = outlineColor,
            start = Offset(nubX, centerY - nubHalfH),
            end = Offset(nubX, centerY + nubHalfH),
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Inner battery fill bar
        val insetPx = 2.dp.toPx()
        val maxFillW = (bodyW - insetPx * 2f).coerceAtLeast(0f)
        val fillH = (bodyH - insetPx * 2f).coerceAtLeast(0f)
        val fillW = (maxFillW * fillFraction).coerceAtLeast(if (percent > 0) 1.5.dp.toPx() else 0f)
        if (fillW > 0f && fillH > 0f) {
            drawRoundRect(
                color = fillColor,
                topLeft = Offset(insetPx, insetPx),
                size = Size(fillW.coerceAtMost(maxFillW), fillH),
                cornerRadius = CornerRadius(1.4.dp.toPx(), 1.4.dp.toPx())
            )
        }
    }
}
