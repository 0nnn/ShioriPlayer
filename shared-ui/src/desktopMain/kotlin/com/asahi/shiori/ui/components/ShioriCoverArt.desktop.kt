package com.asahi.shiori.ui.components

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.asahi.shiori.ui.components.effects.gradeAmbientArtworkPixels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkiaImage
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import java.awt.image.BufferedImage
import java.io.File
import java.net.URI
import java.net.URLDecoder
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure JVM path resolver & bounded Skiko bitmap cache for Desktop cover artwork and
 * offline-preblurred ambient backgrounds.
 * Handles Windows `file:/C:/...` URIs, Linux `file:///...` URIs, percent-encoded CJK/spaces,
 * and raw local filesystem paths reliably.
 */
object DesktopCoverArtLoader {
    private const val MAX_CACHE_ENTRIES = 160
    private const val MAX_AMBIENT_ENTRIES = 32
    private const val MAX_DECODED_EDGE_PX = 768

    private val cacheLock = Any()
    private val bitmapCache = object : LinkedHashMap<String, ImageBitmap>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }
    private val ambientCache = object : LinkedHashMap<String, ImageBitmap>(MAX_AMBIENT_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean =
            size > MAX_AMBIENT_ENTRIES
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

    fun getCachedAmbient(artworkUri: String, targetSizePx: Int): ImageBitmap? = synchronized(cacheLock) {
        ambientCache["$artworkUri|$targetSizePx"]
    }

    fun loadSync(artworkUri: String): ImageBitmap? {
        getCached(artworkUri)?.let { return it }
        val file = resolveFile(artworkUri) ?: return null
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null
        val decoded = decodeAndDownscale(bytes, MAX_DECODED_EDGE_PX) ?: return null
        synchronized(cacheLock) {
            bitmapCache[artworkUri] = decoded
        }
        return decoded
    }

    fun loadAmbientSync(artworkUri: String, targetSizePx: Int = 96): ImageBitmap? {
        val size = targetSizePx.coerceIn(16, 128)
        val cacheKey = "$artworkUri|$size"
        getCachedAmbient(artworkUri, size)?.let { return it }
        val file = resolveFile(artworkUri) ?: return null
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return null

        val prepared = runCatching {
            SkiaImage.makeFromEncoded(bytes).use { src ->
                if (src.width <= 0 || src.height <= 0) return@runCatching null
                val smallBmp = Surface.makeRasterN32Premul(size, size).use { surface ->
                    surface.canvas.drawImageRect(
                        image = src,
                        src = Rect.makeWH(src.width.toFloat(), src.height.toFloat()),
                        dst = Rect.makeWH(size.toFloat(), size.toFloat())
                    )
                    surface.makeImageSnapshot().use { it.toComposeImageBitmap() }
                }
                val pix = IntArray(size * size)
                smallBmp.readPixels(pix)
                gradeAmbientArtworkPixels(pix, size, size)
                BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB).apply {
                    setRGB(0, 0, size, size, pix, 0, size)
                }.toComposeImageBitmap()
            }
        }.getOrNull() ?: return null

        synchronized(cacheLock) {
            ambientCache[cacheKey] = prepared
        }
        return prepared
    }

    private fun decodeAndDownscale(bytes: ByteArray, maxEdgePx: Int): ImageBitmap? {
        return runCatching {
            SkiaImage.makeFromEncoded(bytes).use { src ->
                val maxEdge = max(src.width, src.height)
                if (maxEdge <= maxEdgePx || src.width <= 0 || src.height <= 0) {
                    src.toComposeImageBitmap()
                } else {
                    val scale = maxEdgePx.toFloat() / maxEdge.toFloat()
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
    var loaded by remember {
        mutableStateOf<Pair<String, ImageBitmap?>>(artworkUri to DesktopCoverArtLoader.getCached(artworkUri))
    }
    val currentBitmap = if (loaded.first == artworkUri) {
        loaded.second
    } else {
        DesktopCoverArtLoader.getCached(artworkUri)
    }

    LaunchedEffect(artworkUri) {
        val hit = DesktopCoverArtLoader.getCached(artworkUri)
        if (hit != null) {
            loaded = artworkUri to hit
        } else {
            loaded = artworkUri to null
            val decoded = withContext(Dispatchers.IO) {
                DesktopCoverArtLoader.loadSync(artworkUri)
            }
            loaded = artworkUri to decoded
        }
    }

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
