package com.asahi.shiori.ui.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt

fun FlamingoRoundedCornerShape(
    roundSize: Dp,
    n: Float = 0.5f,
    mSize: Size? = null
) = FlamingoRoundedCornerShape(CornerSize(roundSize), n, mSize)

fun FlamingoRoundedCornerShape(
    corner: CornerSize,
    n: Float = 0.5f,
    mSize: Size? = null
) = FlamingoRoundedCornerShape(corner, corner, corner, corner, n, mSize)

fun FlamingoRoundedCornerShape(
    topStart: Dp = 0.dp,
    topEnd: Dp = 0.dp,
    bottomEnd: Dp = 0.dp,
    bottomStart: Dp = 0.dp,
    n: Float = 0.5f,
    mSize: Size? = null
) = FlamingoRoundedCornerShape(
    topStart = CornerSize(topStart),
    topEnd = CornerSize(topEnd),
    bottomEnd = CornerSize(bottomEnd),
    bottomStart = CornerSize(bottomStart),
    n = n,
    mSize = mSize
)

@Immutable
class FlamingoRoundedCornerShape(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
    private val n: Float = 0.5f,
    private val mSize: Size? = null
) : CornerBasedShape(
    topStart = topStart,
    topEnd = topEnd,
    bottomStart = bottomStart,
    bottomEnd = bottomEnd
) {
    override fun createOutline(
        size: Size,
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
        layoutDirection: LayoutDirection
    ): Outline {
        if (topStart + topEnd + bottomEnd + bottomStart == 0f) {
            return Outline.Rectangle(size.toRect())
        }
        return Outline.Generic(
            Path().apply {
                val width = mSize?.width ?: size.width
                val height = mSize?.height ?: size.height
                val isRtl = layoutDirection == LayoutDirection.Rtl
                val rawTopLeft = if (isRtl) topEnd else topStart
                val rawTopRight = if (isRtl) topStart else topEnd
                val rawBottomRight = if (isRtl) bottomStart else bottomEnd
                val rawBottomLeft = if (isRtl) bottomEnd else bottomStart

                // Prevent Bezier control-point crossover when corner radius exceeds half-dimension
                val leadFactor = calcLeadInFactor(n).coerceAtLeast(1f)
                val maxRadius = (minOf(width, height) / (2f * leadFactor)).coerceAtLeast(0f)
                val tl = rawTopLeft.coerceIn(0f, maxRadius)
                val tr = rawTopRight.coerceIn(0f, maxRadius)
                val br = rawBottomRight.coerceIn(0f, maxRadius)
                val bl = rawBottomLeft.coerceIn(0f, maxRadius)

                val c1 = calcCoordinates(tl)
                val c2 = calcCoordinates(bl)
                val c3 = calcCoordinates(br)
                val c4 = calcCoordinates(tr)

                moveTo(c1[0], 0f)
                if (tl != 0f) {
                    cubicTo(c1[1], 0f, c1[2], 0f, c1[3], c1[4])
                    if (n != 1f) {
                        cubicTo(c1[6], c1[5], c1[5], c1[6], c1[4], c1[3])
                    }
                    cubicTo(0f, c1[2], 0f, c1[1], 0f, c1[0])
                }
                lineTo(0f, height - c2[0])
                if (bl != 0f) {
                    cubicTo(0f, height - c2[1], 0f, height - c2[2], c2[4], height - c2[3])
                    if (n != 1f) {
                        cubicTo(c2[5], height - c2[6], c2[6], height - c2[5], c2[3], height - c2[4])
                    }
                    cubicTo(c2[2], height, c2[1], height, c2[0], height)
                }
                lineTo(width - c3[0], height)
                if (br != 0f) {
                    cubicTo(width - c3[1], height, width - c3[2], height, width - c3[3], height - c3[4])
                    if (n != 1f) {
                        cubicTo(width - c3[6], height - c3[5], width - c3[5], height - c3[6], width - c3[4], height - c3[3])
                    }
                    cubicTo(width, height - c3[2], width, height - c3[1], width, height - c3[0])
                }
                lineTo(width, c4[0])
                if (tr != 0f) {
                    cubicTo(width, c4[1], width, c4[2], width - c4[4], c4[3])
                    if (n != 1f) {
                        cubicTo(width - c4[5], c4[6], width - c4[6], c4[5], width - c4[3], c4[4])
                    }
                    cubicTo(width - c4[2], 0f, width - c4[1], 0f, width - c4[0], 0f)
                }
                lineTo(c1[0], 0f)
                close()
            }
        )
    }

    private fun calcLeadInFactor(smoothing: Float): Float {
        val x = smoothing * 2f / 3f
        val sq = sqrt(1f + smoothing * smoothing)
        val p1 = sq * x
        val p2 = smoothing * x / sq
        val p4 = p2 + 1f / sq
        val p5 = p4 * (1f - smoothing)
        return p5 + p1 * 4f
    }

    private fun calcCoordinates(rad: Float): FloatArray {
        val x = n * rad * 2f / 3f
        val sq = sqrt(1f + n * n)
        val p1 = sq * x
        val p2 = n * x / sq
        val p3 = p2 * n
        val p4 = p2 + rad / sq
        val p5 = p4 * (1f - n)
        val p7 = p5 + p1 * 4f
        val p8 = p5 + p1 * 2f
        val p9 = p5 + p1
        val p10 = p5 + p3
        val dx = rad / sq * (1f - n)
        val d = sqrt((rad * rad - dx * dx / 2f).coerceAtLeast(0f))
        val handle = if (dx == 0f) 0f else (rad - d) / dx * sqrt(2f) * 4f / 3f
        val p11 = rad / sq * n
        val p12 = rad / sq
        val p13 = p2 + p11 * handle
        val p14 = p10 - p12 * handle
        return floatArrayOf(p7, p8, p9, p10, p2, p13, p14)
    }

    override fun copy(
        topStart: CornerSize,
        topEnd: CornerSize,
        bottomEnd: CornerSize,
        bottomStart: CornerSize
    ) = FlamingoRoundedCornerShape(
        topStart = topStart,
        topEnd = topEnd,
        bottomEnd = bottomEnd,
        bottomStart = bottomStart,
        n = n,
        mSize = mSize
    )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FlamingoRoundedCornerShape) return false
        return topStart == other.topStart &&
            topEnd == other.topEnd &&
            bottomEnd == other.bottomEnd &&
            bottomStart == other.bottomStart &&
            n == other.n &&
            mSize == other.mSize
    }

    override fun hashCode(): Int {
        var result = topStart.hashCode()
        result = 31 * result + topEnd.hashCode()
        result = 31 * result + bottomEnd.hashCode()
        result = 31 * result + bottomStart.hashCode()
        result = 31 * result + n.hashCode()
        result = 31 * result + (mSize?.hashCode() ?: 0)
        return result
    }
}
