package com.asahi.shiori.ui.components.effects

import android.graphics.Bitmap
import kotlin.math.abs

/**
 * Pure-Kotlin O(N) StackBlur for small artwork background bitmaps (typically 96x96).
 * Replaces legacy RenderScript Toolkit native binary so no 4 KB-aligned `.so` is shipped.
 */
internal fun stackBlurBitmap(source: Bitmap, radius: Int): Bitmap {
    val r = radius.coerceIn(1, 254)
    val w = source.width
    val h = source.height
    if (w <= 1 || h <= 1) return source

    val pix = IntArray(w * h)
    source.getPixels(pix, 0, w, 0, 0, w, h)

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

    source.setPixels(pix, 0, w, 0, 0, w, h)
    return source
}
