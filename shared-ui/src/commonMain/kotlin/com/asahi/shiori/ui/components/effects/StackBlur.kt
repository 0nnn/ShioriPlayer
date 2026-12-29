package com.asahi.shiori.ui.components.effects

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-Kotlin O(N) StackBlur on ARGB IntArray pixels (typically 96x96 ambient artwork).
 * Shared across Android and Desktop with zero platform or native `.so` dependencies.
 */
fun stackBlurArgbPixels(pix: IntArray, width: Int, height: Int, radius: Int) {
    val r = radius.coerceIn(1, 254)
    if (width <= 1 || height <= 1 || pix.size < width * height) return

    val w = width
    val h = height
    val wm = w - 1
    val hm = h - 1
    val wh = w * h
    val div = r + r + 1

    val red = IntArray(wh)
    val green = IntArray(wh)
    val blue = IntArray(wh)
    val vmin = IntArray(maxOf(w, h))

    var divsum = (div + 1) shr 1
    divsum *= divsum
    val dv = IntArray(256 * divsum)
    for (i in dv.indices) {
        dv[i] = i / divsum
    }

    val stack = Array(div) { IntArray(3) }
    val r1 = r + 1

    var yw = 0
    var yi = 0
    for (y in 0 until h) {
        var rinsum = 0
        var ginsum = 0
        var binsum = 0
        var routsum = 0
        var goutsum = 0
        var boutsum = 0
        var rsum = 0
        var gsum = 0
        var bsum = 0

        for (i in -r..r) {
            val p = pix[yi + i.coerceIn(0, wm)]
            val sir = stack[i + r]
            sir[0] = (p ushr 16) and 0xFF
            sir[1] = (p ushr 8) and 0xFF
            sir[2] = p and 0xFF
            val rbs = r1 - abs(i)
            rsum += sir[0] * rbs
            gsum += sir[1] * rbs
            bsum += sir[2] * rbs
            if (i > 0) {
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
            } else {
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
            }
        }
        var stackpointer = r
        for (x in 0 until w) {
            red[yi] = dv[rsum]
            green[yi] = dv[gsum]
            blue[yi] = dv[bsum]

            rsum -= routsum
            gsum -= goutsum
            bsum -= boutsum

            val stackstart = stackpointer - r + div
            val sir = stack[stackstart % div]
            routsum -= sir[0]
            goutsum -= sir[1]
            boutsum -= sir[2]

            if (y == 0) {
                vmin[x] = minOf(x + r + 1, wm)
            }
            val p = pix[yw + vmin[x]]
            sir[0] = (p ushr 16) and 0xFF
            sir[1] = (p ushr 8) and 0xFF
            sir[2] = p and 0xFF

            rinsum += sir[0]
            ginsum += sir[1]
            binsum += sir[2]

            rsum += rinsum
            gsum += ginsum
            bsum += binsum

            stackpointer = (stackpointer + 1) % div
            val nextSir = stack[stackpointer]
            routsum += nextSir[0]
            goutsum += nextSir[1]
            boutsum += nextSir[2]
            rinsum -= nextSir[0]
            ginsum -= nextSir[1]
            binsum -= nextSir[2]

            yi++
        }
        yw += w
    }

    for (x in 0 until w) {
        var rinsum = 0
        var ginsum = 0
        var binsum = 0
        var routsum = 0
        var goutsum = 0
        var boutsum = 0
        var rsum = 0
        var gsum = 0
        var bsum = 0
        var yp = -r * w

        for (i in -r..r) {
            yi = maxOf(0, yp) + x
            val sir = stack[i + r]
            sir[0] = red[yi]
            sir[1] = green[yi]
            sir[2] = blue[yi]
            val rbs = r1 - abs(i)
            rsum += red[yi] * rbs
            gsum += green[yi] * rbs
            bsum += blue[yi] * rbs
            if (i > 0) {
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
            } else {
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
            }
            if (i < hm) {
                yp += w
            }
        }
        yi = x
        var stackpointer = r
        for (y in 0 until h) {
            pix[yi] = (0xFF shl 24) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]

            rsum -= routsum
            gsum -= goutsum
            bsum -= boutsum

            val stackstart = stackpointer - r + div
            val sir = stack[stackstart % div]
            routsum -= sir[0]
            goutsum -= sir[1]
            boutsum -= sir[2]

            if (x == 0) {
                vmin[y] = minOf(y + r1, hm) * w
            }
            val p = x + vmin[y]
            sir[0] = red[p]
            sir[1] = green[p]
            sir[2] = blue[p]

            rinsum += sir[0]
            ginsum += sir[1]
            binsum += sir[2]

            rsum += rinsum
            gsum += ginsum
            bsum += binsum

            stackpointer = (stackpointer + 1) % div
            val nextSir = stack[stackpointer]
            routsum += nextSir[0]
            goutsum += nextSir[1]
            boutsum += nextSir[2]
            rinsum -= nextSir[0]
            ginsum -= nextSir[1]
            binsum -= nextSir[2]

            yi += w
        }
    }
}

/**
 * Mirrors Android `FloatingLightBackground`'s exact color grading + offline StackBlur pipeline:
 * 1. Rec.709 3.0x saturation boost (matching Android `ColorMatrix.setSaturation(3.0f)`).
 * 2. Translucent dark Overlay (`0x33000000`) + SrcOver darken (`0x40000000`) for legible white lyrics.
 * 3. Pure-Kotlin O(N) `stackBlurArgbPixels(..., radius = 25)` so runtime rendering needs ZERO live GPU blur.
 */
fun gradeAmbientArtworkPixels(
    pix: IntArray,
    width: Int,
    height: Int,
    saturation: Float = 3.0f,
    radius: Int = 25
) {
    val invSat = 1f - saturation
    val rW = 0.213f * invSat
    val gW = 0.715f * invSat
    val bW = 0.072f * invSat

    val overlayAlpha = 0x33 / 255f
    val darkenKeep = 1f - (0x40 / 255f)

    val count = minOf(pix.size, width * height)
    for (i in 0 until count) {
        val p = pix[i]
        val r = ((p ushr 16) and 0xFF).toFloat()
        val g = ((p ushr 8) and 0xFF).toFloat()
        val b = (p and 0xFF).toFloat()

        // 1. Saturation boost (exact Android ColorMatrix.setSaturation weights)
        val sr = ((rW + saturation) * r + gW * g + bW * b).coerceIn(0f, 255f) / 255f
        val sg = (rW * r + (gW + saturation) * g + bW * b).coerceIn(0f, 255f) / 255f
        val sb = (rW * r + gW * g + (bW + saturation) * b).coerceIn(0f, 255f) / 255f

        // 2. Dark Overlay (0x33000000) + SrcOver darken (0x40000000)
        val or = applyDarkOverlayAndDim(sr, overlayAlpha, darkenKeep)
        val og = applyDarkOverlayAndDim(sg, overlayAlpha, darkenKeep)
        val ob = applyDarkOverlayAndDim(sb, overlayAlpha, darkenKeep)

        val ri = (or * 255f).roundToInt().coerceIn(0, 255)
        val gi = (og * 255f).roundToInt().coerceIn(0, 255)
        val bi = (ob * 255f).roundToInt().coerceIn(0, 255)
        pix[i] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    stackBlurArgbPixels(pix, width, height, radius)
}

private fun applyDarkOverlayAndDim(c: Float, overlayAlpha: Float, darkenKeep: Float): Float {
    // PorterDuff Overlay with black source (src = 0): if dst < 0.5 -> 0, else 2*dst - 1
    val overlayChannel = if (c < 0.5f) 0f else (2f * c - 1f)
    val blended = c * (1f - overlayAlpha) + overlayChannel * overlayAlpha
    return (blended * darkenKeep).coerceIn(0f, 1f)
}
