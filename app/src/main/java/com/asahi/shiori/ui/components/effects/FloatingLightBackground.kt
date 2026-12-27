package com.asahi.shiori.ui.components.effects

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.net.Uri
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

@Composable
fun FloatingLightBackground(
    artworkUri: Uri?,
    isPlaying: Boolean,
    isLyricPage: Boolean,
    isVisible: Boolean,
    settings: AppSettings,
    audioLevelProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (settings.fluidShaderEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            FluidShaderBackground(
                artworkUri = artworkUri,
                isPlaying = isPlaying,
                isVisible = isVisible,
                settings = settings,
                audioLevelProvider = audioLevelProvider,
                modifier = Modifier.fillMaxSize()
            )
            return@Box
        }

        val context = LocalContext.current
        val bitmapState = remember { mutableStateOf<ImageBitmap?>(null) }

        val targetSize = if (settings.nowPlayingBackgroundEffect) 96 else 32
        LaunchedEffect(artworkUri, targetSize) {
            val prepared = withContext(Dispatchers.IO) {
                val loaded = artworkUri?.let {
                    buildBlurredArtworkBitmap(
                        context = context,
                        artworkUri = it,
                        targetSizePx = targetSize
                    )
                }
                loaded ?: buildBlurredPlaceholderBitmap(
                    context = context,
                    targetSizePx = targetSize
                )
            }
            if (prepared != null) {
                bitmapState.value = prepared
            }
        }

        val lossOverlayAlpha by animateFloatAsState(
            targetValue = if (isLyricPage) 0f else 0.618f,
            animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
            label = "floating_light_loss_overlay_alpha"
        )
        val currentBitmap = bitmapState.value

        val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
        val driftEnabled = settings.nowPlayingBackgroundEffect
        val isAnimating = driftEnabled &&
            isPlaying &&
            isVisible &&
            currentBitmap != null &&
            lifecycleState.isAtLeast(Lifecycle.State.RESUMED)

        AmbientDriftBackdrop(
            imageBitmap = currentBitmap,
            driftEnabled = driftEnabled,
            animateMotion = isAnimating,
            modifier = Modifier.fillMaxSize()
        )

        // Dual-layer blurred artwork overlay for Album/Queue luminosity
        if (currentBitmap != null && lossOverlayAlpha > 0.005f) {
            Image(
                bitmap = currentBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = ColorFilter.tint(Color(0x33000000), BlendMode.Overlay),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = lossOverlayAlpha }
            )
        }
    }
}

@Composable
private fun AmbientDriftBackdrop(
    imageBitmap: ImageBitmap?,
    driftEnabled: Boolean,
    animateMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val scale = remember { Animatable(1.26f) }
    val offsetXFraction = remember { Animatable(0f) }
    val offsetYFraction = remember { Animatable(0f) }

    LaunchedEffect(animateMotion) {
        if (!animateMotion) return@LaunchedEffect
        val rng = Random(System.nanoTime())
        while (isActive) {
            val targetScale = 1.22f + rng.nextFloat() * 0.22f
            val maxShift = ((targetScale - 1f) * 0.42f).coerceAtMost(0.14f)
            val targetX = (rng.nextFloat() * 2f - 1f) * maxShift
            val targetY = (rng.nextFloat() * 2f - 1f) * maxShift
            val durationMs = 10_000 + rng.nextInt(4_500)
            val spec = tween<Float>(durationMillis = durationMs, easing = FastOutSlowInEasing)

            coroutineScope {
                launch { scale.animateTo(targetScale, spec) }
                launch { offsetXFraction.animateTo(targetX, spec) }
                launch { offsetYFraction.animateTo(targetY, spec) }
            }
        }
    }

    Crossfade(
        targetState = imageBitmap,
        animationSpec = tween(420, easing = FastOutSlowInEasing),
        label = "floating_light_crossfade",
        modifier = modifier
    ) { bmp ->
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (driftEnabled) {
                            scaleX = scale.value
                            scaleY = scale.value
                            translationX = size.width * offsetXFraction.value
                            translationY = size.height * offsetYFraction.value
                        }
                    }
            )
        }
    }
}

suspend fun buildBlurredArtworkBitmap(
    context: Context,
    artworkUri: Uri,
    targetSizePx: Int = 96,
    moreLight: Boolean = false
): ImageBitmap? = runCatching {
    val req = ImageRequest.Builder(context)
        .data(artworkUri)
        .size(targetSizePx)
        .allowHardware(false)
        .build()
    val res = SingletonImageLoader.get(context).execute(req)
    if (res !is SuccessResult) return@runCatching null
    val source = res.image.toBitmap()
    val size = targetSizePx.coerceAtLeast(16)
    val scaled = Bitmap.createScaledBitmap(source, size, size, true)
    val processed = processGradedArtworkBitmap(scaled, moreLight)
    if (scaled !== source && scaled !== processed) scaled.recycle()
    processed.asImageBitmap()
}.getOrNull()

private fun buildBlurredPlaceholderBitmap(
    context: Context,
    targetSizePx: Int = 96
): ImageBitmap? = runCatching {
    val placeholder = ContextCompat.getDrawable(context, R.drawable.placeholder_music_default_artwork)
        ?: return@runCatching null
    val size = targetSizePx.coerceAtLeast(16)
    val bmp = placeholder.toBitmap(width = size, height = size, config = Bitmap.Config.ARGB_8888)
    val processed = processGradedArtworkBitmap(bmp, moreLight = false)
    if (bmp !== processed) bmp.recycle()
    processed.asImageBitmap()
}.getOrNull()

private fun processGradedArtworkBitmap(
    source: Bitmap,
    moreLight: Boolean
): Bitmap {
    val intermediate = Bitmap.createBitmap(
        source.width.coerceAtLeast(1),
        source.height.coerceAtLeast(1),
        Bitmap.Config.ARGB_8888
    )
    intermediate.applyCanvas {
        val paint = Paint().apply {
            isAntiAlias = true
            isFilterBitmap = true
            isDither = true
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(3.0f) })
        }
        drawBitmap(source, 0f, 0f, paint)
        if (moreLight) {
            drawColor(0x1AFFFFFF)
            drawColor(0xFFFFFFFF.toInt(), PorterDuff.Mode.OVERLAY)
            drawColor(0x52FFFFFF)
            drawColor(0xBFFFFFFF.toInt(), PorterDuff.Mode.OVERLAY)
        } else {
            drawColor(0x33000000, PorterDuff.Mode.OVERLAY)
            drawColor(0x40000000)
        }
    }
    return stackBlurBitmap(intermediate, 25)
}
