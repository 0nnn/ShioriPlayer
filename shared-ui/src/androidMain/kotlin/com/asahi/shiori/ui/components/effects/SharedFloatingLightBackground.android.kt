package com.asahi.shiori.ui.components.effects

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal actual fun rememberPlatformAmbientBitmap(
    artworkUri: String?,
    targetSizePx: Int
): ImageBitmap? {
    val context = LocalContext.current
    var bitmap by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(artworkUri, targetSizePx) {
        if (artworkUri.isNullOrBlank()) {
            bitmap = null
            return@LaunchedEffect
        }
        val prepared = withContext(Dispatchers.IO) {
            runCatching {
                val req = ImageRequest.Builder(context)
                    .data(artworkUri)
                    .size(targetSizePx)
                    .allowHardware(false)
                    .build()
                val res = SingletonImageLoader.get(context).execute(req)
                if (res !is SuccessResult) return@runCatching null
                val src = res.image.toBitmap()
                val size = targetSizePx.coerceAtLeast(16)
                val scaled = Bitmap.createScaledBitmap(src, size, size, true)
                val pix = IntArray(size * size)
                scaled.getPixels(pix, 0, size, 0, 0, size, size)
                if (scaled !== src) scaled.recycle()
                gradeAmbientArtworkPixels(pix, size, size)
                Bitmap.createBitmap(pix, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
            }.getOrNull()
        }
        if (prepared != null) {
            bitmap = prepared
        }
    }
    return bitmap
}
