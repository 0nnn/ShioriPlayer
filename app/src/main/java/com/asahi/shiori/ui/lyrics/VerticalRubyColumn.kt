package com.asahi.shiori.ui.lyrics

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.LyricWord
import com.asahi.shiori.lyrics.model.RubySpan
import com.asahi.shiori.lyrics.model.VerticalLyricHelper
import com.asahi.shiori.lyrics.model.VerticalUnit
import java.text.BreakIterator
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

@Immutable
internal data class VerticalCharTimingTable(
    val charStartMs: FloatArray,
    val charEndMs: FloatArray,
    val wordStartMs: FloatArray,
    val wordEndMs: FloatArray
)

@Immutable
private data class PlacedGlyph(
    val unit: VerticalUnit,
    val layout: TextLayoutResult,
    val topLeft: Offset,
    val center: Offset,
    val cellTopY: Float,
    val cellBottomY: Float,
    val subColIndex: Int,
    val charStartMs: Float,
    val charEndMs: Float,
    val wordStartMs: Float,
    val wordEndMs: Float,
    val isRotated: Boolean
)

@Immutable
private data class PlacedRubyChar(
    val layout: TextLayoutResult,
    val topLeft: Offset,
    val startMs: Float,
    val endMs: Float,
    val spanStartMs: Float,
    val spanEndMs: Float,
    val nextCharStartMs: Float
)

@Immutable
private data class PlacedTransGlyph(
    val layout: TextLayoutResult,
    val topLeft: Offset,
    val center: Offset,
    val isRotated: Boolean
)

/**
 * Vertical (tategaki) RTL lyric column renderer with:
 * - Right-to-left sub-column wrapping that keeps RubySpans intact.
 * - Furigana strictly on the RIGHT of each base sub-column.
 * - Translation column strictly on the LEFT of the main lyric sub-columns.
 * - Top-to-bottom word-sweep gradient using ONLY `brush` + `alpha = 1f` (v1.2.13 draw invariant).
 * - Zero SubcomposeLayout (uses `Layout` + shared `TextMeasurer`).
 */
@Composable
fun VerticalRubyColumn(
    line: LyricLine,
    mainStyle: TextStyle,
    rubyStyle: TextStyle,
    translationStyle: TextStyle,
    measurer: TextMeasurer,
    rubyProgress: Float,
    translationProgress: Float,
    maxColumnHeight: Dp,
    isCurrent: Boolean,
    isWordSweepActive: Boolean,
    smartWordByWord: Boolean,
    nextLineStartMs: Long,
    activeProgressProvider: () -> Float,
    timeMsProvider: () -> Long,
    modifier: Modifier = Modifier,
    focusedColor: Color = Color.White,
    unfocusedColor: Color = Color(0x6BFFFFFF),
    rubyFocusedColor: Color = Color(0xEAFFFFFF),
    rubyUnfocusedColor: Color = Color(0x52FFFFFF),
    translationFocusedColor: Color = Color(0xC2FFFFFF),
    translationUnfocusedColor: Color = Color(0x5CFFFFFF)
) {
    val density = LocalDensity.current
    val clampedRubyProgress = rubyProgress.coerceIn(0f, 1f)
    val clampedTransProgress = translationProgress.coerceIn(0f, 1f)
    val hasVisibleRuby = line.rubies.isNotEmpty() && clampedRubyProgress > 0.01f
    val translationText = line.translation.orEmpty()
    val hasTranslationContent = translationText.isNotBlank()
    val hasVisibleTranslation = hasTranslationContent && clampedTransProgress > 0.01f

    val units = remember(line.plainText, line.rubies) {
        VerticalLyricHelper.tokenizeForVertical(line.plainText, line.rubies)
    }

    val transUnits = remember(translationText) {
        if (hasTranslationContent) {
            VerticalLyricHelper.tokenizeForVertical(translationText)
        } else {
            emptyList()
        }
    }

    // Build per-char and per-word timing table once per line
    val timings = remember(line, smartWordByWord, nextLineStartMs) {
        buildVerticalCharTimings(line, smartWordByWord, nextLineStartMs)
    }

    // Pre-measure glyphs with shared TextMeasurer
    val unitLayouts = remember(units, mainStyle) {
        units.map { u ->
            when (u) {
                is VerticalUnit.UprightChar -> measurer.measure(u.ch.toString(), style = mainStyle)
                is VerticalUnit.RotatedChar -> measurer.measure(u.ch.toString(), style = mainStyle)
                is VerticalUnit.LatinRun -> {
                    val latinStyle = if (u.isTateChuYoko) {
                        mainStyle.copy(fontSize = (mainStyle.fontSize.value * 0.72f).sp)
                    } else {
                        mainStyle.copy(fontSize = (mainStyle.fontSize.value * 0.84f).sp)
                    }
                    measurer.measure(u.text, style = latinStyle)
                }
                is VerticalUnit.SpaceUnit -> null
            }
        }
    }

    val rubyCharLayouts = remember(line.rubies, rubyStyle) {
        line.rubies.map { span ->
            span.rubyText.map { ch -> measurer.measure(ch.toString(), style = rubyStyle) }
        }
    }

    val transUnitLayouts = remember(transUnits, translationStyle) {
        transUnits.map { u ->
            when (u) {
                is VerticalUnit.UprightChar -> measurer.measure(u.ch.toString(), style = translationStyle)
                is VerticalUnit.RotatedChar -> measurer.measure(u.ch.toString(), style = translationStyle)
                is VerticalUnit.LatinRun -> measurer.measure(
                    u.text,
                    style = translationStyle.copy(fontSize = (translationStyle.fontSize.value * 0.86f).sp)
                )
                is VerticalUnit.SpaceUnit -> null
            }
        }
    }

    val baseFontPx = with(density) { mainStyle.fontSize.toPx() }
    val rubyFontPx = with(density) { rubyStyle.fontSize.toPx() }
    val transFontPx = with(density) { translationStyle.fontSize.toPx() }
    val maxHeightPx = with(density) { maxColumnHeight.toPx().coerceAtLeast(baseFontPx * 4f) }
    val cellStepPx = baseFontPx * 1.08f
    val spaceGapPx = baseFontPx * 0.44f
    val rubyGapPx = with(density) { 3.dp.toPx() }
    val rubyLaneWidthPx = if (hasVisibleRuby) (rubyFontPx * 1.12f + rubyGapPx) * clampedRubyProgress else 0f
    val subColSpacingPx = baseFontPx * 0.36f
    val subColPitchPx = baseFontPx + rubyLaneWidthPx + subColSpacingPx
    val transGapPx = baseFontPx * 0.28f
    val transCellStepPx = transFontPx * 1.10f
    val transColPitchPx = transFontPx * 1.24f

    // Group units into sub-columns (logical index 0 is RIGHTMOST, increasing moves LEFT)
    val subColAssignments = remember(units, unitLayouts, line.rubies, maxHeightPx, cellStepPx, spaceGapPx) {
        assignSubColumns(
            units = units,
            layouts = unitLayouts,
            rubies = line.rubies,
            maxHeightPx = maxHeightPx,
            cellStepPx = cellStepPx,
            spaceGapPx = spaceGapPx
        )
    }
    val numMainSubCols = (subColAssignments.maxOfOrNull { it } ?: 0) + 1

    val transAssignments = remember(transUnits, transUnitLayouts, maxHeightPx, transCellStepPx, transFontPx) {
        if (transUnits.isEmpty()) IntArray(0)
        else assignSimpleSubColumns(
            units = transUnits,
            layouts = transUnitLayouts,
            maxHeightPx = maxHeightPx,
            cellStepPx = transCellStepPx,
            spaceGapPx = transFontPx * 0.42f
        )
    }
    val numTransCols = when {
        !hasVisibleTranslation -> 0
        transAssignments.isNotEmpty() -> (transAssignments.maxOfOrNull { it } ?: 0) + 1
        else -> 0
    }

    val totalMainWidthPx = if (numMainSubCols <= 0) baseFontPx else {
        numMainSubCols * baseFontPx +
            numMainSubCols * rubyLaneWidthPx +
            (numMainSubCols - 1).coerceAtLeast(0) * subColSpacingPx
    }
    val totalTransWidthPx = if (numTransCols <= 0) 0f else {
        (transGapPx + numTransCols * transColPitchPx) * clampedTransProgress
    }
    val measuredWidthPx = ceil(totalTransWidthPx + totalMainWidthPx + with(density) { 7.dp.toPx() }).toInt().coerceAtLeast(1)

    // Pre-compute max used height across main & translation columns
    val measuredHeightPx = remember(
        units, unitLayouts, subColAssignments, numMainSubCols,
        transUnits, transUnitLayouts, transAssignments, numTransCols,
        maxHeightPx, cellStepPx, spaceGapPx, transCellStepPx, transFontPx
    ) {
        var maxH = baseFontPx * 2f
        val colHeights = FloatArray(numMainSubCols)
        for (i in units.indices) {
            val col = subColAssignments[i]
            val h = unitAdvancePx(units[i], unitLayouts[i], cellStepPx, spaceGapPx)
            colHeights[col] += h
            if (colHeights[col] > maxH) maxH = colHeights[col]
        }
        if (numTransCols > 0) {
            val tHeights = FloatArray(numTransCols)
            for (i in transUnits.indices) {
                val col = transAssignments[i]
                tHeights[col] += unitAdvancePx(transUnits[i], transUnitLayouts[i], transCellStepPx, transFontPx * 0.42f)
                if (tHeights[col] > maxH) maxH = tHeights[col]
            }
        }
        ceil(maxH).toInt().coerceAtLeast(1)
    }

    val useSmartSweep = !line.isWordTimed && smartWordByWord && isCurrent
    val effectiveSweep = isWordSweepActive && (line.isWordTimed || useSmartSweep)
    val focusedSolidBrush = remember(focusedColor) { SolidColor(focusedColor) }
    val unfocusedSolidBrush = remember(unfocusedColor) { SolidColor(unfocusedColor) }

    Layout(
        modifier = modifier,
        content = {
            Spacer(
                modifier = Modifier.drawWithCache {
                    val rightOriginX = size.width - with(this) { 5.dp.toPx() }
                    val maxFloatPx = with(this) { 2.2.dp.toPx() }
                    val animFocusedRuby = rubyFocusedColor.copy(alpha = rubyFocusedColor.alpha * clampedRubyProgress)
                    val animUnfocusedRuby = rubyUnfocusedColor.copy(alpha = rubyUnfocusedColor.alpha * clampedRubyProgress)
                    val animFocusedRubyBrush = SolidColor(animFocusedRuby)
                    val animUnfocusedRubyBrush = SolidColor(animUnfocusedRuby)
                    val placedGlyphs = ArrayList<PlacedGlyph>(units.size)
                    val colCursorY = FloatArray(numMainSubCols)
                    val colBaseCenterX = FloatArray(numMainSubCols) { colIdx ->
                        rightOriginX - rubyLaneWidthPx - baseFontPx * 0.5f - colIdx * subColPitchPx
                    }

                    // Track vertical extents per charIndex for ruby centering
                    val charTopY = FloatArray(line.plainText.length) { Float.NaN }
                    val charBottomY = FloatArray(line.plainText.length) { Float.NaN }
                    val charSubCol = IntArray(line.plainText.length) { -1 }

                    for (i in units.indices) {
                        val u = units[i]
                        val layout = unitLayouts[i]
                        val col = subColAssignments[i]
                        val adv = unitAdvancePx(u, layout, cellStepPx, spaceGapPx)
                        val cellTop = colCursorY[col]
                        val cellBottom = cellTop + adv
                        colCursorY[col] = cellBottom

                        for (c in u.startCharIndex until u.endCharIndex.coerceAtMost(line.plainText.length)) {
                            charTopY[c] = cellTop
                            charBottomY[c] = cellBottom
                            charSubCol[c] = col
                        }

                        if (layout == null) continue
                        val cx = colBaseCenterX[col]
                        val cy = (cellTop + cellBottom) * 0.5f
                        val ox = if (u is VerticalUnit.UprightChar) u.opticalOffsetXRatio * baseFontPx else 0f
                        val oy = if (u is VerticalUnit.UprightChar) u.opticalOffsetYRatio * baseFontPx else 0f
                        val isRotated = u is VerticalUnit.RotatedChar ||
                            (u is VerticalUnit.LatinRun && !u.isTateChuYoko)
                        val topLeft = Offset(
                            x = cx - layout.size.width * 0.5f + ox,
                            y = cy - layout.size.height * 0.5f + oy
                        )
                        val sIdx = u.startCharIndex.coerceIn(0, timings.charStartMs.lastIndex.coerceAtLeast(0))
                        val eIdx = (u.endCharIndex - 1).coerceIn(sIdx, timings.charEndMs.lastIndex.coerceAtLeast(0))
                        val startMs = if (timings.charStartMs.isNotEmpty()) timings.charStartMs[sIdx] else line.startMs.toFloat()
                        val endMs = if (timings.charEndMs.isNotEmpty()) timings.charEndMs[eIdx] else line.startMs.toFloat()
                        val wStartMs = if (timings.wordStartMs.isNotEmpty()) timings.wordStartMs[sIdx] else startMs
                        val wEndMs = if (timings.wordEndMs.isNotEmpty()) timings.wordEndMs[eIdx] else endMs
                        placedGlyphs.add(
                            PlacedGlyph(
                                unit = u,
                                layout = layout,
                                topLeft = topLeft,
                                center = Offset(cx + ox, cy + oy),
                                cellTopY = cellTop,
                                cellBottomY = cellBottom,
                                subColIndex = col,
                                charStartMs = startMs,
                                charEndMs = endMs,
                                wordStartMs = wStartMs,
                                wordEndMs = wEndMs,
                                isRotated = isRotated
                            )
                        )
                    }

                    // Place furigana strictly on the RIGHT side of each base sub-column
                    val placedRubyChars = ArrayList<PlacedRubyChar>()
                    if (hasVisibleRuby && line.plainText.isNotEmpty()) {
                        val lastRubyBottomByCol = FloatArray(numMainSubCols) { -1000f }
                        val rubyGlidePx = with(this) { 3.dp.toPx() } * (1f - clampedRubyProgress)
                        val rubyCharStep = rubyFontPx * 1.02f

                        for (rIdx in line.rubies.indices) {
                            val span = line.rubies[rIdx]
                            val rLayouts = rubyCharLayouts.getOrNull(rIdx) ?: continue
                            if (rLayouts.isEmpty()) continue
                            val sIdx = span.startIndex.coerceIn(0, line.plainText.lastIndex)
                            val eIdx = span.endIndex.coerceIn(sIdx, line.plainText.lastIndex)
                            val col = charSubCol[sIdx]
                            if (col < 0) continue

                            var topY = Float.MAX_VALUE
                            var botY = Float.MIN_VALUE
                            for (c in sIdx..eIdx) {
                                if (charSubCol[c] == col && !charTopY[c].isNaN()) {
                                    if (charTopY[c] < topY) topY = charTopY[c]
                                    if (charBottomY[c] > botY) botY = charBottomY[c]
                                }
                            }
                            if (topY == Float.MAX_VALUE || botY == Float.MIN_VALUE) continue

                            val spanH = rLayouts.size * rubyCharStep
                            var startY = (topY + botY) * 0.5f - spanH * 0.5f
                            val minAllowedY = lastRubyBottomByCol[col] + with(this) { 1.5.dp.toPx() }
                            if (startY < minAllowedY) startY = minAllowedY
                            lastRubyBottomByCol[col] = startY + spanH

                            val rubyLaneCenterX = colBaseCenterX[col] + baseFontPx * 0.5f + rubyGapPx + rubyFontPx * 0.5f - rubyGlidePx
                            val spanStartMs = if (timings.charStartMs.isNotEmpty()) timings.charStartMs[sIdx] else line.startMs.toFloat()
                            val spanEndMs = if (timings.charEndMs.isNotEmpty()) timings.charEndMs[eIdx] else line.startMs.toFloat()
                            val nextCharStartMs = if (eIdx + 1 in timings.charStartMs.indices) {
                                timings.charStartMs[eIdx + 1]
                            } else {
                                Float.NaN
                            }
                            val spanDur = (spanEndMs - spanStartMs).coerceAtLeast(1f)
                            val perCharDur = spanDur / rLayouts.size.coerceAtLeast(1)

                            for (k in rLayouts.indices) {
                                val rl = rLayouts[k]
                                val ry = startY + k * rubyCharStep + (rubyCharStep - rl.size.height) * 0.5f
                                val rx = rubyLaneCenterX - rl.size.width * 0.5f
                                placedRubyChars.add(
                                    PlacedRubyChar(
                                        layout = rl,
                                        topLeft = Offset(rx, ry),
                                        startMs = spanStartMs + k * perCharDur,
                                        endMs = spanStartMs + (k + 1) * perCharDur,
                                        spanStartMs = spanStartMs,
                                        spanEndMs = spanEndMs,
                                        nextCharStartMs = nextCharStartMs
                                    )
                                )
                            }
                        }
                    }

                    // Place translation strictly to the LEFT of all main lyric sub-columns (glides cleanly when toggled)
                    val placedTransGlyphs = ArrayList<PlacedTransGlyph>(if (hasVisibleTranslation) transUnits.size else 0)
                    val transGlidePx = with(this) { 6.dp.toPx() } * (1f - clampedTransProgress)
                    val transAnchorRightX = rightOriginX - totalMainWidthPx - transGapPx + transGlidePx
                    if (hasVisibleTranslation && transUnits.isNotEmpty()) {
                        val tCursorY = FloatArray(numTransCols)
                        for (i in transUnits.indices) {
                            val u = transUnits[i]
                            val layout = transUnitLayouts[i]
                            val col = transAssignments[i]
                            val adv = unitAdvancePx(u, layout, transCellStepPx, transFontPx * 0.42f)
                            val cTop = tCursorY[col]
                            val cBot = cTop + adv
                            tCursorY[col] = cBot
                            if (layout == null) continue
                            val cx = transAnchorRightX - transColPitchPx * 0.5f - col * transColPitchPx
                            val cy = (cTop + cBot) * 0.5f
                            val ox = if (u is VerticalUnit.UprightChar) u.opticalOffsetXRatio * transFontPx else 0f
                            val oy = if (u is VerticalUnit.UprightChar) u.opticalOffsetYRatio * transFontPx else 0f
                            val isRotated = u is VerticalUnit.RotatedChar ||
                                (u is VerticalUnit.LatinRun && !u.isTateChuYoko)
                            placedTransGlyphs.add(
                                PlacedTransGlyph(
                                    layout = layout,
                                    topLeft = Offset(cx - layout.size.width * 0.5f + ox, cy - layout.size.height * 0.5f + oy),
                                    center = Offset(cx + ox, cy + oy),
                                    isRotated = isRotated
                                )
                            )
                        }
                    }

                    onDrawBehind {
                        val p = activeProgressProvider().coerceIn(0f, 1f)
                        val t = timeMsProvider().toFloat()

                        if (effectiveSweep && isCurrent) {
                            // Active word-by-word top-to-bottom sweep:
                            // ALWAYS brush + alpha = 1f with TextLayoutResult-LOCAL coordinates (0f..size)!
                            placedGlyphs.fastForEach { g ->
                                val wordSpan = (g.wordEndMs - g.wordStartMs).coerceAtLeast(1f)
                                val wordPct = ((t - g.wordStartMs) / wordSpan).coerceIn(0f, 1f)
                                val floatX = maxFloatPx * FastOutSlowInEasing.transform(wordPct) * p
                                val drawTopLeft = Offset(g.topLeft.x + floatX, g.topLeft.y)
                                val drawCenter = Offset(g.center.x + floatX, g.center.y)

                                val dur = (g.charEndMs - g.charStartMs).coerceAtLeast(1f)
                                val percent = (t - g.charStartMs) / dur

                                val brush = when {
                                    percent <= -0.34f -> unfocusedSolidBrush
                                    percent >= 1.34f -> focusedSolidBrush
                                    g.isRotated -> {
                                        val charW = g.layout.size.width.toFloat().coerceAtLeast(1f)
                                        val s1 = (percent - 0.34f).coerceIn(0f, 1f)
                                        val s2 = (percent + 0.34f).coerceIn(s1, 1f)
                                        Brush.horizontalGradient(
                                            colorStops = arrayOf(
                                                0f to focusedColor,
                                                s1 to focusedColor,
                                                s2 to unfocusedColor,
                                                1f to unfocusedColor
                                            ),
                                            startX = 0f,
                                            endX = charW
                                        )
                                    }
                                    else -> {
                                        val charH = g.layout.size.height.toFloat().coerceAtLeast(1f)
                                        val s1 = (percent - 0.34f).coerceIn(0f, 1f)
                                        val s2 = (percent + 0.34f).coerceIn(s1, 1f)
                                        Brush.verticalGradient(
                                            colorStops = arrayOf(
                                                0f to focusedColor,
                                                s1 to focusedColor,
                                                s2 to unfocusedColor,
                                                1f to unfocusedColor
                                            ),
                                            startY = 0f,
                                            endY = charH
                                        )
                                    }
                                }

                                if (g.isRotated) {
                                    rotate(90f, pivot = drawCenter) {
                                        drawText(
                                            textLayoutResult = g.layout,
                                            brush = brush,
                                            alpha = 1f,
                                            topLeft = drawTopLeft
                                        )
                                    }
                                } else {
                                    drawText(
                                        textLayoutResult = g.layout,
                                        brush = brush,
                                        alpha = 1f,
                                        topLeft = drawTopLeft
                                    )
                                }
                            }

                            if (clampedRubyProgress > 0.01f) {
                                placedRubyChars.fastForEach { r ->
                                    val pastNextChar = r.nextCharStartMs.isFinite() &&
                                        r.nextCharStartMs > r.spanStartMs &&
                                        t >= r.nextCharStartMs
                                    val spanDur = (r.spanEndMs - r.spanStartMs).coerceAtLeast(1f)
                                    val spanPct = if (pastNextChar) 1f else ((t - r.spanStartMs) / spanDur).coerceIn(0f, 1f)
                                    val rFloatX = maxFloatPx * FastOutSlowInEasing.transform(spanPct) * p

                                    val rDur = (r.endMs - r.startMs).coerceAtLeast(1f)
                                    val rPercent = if (pastNextChar) 1.20f else (t - r.startMs) / rDur
                                    val rBrush = when {
                                        rPercent >= 1.20f -> animFocusedRubyBrush
                                        rPercent <= -0.20f -> animUnfocusedRubyBrush
                                        else -> {
                                            val rubyH = r.layout.size.height.toFloat().coerceAtLeast(1f)
                                            val s1 = (rPercent - 0.20f).coerceIn(0f, 1f)
                                            val s2 = (rPercent + 0.20f).coerceIn(s1, 1f)
                                            Brush.verticalGradient(
                                                colorStops = arrayOf(
                                                    0f to animFocusedRuby,
                                                    s1 to animFocusedRuby,
                                                    s2 to animUnfocusedRuby,
                                                    1f to animUnfocusedRuby
                                                ),
                                                startY = 0f,
                                                endY = rubyH
                                            )
                                        }
                                    }
                                    drawText(
                                        textLayoutResult = r.layout,
                                        brush = rBrush,
                                        alpha = 1f,
                                        topLeft = Offset(r.topLeft.x + rFloatX, r.topLeft.y)
                                    )
                                }
                            }
                        } else {
                            // Line-timed active or smoothly dimmed inactive column:
                            // ALWAYS draw cached unit/ruby TextLayoutResults with SolidColor brush + alpha = 1f
                            // (v1.2.13 invariant: never mix color = translucent and brush = ... on cached layouts).
                            val settleX = if (!isCurrent && line.isWordTimed) maxFloatPx * p else 0f
                            val mainCol = lerpColor(unfocusedColor, focusedColor, p)
                            val rubyCol = lerpColor(rubyUnfocusedColor, rubyFocusedColor, p)
                            val mainBrush = SolidColor(mainCol)
                            placedGlyphs.fastForEach { g ->
                                val drawTopLeft = Offset(g.topLeft.x + settleX, g.topLeft.y)
                                val drawCenter = Offset(g.center.x + settleX, g.center.y)
                                if (g.isRotated) {
                                    rotate(90f, pivot = drawCenter) {
                                        drawText(
                                            textLayoutResult = g.layout,
                                            brush = mainBrush,
                                            alpha = 1f,
                                            topLeft = drawTopLeft
                                        )
                                    }
                                } else {
                                    drawText(
                                        textLayoutResult = g.layout,
                                        brush = mainBrush,
                                        alpha = 1f,
                                        topLeft = drawTopLeft
                                    )
                                }
                            }
                            if (clampedRubyProgress > 0.01f) {
                                val rBrush = SolidColor(rubyCol.copy(alpha = rubyCol.alpha * clampedRubyProgress))
                                placedRubyChars.fastForEach { r ->
                                    drawText(
                                        textLayoutResult = r.layout,
                                        brush = rBrush,
                                        alpha = 1f,
                                        topLeft = Offset(r.topLeft.x + settleX, r.topLeft.y)
                                    )
                                }
                            }
                        }

                        if (placedTransGlyphs.isNotEmpty() && clampedTransProgress > 0.01f) {
                            val baseTransCol = lerpColor(translationUnfocusedColor, translationFocusedColor, p)
                            val transCol = baseTransCol.copy(alpha = baseTransCol.alpha * clampedTransProgress)
                            placedTransGlyphs.fastForEach { tg ->
                                if (tg.isRotated) {
                                    rotate(90f, pivot = tg.center) {
                                        drawText(tg.layout, color = transCol, topLeft = tg.topLeft)
                                    }
                                } else {
                                    drawText(tg.layout, color = transCol, topLeft = tg.topLeft)
                                }
                            }
                        }
                    }
                }
            )
        }
    ) { measurables, constraints ->
        val w = measuredWidthPx.coerceIn(constraints.minWidth, constraints.maxWidth.coerceAtLeast(measuredWidthPx))
        val h = measuredHeightPx.coerceIn(constraints.minHeight, constraints.maxHeight.coerceAtLeast(measuredHeightPx))
        val placeable = measurables[0].measure(Constraints.fixed(w, h))
        layout(w, h) {
            placeable.placeRelative(0, 0)
        }
    }
}

private fun unitAdvancePx(
    unit: VerticalUnit,
    layout: TextLayoutResult?,
    cellStepPx: Float,
    spaceGapPx: Float
): Float {
    return when (unit) {
        is VerticalUnit.SpaceUnit -> spaceGapPx
        is VerticalUnit.LatinRun -> {
            if (unit.isTateChuYoko) cellStepPx
            else (layout?.size?.width?.toFloat() ?: cellStepPx) + spaceGapPx * 0.28f
        }
        else -> cellStepPx
    }
}

private fun assignSubColumns(
    units: List<VerticalUnit>,
    layouts: List<TextLayoutResult?>,
    rubies: List<RubySpan>,
    maxHeightPx: Float,
    cellStepPx: Float,
    spaceGapPx: Float
): IntArray {
    val result = IntArray(units.size)
    if (units.isEmpty()) return result
    var col = 0
    var cursorY = 0f
    var i = 0
    while (i < units.size) {
        // Compute indivisible run length (never break inside a RubySpan)
        var groupEnd = i + 1
        while (groupEnd < units.size && VerticalLyricHelper.isInsideRubySpan(units, groupEnd, rubies)) {
            groupEnd++
        }
        var groupHeight = 0f
        for (k in i until groupEnd) {
            groupHeight += unitAdvancePx(units[k], layouts[k], cellStepPx, spaceGapPx)
        }
        if (cursorY > 0f && cursorY + groupHeight > maxHeightPx) {
            col++
            cursorY = 0f
        }
        for (k in i until groupEnd) {
            val adv = unitAdvancePx(units[k], layouts[k], cellStepPx, spaceGapPx)
            if (cursorY > 0f && cursorY + adv > maxHeightPx) {
                col++
                cursorY = 0f
            }
            result[k] = col
            cursorY += adv
        }
        i = groupEnd
    }
    return result
}

private fun assignSimpleSubColumns(
    units: List<VerticalUnit>,
    layouts: List<TextLayoutResult?>,
    maxHeightPx: Float,
    cellStepPx: Float,
    spaceGapPx: Float
): IntArray {
    val result = IntArray(units.size)
    var col = 0
    var cursorY = 0f
    for (i in units.indices) {
        val adv = unitAdvancePx(units[i], layouts[i], cellStepPx, spaceGapPx)
        if (cursorY > 0f && cursorY + adv > maxHeightPx) {
            col++
            cursorY = 0f
        }
        result[i] = col
        cursorY += adv
    }
    return result
}

internal fun buildVerticalCharTimings(
    line: LyricLine,
    smartWordByWord: Boolean,
    nextLineStartMs: Long
): VerticalCharTimingTable {
    val len = line.plainText.length
    val defaultStart = line.startMs.toFloat()
    val defaultEnd = line.endMs.coerceAtLeast(line.startMs + 400L).toFloat()
    val charStarts = FloatArray(len) { defaultStart }
    val charEnds = FloatArray(len) { defaultEnd }
    val wordStarts = FloatArray(len) { defaultStart }
    val wordEnds = FloatArray(len) { defaultEnd }
    if (len == 0) {
        return VerticalCharTimingTable(charStarts, charEnds, wordStarts, wordEnds)
    }

    if (line.isWordTimed && line.words.isNotEmpty()) {
        val filled = fillVerticalUncoveredRanges(line.words, line.plainText, line.startMs, nextLineStartMs)
        val breaker = BreakIterator.getCharacterInstance()

        for (w in filled) {
            val s = w.startCharIndex.coerceIn(0, len)
            val e = w.endCharIndex.coerceIn(s, len)
            if (e <= s) continue
            val slice = line.plainText.substring(s, e)
            breaker.setText(slice)
            val clusters = ArrayList<IntRange>()
            var cStart = breaker.first()
            var cEnd = breaker.next()
            while (cEnd != BreakIterator.DONE) {
                clusters.add(cStart until cEnd)
                cStart = cEnd
                cEnd = breaker.next()
            }
            if (clusters.isEmpty()) continue

            val wStart = w.startMs.toFloat()
            val wEnd = max(w.endMs.toFloat(), wStart + clusters.size.toFloat())
            val clusterDuration = ((wEnd - wStart) / clusters.size).coerceAtLeast(1f)
            var cursor = wStart
            for (range in clusters) {
                val cs = cursor
                val ce = cs + clusterDuration
                for (offset in range) {
                    val idx = s + offset
                    if (idx in 0 until len) {
                        charStarts[idx] = cs
                        charEnds[idx] = ce
                        wordStarts[idx] = wStart
                        wordEnds[idx] = wEnd
                    }
                }
                cursor = ce
            }
        }
        return VerticalCharTimingTable(charStarts, charEnds, wordStarts, wordEnds)
    }

    if (smartWordByWord) {
        val sMs = line.startMs.toFloat()
        val eMs = if (nextLineStartMs > line.startMs + 250L) {
            (nextLineStartMs - 150L).coerceAtLeast(line.startMs + 250L).toFloat()
        } else {
            (line.startMs + 4200L).toFloat()
        }
        val step = (eMs - sMs) / len
        for (idx in 0 until len) {
            val cs = sMs + idx * step
            val ce = cs + step
            charStarts[idx] = cs
            charEnds[idx] = ce
            wordStarts[idx] = cs
            wordEnds[idx] = ce
        }
    }
    return VerticalCharTimingTable(charStarts, charEnds, wordStarts, wordEnds)
}

internal fun fillVerticalUncoveredRanges(
    words: List<LyricWord>,
    plainText: String,
    lineStartMs: Long,
    nextLineStartMs: Long
): List<LyricWord> {
    if (plainText.isEmpty()) return emptyList()
    if (words.isEmpty()) {
        val endMs = if (nextLineStartMs > lineStartMs + 250L) {
            (nextLineStartMs - 150L).coerceAtLeast(lineStartMs + 250L)
        } else {
            lineStartMs + 1000L
        }
        return listOf(
            LyricWord(
                text = plainText,
                startMs = lineStartMs,
                endMs = endMs,
                startCharIndex = 0,
                endCharIndex = plainText.length
            )
        )
    }
    val sorted = words.sortedBy { it.startCharIndex }
    val out = ArrayList<LyricWord>(sorted.size + 2)
    var cursor = 0
    var lastTimeMs = lineStartMs

    for (w in sorted) {
        val ws = w.startCharIndex.coerceIn(0, plainText.length)
        val we = w.endCharIndex.coerceIn(ws, plainText.length)
        if (ws > cursor) {
            out.add(
                LyricWord(
                    text = plainText.substring(cursor, ws),
                    startMs = lastTimeMs,
                    endMs = max(lastTimeMs + 1L, w.startMs),
                    startCharIndex = cursor,
                    endCharIndex = ws
                )
            )
        }
        val isLast = w === sorted.last()
        val adjustedEnd = if (w.endMs <= w.startMs) {
            val count = (we - ws).coerceAtLeast(1).toLong()
            if (isLast && nextLineStartMs > w.startMs + 200L) {
                (nextLineStartMs - 150L).coerceAtLeast(w.startMs + count * 120L).coerceAtMost(w.startMs + 2200L)
            } else {
                w.startMs + count * 160L
            }
        } else {
            w.endMs
        }
        out.add(
            if (adjustedEnd != w.endMs) w.copy(endMs = adjustedEnd) else w
        )
        if (we > cursor) cursor = we
        lastTimeMs = max(lastTimeMs, adjustedEnd)
    }

    if (cursor < plainText.length) {
        val tailCount = (plainText.length - cursor).coerceAtLeast(1).toLong()
        val tailEnd = if (nextLineStartMs > lastTimeMs + 200L) {
            (nextLineStartMs - 150L).coerceAtLeast(lastTimeMs + tailCount * 120L).coerceAtMost(lastTimeMs + 2200L)
        } else {
            lastTimeMs + tailCount * 160L
        }
        out.add(
            LyricWord(
                text = plainText.substring(cursor, plainText.length),
                startMs = lastTimeMs,
                endMs = tailEnd,
                startCharIndex = cursor,
                endCharIndex = plainText.length
            )
        )
    }
    return out
}
