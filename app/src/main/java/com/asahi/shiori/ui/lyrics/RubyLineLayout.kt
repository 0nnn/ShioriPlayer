package com.asahi.shiori.ui.lyrics

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.LyricWord
import com.asahi.shiori.lyrics.parser.JapaneseLineBreakHelper
import com.asahi.shiori.lyrics.parser.PreparedBreakText
import java.text.BreakIterator
import kotlin.math.max
import kotlin.math.roundToInt

@Immutable
private data class DrawGlyph(
    val layout: TextLayoutResult,
    val baseTopLeft: Offset,
    val charStartMs: Float,
    val charDurationMs: Float,
    val wordStartMs: Float,
    val wordEndMs: Float,
    val isSpace: Boolean
)

@Immutable
private data class DrawRuby(
    val startIndex: Int,
    val endIndex: Int,
    val layout: TextLayoutResult,
    val topLeft: Offset
)

/**
 * Shared single-source-of-truth lyric line renderer used by BOTH [LyricView]
 * and `LyricSettingsScreen` live preview.
 *
 * Key invariants preserved:
 * - Zero `SubcomposeLayout` (uses plain `Layout` + shared `TextMeasurer`).
 * - `RubySpan` ranges `[startIndex, endIndex]` are **inclusive**.
 * - Exact `v1.2.14` furigana metrics (`0.34f` extra height, `3.5.dp` gap, `baseGlyphTop = lineBottom - baseFontSizePx * 1.06f`).
 * - Exact `v1.2.13` Compose draw invariant: word-by-word pass ALWAYS draws via `brush` with `alpha = 1f`
 *   (never alternates `color = translucent` and `brush = ...` on a cached `TextLayoutResult`).
 * - Grapheme-safe splitting via `BreakIterator.getCharacterInstance()` inside each word.
 */
@Composable
fun RubyLineLayout(
    line: LyricLine,
    mainStyle: TextStyle,
    rubyStyle: TextStyle,
    measurer: TextMeasurer,
    rubyProgress: Float,
    lineBalance: Boolean,
    modifier: Modifier = Modifier,
    alignment: Alignment.Horizontal = Alignment.Start,
    isCurrent: Boolean = true,
    isWordSweepActive: Boolean = false,
    smartWordByWord: Boolean = false,
    nextLineStartMs: Long = 0L,
    activeProgressProvider: () -> Float = { if (isCurrent) 1f else 0f },
    timeMsProvider: () -> Long = { line.startMs },
    focusedColor: Color = Color.White,
    unfocusedColor: Color = Color(0x6BFFFFFF),
    rubyFocusedColor: Color = Color(0xE8FFFFFF),
    rubyUnfocusedColor: Color = Color(0x52FFFFFF)
) {
    val density = LocalDensity.current
    val plainText = line.plainText
    val rubies = line.rubies
    val clampedRubyProgress = rubyProgress.coerceIn(0f, 1f)
    val hasVisibleRuby = rubies.isNotEmpty() && clampedRubyProgress > 0.01f

    val preparedText = remember(plainText, rubies) {
        JapaneseLineBreakHelper.prepareDisplayText(plainText, rubies)
    }

    val alignedMainStyle = remember(mainStyle, alignment) {
        mainStyle.copy(textAlign = if (alignment == Alignment.End) TextAlign.End else TextAlign.Start)
    }
    val smartStyle = remember(alignedMainStyle, plainText, lineBalance) {
        applySmartLineBreak(alignedMainStyle, plainText, lineBalance)
    }

    // Exact v1.2.14 ruby extra headroom (plus slight floor for small font sizes like 18.sp)
    val rubyExtraSp = if (hasVisibleRuby) {
        val proportional = smartStyle.fontSize.value * 0.34f
        val minHeadroom = if (smartStyle.fontSize.value < 22f) (smartStyle.fontSize.value * 0.42f) else proportional
        max(proportional, minHeadroom) * clampedRubyProgress
    } else {
        0f
    }
    val effectiveStyle = remember(smartStyle, rubyExtraSp, hasVisibleRuby) {
        if (hasVisibleRuby) {
            smartStyle.copy(
                lineHeight = (smartStyle.lineHeight.value + rubyExtraSp).sp,
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Bottom,
                    trim = LineHeightStyle.Trim.None
                )
            )
        } else {
            smartStyle
        }
    }

    // Cache measured ruby TextLayoutResults once so measure and draw passes share them
    val measuredRubyLayouts = remember(rubies, rubyStyle) {
        rubies.map { span -> measurer.measure(text = span.rubyText, style = rubyStyle) }
    }

    val useSmartSweep = !line.isWordTimed && smartWordByWord && isCurrent
    val effectiveSweep = isWordSweepActive && (line.isWordTimed || useSmartSweep)
    val cachedLayoutRef = remember { arrayOfNulls<TextLayoutResult>(1) }

    val focusedSolidBrush = remember(focusedColor) { SolidColor(focusedColor) }
    val unfocusedSolidBrush = remember(unfocusedColor) { SolidColor(unfocusedColor) }

    Layout(
        modifier = modifier,
        content = {
            Spacer(
                modifier = Modifier.drawWithCache {
                    val textLayout = cachedLayoutRef[0] ?: measurer.measure(
                        text = preparedText.displayText,
                        style = effectiveStyle,
                        constraints = Constraints(
                            minWidth = 0,
                            maxWidth = size.width.roundToInt().coerceAtLeast(1)
                        ),
                        layoutDirection = LayoutDirection.Ltr
                    )
                    val totalChars = plainText.length
                    val baseFontSizePx = smartStyle.fontSize.toPx()
                    val rubyGapPx = 3.5.dp.toPx()
                    val rubyGlideOffsetPx = 3.dp.toPx() * (1f - clampedRubyProgress)
                    val maxLiftPx = 2.4.dp.toPx()

                    val measuredRubies = if (hasVisibleRuby && totalChars > 0) {
                        measureRubies(
                            rubies = rubies,
                            rubyLayouts = measuredRubyLayouts,
                            totalChars = totalChars,
                            preparedText = preparedText,
                            measureResult = textLayout,
                            canvasWidth = size.width,
                            baseFontSizePx = baseFontSizePx,
                            rubyGapPx = rubyGapPx,
                            rubyGlideOffsetPx = rubyGlideOffsetPx
                        )
                    } else {
                        emptyList()
                    }

                    // Case 1: Line-timed (non-word-sweep) full solid line
                    if (!effectiveSweep && (!line.isWordTimed || isCurrent)) {
                        val drawRubies = measuredRubies
                        return@drawWithCache onDrawBehind {
                            drawText(
                                textLayoutResult = textLayout,
                                color = focusedColor
                            )
                            if (clampedRubyProgress > 0.01f && drawRubies.isNotEmpty()) {
                                val rColor = rubyFocusedColor.copy(
                                    alpha = rubyFocusedColor.alpha * clampedRubyProgress
                                )
                                drawRubies.fastForEach { ruby ->
                                    drawText(
                                        textLayoutResult = ruby.layout,
                                        color = rColor,
                                        topLeft = ruby.topLeft
                                    )
                                }
                            }
                        }
                    }

                    // Case 2: Word-timed inactive line smoothly fading back and settling down via activeProgress
                    if (!isCurrent) {
                        val drawRubies = measuredRubies
                        val maxSettlePx = if (line.isWordTimed) with(this) { 2.4.dp.toPx() } else 0f
                        return@drawWithCache onDrawBehind {
                            val p = activeProgressProvider().coerceIn(0f, 1f)
                            val settleLift = maxSettlePx * p
                            val mainCol = lerpColor(unfocusedColor, focusedColor, p)
                            val rubyCol = lerpColor(rubyUnfocusedColor, rubyFocusedColor, p)
                            drawText(
                                textLayoutResult = textLayout,
                                color = mainCol,
                                topLeft = Offset(0f, -settleLift)
                            )
                            if (clampedRubyProgress > 0.01f && drawRubies.isNotEmpty()) {
                                val animRubyCol = rubyCol.copy(
                                    alpha = rubyCol.alpha * clampedRubyProgress
                                )
                                drawRubies.fastForEach { ruby ->
                                    drawText(
                                        textLayoutResult = ruby.layout,
                                        color = animRubyCol,
                                        topLeft = Offset(ruby.topLeft.x, ruby.topLeft.y - settleLift)
                                    )
                                }
                            }
                        }
                    }

                    // Case 3: Active word-by-word or smart-sweep line (ALWAYS brush + alpha = 1f!)
                    val sweepWords: List<LyricWord> = if (useSmartSweep) {
                        val startMs = line.startMs
                        val endMs = if (nextLineStartMs > startMs + 250L) {
                            (nextLineStartMs - 150L).coerceAtLeast(startMs + 250L)
                        } else {
                            startMs + 4200L
                        }
                        listOf(
                            LyricWord(
                                text = plainText,
                                startMs = startMs,
                                endMs = endMs,
                                startCharIndex = 0,
                                endCharIndex = plainText.length
                            )
                        )
                    } else {
                        fillUncoveredRanges(line.words, plainText, line.startMs)
                    }

                    val charStartTimes = FloatArray(totalChars) { line.startMs.toFloat() }
                    val charEndTimes = FloatArray(totalChars) { line.startMs.toFloat() }
                    val glyphs = buildDrawGlyphs(
                        words = sweepWords,
                        plainText = plainText,
                        preparedText = preparedText,
                        measureResult = textLayout,
                        measurer = measurer,
                        charStartTimes = charStartTimes,
                        charEndTimes = charEndTimes
                    )

                    val animFocusedRuby = rubyFocusedColor.copy(alpha = rubyFocusedColor.alpha * clampedRubyProgress)
                    val animUnfocusedRuby = rubyUnfocusedColor.copy(alpha = rubyUnfocusedColor.alpha * clampedRubyProgress)
                    val animFocusedRubyBrush = SolidColor(animFocusedRuby)
                    val animUnfocusedRubyBrush = SolidColor(animUnfocusedRuby)

                    onDrawBehind {
                        val nowMs = timeMsProvider().toFloat()
                        val activeWeight = activeProgressProvider().coerceIn(0f, 1f)

                        glyphs.fastForEach { g ->
                            val wordSpan = (g.wordEndMs - g.wordStartMs).coerceAtLeast(1f)
                            val wordPct = ((nowMs - g.wordStartMs) / wordSpan).coerceIn(0f, 1f)
                            val lift = maxLiftPx * FastOutSlowInEasing.transform(wordPct) * activeWeight
                            val topLeft = Offset(g.baseTopLeft.x, g.baseTopLeft.y - lift)

                            if (g.isSpace) {
                                drawText(
                                    textLayoutResult = g.layout,
                                    topLeft = topLeft,
                                    brush = unfocusedSolidBrush,
                                    alpha = 1f
                                )
                            } else {
                                val percent = (nowMs - g.charStartMs) / g.charDurationMs
                                when {
                                    // Gradient stops span [percent - 0.34f, percent + 0.34f], so only fully lit at >= 1.34f
                                    percent >= 1.34f -> drawText(
                                        textLayoutResult = g.layout,
                                        topLeft = topLeft,
                                        brush = focusedSolidBrush,
                                        alpha = 1f
                                    )
                                    percent <= -0.34f -> drawText(
                                        textLayoutResult = g.layout,
                                        topLeft = topLeft,
                                        brush = unfocusedSolidBrush,
                                        alpha = 1f
                                    )
                                    else -> {
                                        val charW = g.layout.size.width.toFloat().coerceAtLeast(1f)
                                        val s1 = (percent - 0.34f).coerceIn(0f, 1f)
                                        val s2 = (percent + 0.34f).coerceIn(s1, 1f)
                                        drawText(
                                            textLayoutResult = g.layout,
                                            topLeft = topLeft,
                                            brush = Brush.horizontalGradient(
                                                0f to focusedColor,
                                                s1 to focusedColor,
                                                s2 to unfocusedColor,
                                                1f to unfocusedColor,
                                                startX = 0f,
                                                endX = charW
                                            ),
                                            alpha = 1f
                                        )
                                    }
                                }
                            }
                        }

                        if (clampedRubyProgress > 0.01f && measuredRubies.isNotEmpty() && totalChars > 0) {
                            measuredRubies.fastForEach { ruby ->
                                var rStart = Float.POSITIVE_INFINITY
                                var rEnd = Float.NEGATIVE_INFINITY
                                for (ci in ruby.startIndex..ruby.endIndex) {
                                    if (ci in 0 until totalChars) {
                                        if (charStartTimes[ci] < rStart) rStart = charStartTimes[ci]
                                        if (charEndTimes[ci] > rEnd) rEnd = charEndTimes[ci]
                                    }
                                }
                                if (!rStart.isFinite()) rStart = line.startMs.toFloat()
                                if (!rEnd.isFinite()) rEnd = rStart

                                val rSpan = (rEnd - rStart).coerceAtLeast(1f)
                                var rPercent = (nowMs - rStart) / rSpan

                                // Prevent stuck-gray ruby once playback passes into the next character
                                val nextCharIdx = ruby.endIndex + 1
                                if (nextCharIdx in 0 until totalChars) {
                                    val nextStart = charStartTimes[nextCharIdx]
                                    if (nextStart > rStart && nowMs >= nextStart) {
                                        rPercent = 1.16f
                                    }
                                }

                                val rLift = maxLiftPx * FastOutSlowInEasing.transform(rPercent.coerceIn(0f, 1f)) * activeWeight
                                val rubyTopLeft = Offset(ruby.topLeft.x, ruby.topLeft.y - rLift)

                                when {
                                    // Ruby gradient stops span [rPercent - 0.16f, rPercent + 0.16f]
                                    rPercent >= 1.16f -> drawText(
                                        textLayoutResult = ruby.layout,
                                        topLeft = rubyTopLeft,
                                        brush = animFocusedRubyBrush,
                                        alpha = 1f
                                    )
                                    rPercent <= -0.16f -> drawText(
                                        textLayoutResult = ruby.layout,
                                        topLeft = rubyTopLeft,
                                        brush = animUnfocusedRubyBrush,
                                        alpha = 1f
                                    )
                                    else -> {
                                        val rubyW = ruby.layout.size.width.toFloat().coerceAtLeast(1f)
                                        val s1 = (rPercent - 0.16f).coerceIn(0f, 1f)
                                        val s2 = (rPercent + 0.16f).coerceIn(s1, 1f)
                                        drawText(
                                            textLayoutResult = ruby.layout,
                                            topLeft = rubyTopLeft,
                                            brush = Brush.horizontalGradient(
                                                0f to animFocusedRuby,
                                                s1 to animFocusedRuby,
                                                s2 to animUnfocusedRuby,
                                                1f to animUnfocusedRuby,
                                                startX = 0f,
                                                endX = rubyW
                                            ),
                                            alpha = 1f
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            )
        }
    ) { measurables, constraints ->
        val maxW = constraints.maxWidth.coerceAtLeast(1)
        val layoutResult = measurer.measure(
            text = preparedText.displayText,
            style = effectiveStyle,
            constraints = Constraints(minWidth = 0, maxWidth = maxW),
            layoutDirection = LayoutDirection.Ltr
        )
        cachedLayoutRef[0] = layoutResult

        val lineCount = layoutResult.lineCount.coerceAtLeast(1)
        val heightPx = with(density) {
            (effectiveStyle.lineHeight * lineCount).roundToPx().coerceAtLeast(1)
        }
        // Use getLineRight(l) so trailing WORD_JOINER (\u2060) characters never truncate measured width
        val baseWidth = runCatching {
            (0 until lineCount).maxOf { l -> layoutResult.getLineRight(l) }
        }.getOrDefault(maxW.toFloat())

        val widthPx = if (hasVisibleRuby && plainText.isNotEmpty()) {
            var maxRight = baseWidth
            for (i in rubies.indices) {
                val span = rubies[i]
                if (span.startIndex in plainText.indices) {
                    val endIdx = span.endIndex.coerceIn(span.startIndex, plainText.lastIndex)
                    val startDisp = preparedText.toDisplayIndex(span.startIndex)
                    val endDisp = preparedText.toDisplayIndex(endIdx)
                    val startLine = layoutResult.getLineForOffset(startDisp)
                    val endLine = layoutResult.getLineForOffset(endDisp)
                    val effectiveEndDisp = if (startLine == endLine) {
                        endDisp
                    } else {
                        (layoutResult.getLineEnd(startLine, visibleEnd = true) - 1).coerceAtLeast(startDisp)
                    }
                    val boxLeft = layoutResult.getBoundingBox(startDisp).left
                    val boxRight = layoutResult.getBoundingBox(effectiveEndDisp).right
                    val rubyW = measuredRubyLayouts.getOrNull(i)?.size?.width?.toFloat() ?: 0f
                    val rubyRight = (boxLeft + boxRight) * 0.5f + rubyW * 0.5f
                    if (rubyRight > maxRight) maxRight = rubyRight
                }
            }
            maxRight.coerceAtMost(maxW.toFloat())
        } else {
            baseWidth
        }

        val resolvedW = widthPx.roundToInt().coerceIn(1, maxW)
        val placeable = measurables.first().measure(Constraints.fixed(resolvedW, heightPx))
        layout(resolvedW, heightPx) {
            placeable.place(0, 0)
        }
    }
}

private fun fillUncoveredRanges(
    words: List<LyricWord>,
    plainText: String,
    lineStartMs: Long
): List<LyricWord> {
    if (plainText.isEmpty()) return emptyList()
    if (words.isEmpty()) {
        return listOf(
            LyricWord(
                text = plainText,
                startMs = lineStartMs,
                endMs = lineStartMs + 1000L,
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
        out.add(w)
        if (we > cursor) cursor = we
        lastTimeMs = max(lastTimeMs, w.endMs)
    }

    if (cursor < plainText.length) {
        out.add(
            LyricWord(
                text = plainText.substring(cursor, plainText.length),
                startMs = lastTimeMs,
                endMs = lastTimeMs + 1L,
                startCharIndex = cursor,
                endCharIndex = plainText.length
            )
        )
    }
    return out
}

private fun measureRubies(
    rubies: List<com.asahi.shiori.lyrics.model.RubySpan>,
    rubyLayouts: List<TextLayoutResult>,
    totalChars: Int,
    preparedText: PreparedBreakText,
    measureResult: TextLayoutResult,
    canvasWidth: Float,
    baseFontSizePx: Float,
    rubyGapPx: Float,
    rubyGlideOffsetPx: Float
): List<DrawRuby> {
    val result = ArrayList<DrawRuby>(rubies.size)
    val lineEntries = HashMap<Int, MutableList<Int>>()

    for (i in rubies.indices) {
        val span = rubies[i]
        val rubyLayout = rubyLayouts.getOrNull(i) ?: continue
        if (span.startIndex !in 0 until totalChars) continue
        // RubySpan.endIndex is INCLUSIVE
        val endIdx = span.endIndex.coerceIn(span.startIndex, totalChars - 1)
        val startDisp = preparedText.toDisplayIndex(span.startIndex)
        val endDisp = preparedText.toDisplayIndex(endIdx)
        val startLine = measureResult.getLineForOffset(startDisp)
        val endLine = measureResult.getLineForOffset(endDisp)
        val effectiveEndDisp = if (startLine == endLine) {
            endDisp
        } else {
            (measureResult.getLineEnd(startLine, visibleEnd = true) - 1).coerceAtLeast(startDisp)
        }

        val boxLeft = measureResult.getBoundingBox(startDisp).left
        val boxRight = measureResult.getBoundingBox(effectiveEndDisp).right
        val centerX = (boxLeft + boxRight) * 0.5f

        val rubyWidth = rubyLayout.size.width.toFloat()
        val maxAllowedX = (canvasWidth - rubyWidth).coerceAtLeast(0f)
        val desiredX = (centerX - rubyWidth * 0.5f).coerceIn(0f, maxAllowedX)

        val prevIndices = lineEntries.getOrPut(startLine) { ArrayList() }
        val minSpacing = 2f
        val prevRight = prevIndices.lastOrNull()?.let { prevIdx ->
            result[prevIdx].topLeft.x + result[prevIdx].layout.size.width.toFloat()
        } ?: Float.NEGATIVE_INFINITY

        var finalX = max(desiredX, prevRight + minSpacing).coerceAtMost(maxAllowedX)

        // If right-edge clamping forces overlap with the previous ruby, gently nudge earlier rubies left
        if (prevIndices.isNotEmpty() && finalX < prevRight + minSpacing) {
            var deficit = (prevRight + minSpacing) - finalX
            for (k in prevIndices.lastIndex downTo 0) {
                if (deficit <= 0f) break
                val idx = prevIndices[k]
                val item = result[idx]
                val leftLimit = if (k == 0) {
                    0f
                } else {
                    val leftPrev = result[prevIndices[k - 1]]
                    leftPrev.topLeft.x + leftPrev.layout.size.width.toFloat() + minSpacing
                }
                val shift = minOf(deficit, (item.topLeft.x - leftLimit).coerceAtLeast(0f))
                if (shift > 0f) {
                    result[idx] = item.copy(topLeft = Offset(item.topLeft.x - shift, item.topLeft.y))
                    deficit -= shift
                }
            }
            val updatedPrevRight = result[prevIndices.last()].let {
                it.topLeft.x + it.layout.size.width.toFloat()
            }
            finalX = max(updatedPrevRight + minSpacing, finalX).coerceAtMost(maxAllowedX)
        }

        val lineTop = measureResult.getLineTop(startLine)
        val lineBottom = measureResult.getLineBottom(startLine)
        // Exact v1.2.14 ruby vertical spacing
        val baseGlyphTop = lineBottom - baseFontSizePx * 1.06f
        val desiredRubyTop = baseGlyphTop - rubyLayout.size.height - rubyGapPx
        val rubyY = desiredRubyTop.coerceIn(
            lineTop,
            (lineBottom - rubyLayout.size.height).coerceAtLeast(lineTop)
        ) + rubyGlideOffsetPx

        prevIndices.add(result.size)
        result.add(
            DrawRuby(
                startIndex = span.startIndex,
                endIndex = endIdx,
                layout = rubyLayout,
                topLeft = Offset(finalX, rubyY)
            )
        )
    }
    return result
}

private fun buildDrawGlyphs(
    words: List<LyricWord>,
    plainText: String,
    preparedText: PreparedBreakText,
    measureResult: TextLayoutResult,
    measurer: TextMeasurer,
    charStartTimes: FloatArray,
    charEndTimes: FloatArray
): List<DrawGlyph> {
    val totalChars = plainText.length
    val glyphs = ArrayList<DrawGlyph>(totalChars)
    val style = measureResult.layoutInput.style
    val constraints = measureResult.layoutInput.constraints
    val breaker = BreakIterator.getCharacterInstance()

    for (word in words) {
        val text = word.text
        if (text.isEmpty()) continue

        breaker.setText(text)
        val clusters = ArrayList<IntRange>()
        var start = breaker.first()
        var end = breaker.next()
        while (end != BreakIterator.DONE) {
            clusters.add(start until end)
            start = end
            end = breaker.next()
        }
        if (clusters.isEmpty()) continue

        val wStart = word.startMs.toFloat()
        val wEnd = max(word.endMs.toFloat(), wStart + clusters.size.toFloat())
        val clusterDuration = ((wEnd - wStart) / clusters.size).coerceAtLeast(1f)
        var cursorTime = wStart

        for (range in clusters) {
            val clusterText = text.substring(range.first, range.last + 1)
            val charIdxInPlain = (word.startCharIndex + range.first).coerceIn(0, (totalChars - 1).coerceAtLeast(0))
            val cStart = cursorTime
            val cEnd = cStart + clusterDuration

            for (offset in range) {
                val pi = word.startCharIndex + offset
                if (pi in 0 until totalChars) {
                    charStartTimes[pi] = cStart
                    charEndTimes[pi] = cEnd
                }
            }

            val dispIdx = preparedText.toDisplayIndex(charIdxInPlain)
            val glyphLayout = measurer.measure(
                text = clusterText,
                style = style,
                constraints = constraints
            )
            val box = measureResult.getBoundingBox(dispIdx)
            glyphs.add(
                DrawGlyph(
                    layout = glyphLayout,
                    baseTopLeft = box.topLeft,
                    charStartMs = cStart,
                    charDurationMs = clusterDuration,
                    wordStartMs = wStart,
                    wordEndMs = wEnd,
                    isSpace = clusterText.all { it == ' ' || it == '\u3000' }
                )
            )
            cursorTime = cEnd
        }
    }
    return glyphs
}
