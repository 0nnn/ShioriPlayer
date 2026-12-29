package com.asahi.shiori.ui.components

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkiaImage
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import java.io.File
import java.net.URI
import java.net.URLDecoder
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure JVM path resolver & bounded Skiko bitmap cache for Desktop cover artwork.
 * Handles Windows `file:/C:/...` URIs, Linux `file:///...` URIs, percent-encoded CJK/spaces,
 * and raw local filesystem paths reliably without Coil3's Windows file-URI bug.
 */
object DesktopCoverArtLoader {
    private const val MAX_CACHE_ENTRIES = 160
    private const val MAX_DECODED_EDGE_PX = 768

    private val cacheLock = Any()
    private val bitmapCache = object : LinkedHashMap<String, ImageBitmap>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    fun resolveFile(artworkUri: String): File? {
        val trimmed = artworkUri.trim()
        if (trimmed.isEmpty()) return null

        if (trimmed.startsWith("file:", ignoreCase = true)) {
            runCatching {
                val parsed = URI(trimmed)
                if (parsed.scheme.equals("file", ignoreCase = true) && !parsed.path.isNullOrBlank()) {
                    return File(parsed)
                }
            }
            val withoutScheme = trimmed.substring(5)
            val decoded = runCatching {
                URLDecoder.decode(withoutScheme, Charsets.UTF_8.name())
            }.getOrDefault(withoutScheme)
            val normalized = normalizeFileUriPath(decoded)
            return if (normalized.isNotBlank()) File(normalized) else null
        }

        return File(trimmed)
    }

    internal fun normalizeFileUriPath(rawPath: String): String {
        var path = rawPath
        if (path.startsWith("///")) {
            path = path.substring(2)
        } else if (path.startsWith("//")) {
            path = path.substring(1)
        }
        // Strip leading slash before Windows drive letter (e.g. "/C:/Users/..." -> "C:/Users/...")
        if (path.length >= 3 && path[0] == '/' && path[1].isLetter() && path[2] == ':') {
            path = path.substring(1)
        }
        return path
    }

    fun getCached(artworkUri: String): ImageBitmap? = synchronized(cacheLock) {
        bitmapCache[artworkUri]
    }

    fun loadSync(artworkUri: String): ImageBitmap? {
        getCached(artworkUri)?.let { return it }
        val file = resolveFile(artworkUri) ?: return null
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        val decoded = decodeAndDownscale(bytes) ?: return null
        synchronized(cacheLock) {
            bitmapCache[artworkUri] = decoded
        }
        return decoded
    }

    private fun decodeAndDownscale(bytes: ByteArray): ImageBitmap? {
        return runCatching {
            SkiaImage.makeFromEncoded(bytes).use { src ->
                val maxEdge = max(src.width, src.height)
                if (maxEdge <= MAX_DECODED_EDGE_PX || src.width <= 0 || src.height <= 0) {
                    src.toComposeImageBitmap()
                } else {
                    val scale = MAX_DECODED_EDGE_PX.toFloat() / maxEdge.toFloat()
                    val tw = (src.width * scale).roundToInt().coerceAtLeast(1)
                    val th = (src.height * scale).roundToInt().coerceAtLeast(1)
                    Surface.makeRasterN32Premul(tw, th).use { surface ->
                        surface.canvas.drawImageRect(
                            image = src,
                            src = Rect.makeWH(src.width.toFloat(), src.height.toFloat()),
                            dst = Rect.makeWH(tw.toFloat(), th.toFloat())
                        )
                        surface.makeImageSnapshot().use { scaled ->
                            scaled.toComposeImageBitmap()
                        }
                    }
                }
            }
        }.getOrNull()
    }
}

@Composable
internal actual fun PlatformCoverArtworkImage(
    artworkUri: String,
    contentDescription: String?,
    modifier: Modifier
) {
    val bitmap by produceState<ImageBitmap?>(
        initialValue = DesktopCoverArtLoader.getCached(artworkUri),
        key1 = artworkUri
    ) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                DesktopCoverArtLoader.loadSync(artworkUri)
            }
        }
    }

    val currentBitmap = bitmap
    if (currentBitmap != null) {
        Image(
            bitmap = currentBitmap,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.Medium,
            modifier = modifier
        )
    }
}
