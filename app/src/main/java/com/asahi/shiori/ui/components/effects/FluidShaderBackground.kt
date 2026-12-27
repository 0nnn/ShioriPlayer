package com.asahi.shiori.ui.components.effects

import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.FluidQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val FLUID_AGSL_SOURCE = """
uniform float2 uResolution;
uniform float uTime;
uniform float4 uColor0;
uniform float4 uColor1;
uniform float4 uColor2;
uniform float4 uColor3;
uniform float uBlur;
uniform float uAudio;
uniform float uAudioScale;
uniform float uQuality;

float2 rot(float2 p, float a) {
    float c = cos(a);
    float s = sin(a);
    return float2(c * p.x - s * p.y, s * p.x + c * p.y);
}

float hash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uResolution, float2(1.0, 1.0));
    float2 centered = uv - 0.5;
    float aspect = uResolution.x / max(uResolution.y, 1.0);
    centered.x *= aspect;

    float zoom = 1.0 - (uAudio * 0.07 * uAudioScale);
    float2 p = centered * zoom;

    float t = uTime;
    float invBlur = 1.0 / max(uBlur, 0.35);
    float warpAmt = mix(0.18, 0.48, clamp(uBlur * 0.5, 0.0, 1.0));

    // Quality tiers:
    // LOW (0.25): 1 octave, 3 blobs
    // BALANCED (0.60): 2 octaves, 4 blobs
    // HIGH (0.85): 3 domain-warped octaves, 4 blobs + subtle sheen
    // NATIVE (1.0): 3 octaves + harmonic swirl + anti-banding grain dither
    float n1 = noise(p * (1.7 * invBlur) + float2(t * 0.22, -t * 0.16));
    float n2 = n1;
    if (uQuality > 0.45) {
        n2 = noise(rot(p, 0.78) * (2.5 * invBlur) + float2(-t * 0.19, t * 0.26));
    }
    float2 wp = p + float2(n1 - 0.5, n2 - 0.5) * warpAmt;
    if (uQuality > 0.75) {
        float n3 = noise(rot(wp, -0.55) * (3.4 * invBlur) + float2(t * 0.13, t * 0.17));
        wp += float2(n3 - 0.5, (n1 - n3) * 0.5) * (warpAmt * 0.42);
    }
    if (uQuality > 0.95) {
        wp = rot(wp, sin(t * 0.14 + length(p) * 1.4) * 0.16);
    }

    // Keep portrait blob orbits comfortably inside viewport bounds
    float orbitX = min(aspect, 1.0) * 0.36;
    float orbitY = 0.34;
    float2 c0 = float2(sin(t * 0.37) * orbitX, cos(t * 0.29) * orbitY);
    float2 c1 = float2(cos(t * 0.33 + 1.7) * orbitX * 1.08, sin(t * 0.41 + 0.6) * orbitY * 0.92);
    float2 c2 = float2(sin(t * 0.27 + 3.1) * orbitX, sin(t * 0.29 + 2.2) * orbitY * 1.05);
    float2 c3 = float2(cos(t * 0.21 + 4.5) * orbitX * 0.95, cos(t * 0.35 + 1.1) * orbitY);

    float spread = mix(0.30, 0.68, clamp(uBlur * 0.55, 0.0, 1.0));
    float invSpread2 = 1.0 / (spread * spread);
    float w0 = exp(-dot(wp - c0, wp - c0) * invSpread2);
    float w1 = exp(-dot(wp - c1, wp - c1) * invSpread2);
    float w2 = exp(-dot(wp - c2, wp - c2) * invSpread2);
    float w3 = (uQuality > 0.45) ? exp(-dot(wp - c3, wp - c3) * invSpread2) : 0.0;

    float totalW = w0 + w1 + w2 + w3 + 0.001;
    float3 col = (uColor0.rgb * w0 + uColor1.rgb * w1 + uColor2.rgb * w2 + uColor3.rgb * w3) / totalW;

    float lumaBoost = 1.0 + uAudio * 0.16;
    if (uQuality > 0.75) {
        lumaBoost += smoothstep(0.35, 0.85, n2) * 0.07;
    }
    float vignette = smoothstep(1.30, 0.12, length(centered));
    col = col * lumaBoost * mix(0.46, 0.82, vignette);

    if (uQuality > 0.95) {
        float dither = (hash21(fragCoord + fract(t) * 37.0) - 0.5) * (1.5 / 255.0);
        col += dither;
    }

    col = clamp(col, 0.0, 0.82);
    return half4(half3(col), 1.0);
}
"""

private data class Palette4(
    val c0: Color = Color(0xFF2D2246),
    val c1: Color = Color(0xFF1A344D),
    val c2: Color = Color(0xFF4A2542),
    val c3: Color = Color(0xFF1B2433)
)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
fun FluidShaderBackground(
    artworkUri: Uri?,
    isPlaying: Boolean,
    isVisible: Boolean,
    settings: AppSettings,
    audioLevelProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val paletteState = remember { mutableStateOf(Palette4()) }

    LaunchedEffect(artworkUri) {
        if (artworkUri == null) {
            paletteState.value = Palette4()
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val req = ImageRequest.Builder(context)
                    .data(artworkUri)
                    .size(64)
                    .allowHardware(false)
                    .build()
                val res = SingletonImageLoader.get(context).execute(req)
                if (res is SuccessResult) {
                    extractFourColors(res.image.toBitmap())
                } else {
                    null
                }
            }.getOrNull()
        }
        if (extracted != null) {
            paletteState.value = extracted
        }
    }

    val c0 by animateColorAsState(paletteState.value.c0, tween(700), label = "fluid_c0")
    val c1 by animateColorAsState(paletteState.value.c1, tween(700), label = "fluid_c1")
    val c2 by animateColorAsState(paletteState.value.c2, tween(700), label = "fluid_c2")
    val c3 by animateColorAsState(paletteState.value.c3, tween(700), label = "fluid_c3")

    val shader = remember {
        runCatching { RuntimeShader(FLUID_AGSL_SOURCE) }.getOrNull()
    }
    if (shader == null) {
        Canvas(modifier = modifier.fillMaxSize()) { drawRect(Color(0xFF1B2433)) }
        return
    }

    val timeState = remember { mutableFloatStateOf(0f) }
    val audioState = remember { mutableFloatStateOf(0f) }
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val isActive = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && isVisible

    val manualAdjust = settings.fluidShaderManualAdjust
    val blurStrength = if (manualAdjust) settings.fluidShaderBlurStrength else 1.0f
    val animSpeed = if (manualAdjust) settings.fluidShaderAnimSpeed else 1.0f
    val audioResponse = if (manualAdjust) settings.fluidShaderAudioResponse else 1.0f
    val audioScaleEnabled = settings.fluidShaderAudioScale
    val qualityValue = when (settings.fluidShaderQuality) {
        FluidQuality.LOW -> 0.25f
        FluidQuality.BALANCED -> 0.60f
        FluidQuality.HIGH -> 0.85f
        FluidQuality.NATIVE -> 1.0f
    }

    // Pause frame clock completely when hidden; keep gentle ambient drift when visible & paused
    LaunchedEffect(isActive, isPlaying, animSpeed, audioResponse) {
        if (!isActive) {
            audioState.floatValue = 0f
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val targetAudio = if (isPlaying) {
                        (audioLevelProvider() * audioResponse).coerceIn(0f, 1.5f)
                    } else {
                        0f
                    }
                    audioState.floatValue = audioState.floatValue * 0.82f + targetAudio * 0.18f
                    val speedFactor = if (isPlaying) {
                        (0.75f + audioState.floatValue * 0.9f) * animSpeed
                    } else {
                        0.16f * animSpeed
                    }
                    timeState.floatValue = (timeState.floatValue + dt * speedFactor) % 10000f
                }
                lastNanos = frameNanos
            }
        }
    }

    val brush = remember(shader) { ShaderBrush(shader) }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        shader.setFloatUniform("uResolution", w, h)
        shader.setFloatUniform("uTime", timeState.floatValue)
        shader.setFloatUniform("uColor0", c0.red, c0.green, c0.blue, 1f)
        shader.setFloatUniform("uColor1", c1.red, c1.green, c1.blue, 1f)
        shader.setFloatUniform("uColor2", c2.red, c2.green, c2.blue, 1f)
        shader.setFloatUniform("uColor3", c3.red, c3.green, c3.blue, 1f)
        shader.setFloatUniform("uBlur", blurStrength.coerceIn(0.25f, 2.0f))
        shader.setFloatUniform("uAudio", audioState.floatValue)
        shader.setFloatUniform("uAudioScale", if (audioScaleEnabled) 1f else 0f)
        shader.setFloatUniform("uQuality", qualityValue)
        drawRect(brush = brush)
    }
}

private fun extractFourColors(bitmap: Bitmap): Palette4 {
    val w = bitmap.width.coerceAtLeast(1)
    val h = bitmap.height.coerceAtLeast(1)
    val halfW = (w / 2).coerceAtLeast(1)
    val halfH = (h / 2).coerceAtLeast(1)
    val hsv = FloatArray(3)

    // Saturation-weighted sampling so vivid album accents stand out instead of averaging to grey-brown
    fun sampleQuadrant(x0: Int, y0: Int, x1: Int, y1: Int, fallback: Color): Color {
        var rSum = 0.0
        var gSum = 0.0
        var bSum = 0.0
        var wSum = 0.0
        val stepX = ((x1 - x0) / 8).coerceAtLeast(1)
        val stepY = ((y1 - y0) / 8).coerceAtLeast(1)
        var y = y0
        while (y < y1) {
            var x = x0
            while (x < x1) {
                val pixel = bitmap.getPixel(x.coerceIn(0, w - 1), y.coerceIn(0, h - 1))
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                android.graphics.Color.RGBToHSV(r, g, b, hsv)
                val sat = hsv[1]
                val valB = hsv[2]
                // Favor mid-bright, saturated pixels while avoiding pure black/white crushing weight
                val brightnessBias = if (valB in 0.14f..0.92f) 1.0 else 0.25
                val weight = (0.15 + sat * sat * 2.4) * brightnessBias
                rSum += r * weight
                gSum += g * weight
                bSum += b * weight
                wSum += weight
                x += stepX
            }
            y += stepY
        }
        if (wSum <= 0.0) return fallback
        android.graphics.Color.RGBToHSV(
            (rSum / wSum).toInt().coerceIn(0, 255),
            (gSum / wSum).toInt().coerceIn(0, 255),
            (bSum / wSum).toInt().coerceIn(0, 255),
            hsv
        )
        hsv[1] = (hsv[1] * 1.32f).coerceIn(0.18f, 0.88f)
        hsv[2] = hsv[2].coerceIn(0.24f, 0.74f)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }

    return Palette4(
        c0 = sampleQuadrant(0, 0, halfW, halfH, Color(0xFF1A1C22)),
        c1 = sampleQuadrant(halfW, 0, w, halfH, Color(0xFF141519)),
        c2 = sampleQuadrant(0, halfH, halfW, h, Color(0xFF1E2028)),
        c3 = sampleQuadrant(halfW, halfH, w, h, Color(0xFF16181E))
    )
}
