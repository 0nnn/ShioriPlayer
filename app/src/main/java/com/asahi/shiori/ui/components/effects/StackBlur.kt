package com.asahi.shiori.ui.components.effects

import android.graphics.Bitmap

/**
 * Thin Android [Bitmap] wrapper over shared-ui's pure-Kotlin [stackBlurArgbPixels].
 */
internal fun stackBlurBitmap(source: Bitmap, radius: Int): Bitmap {
    val w = source.width
    val h = source.height
    if (w <= 1 || h <= 1) return source
    val pix = IntArray(w * h)
    source.getPixels(pix, 0, w, 0, 0, w, h)
    stackBlurArgbPixels(pix, w, h, radius)
    source.setPixels(pix, 0, w, 0, 0, w, h)
    return source
}
