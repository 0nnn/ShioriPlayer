package com.asahi.shiori.ui.lyrics

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.lyrics.model.RubySpan
import com.asahi.shiori.lyrics.model.VerticalLyricHelper
import com.asahi.shiori.lyrics.model.VerticalUnit
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme

data class RubySegment(
    val text: String,
    val rubyText: String? = null
)

/**
 * Splits [plainText] into ordered display segments using [rubies].
 * Plain runs outside ruby spans are split into wrap-friendly pieces so Japanese sentences wrap
 * cleanly inside Compose FlowRow without overflowing horizontally.
 */
fun splitLineIntoRubySegments(
    plainText: String,
    rubies: List<RubySpan>
): List<RubySegment> {
    if (plainText.isEmpty()) return emptyList()
    if (rubies.isEmpty()) return listOf(RubySegment(plainText, null))

    val sorted = rubies
        .filter { it.startIndex in plainText.indices && it.endIndex in plainText.indices }
        .sortedBy { it.startIndex }

    val result = ArrayList<RubySegment>(sorted.size * 2 + 2)
    var cursor = 0
    for (span in sorted) {
        if (span.startIndex < cursor) continue
        if (span.startIndex > cursor) {
            appendWrapFriendlyPlain(plainText.substring(cursor, span.startIndex), result)
        }
        result.add(
            RubySegment(
                text = plainText.substring(span.startIndex, span.endIndex + 1),
                rubyText = span.rubyText
            )
        )
        cursor = span.endIndex + 1
    }
    if (cursor < plainText.length) {
        appendWrapFriendlyPlain(plainText.substring(cursor), result)
    }
    return result
}

private fun appendWrapFriendlyPlain(plain: String, out: MutableList<RubySegment>) {
    var i = 0
    while (i < plain.length) {
        val ch = plain[i]
        if (ch.isLetterOrDigit() && ch.code < 128) {
            val start = i
            while (i < plain.length && plain[i].isLetterOrDigit() && plain[i].code < 128) {
                i++
            }
            out.add(RubySegment(plain.substring(start, i), null))
        } else {
            out.add(RubySegment(ch.toString(), null))
            i++
        }
    }
}

/**
 * Multiplatform synced lyrics view supporting both Horizontal Furigana and
 * Traditional Right-to-Left Vertical CJK (Tategaki) modes.
 */
@Composable
fun SharedRubyLyricsView(
    lyrics: ParsedLyrics,
    activeLineIndex: Int,
    showRuby: Boolean,
    showTranslation: Boolean,
    verticalCjkMode: Boolean,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
    emptyMessage: String = "No lyrics found for this track"
) {
    val colors = FlamingoTheme.colors
    if (lyrics.isEmpty) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = emptyMessage,
                color = colors.textSecondary,
                fontSize = 15.sp,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val useVertical = verticalCjkMode && remember(lyrics) { VerticalLyricHelper.isCjkVerticalEligible(lyrics) }
    if (useVertical) {
        SharedVerticalRubyLyrics(
            lyrics = lyrics,
            activeLineIndex = activeLineIndex,
            showRuby = showRuby,
            showTranslation = showTranslation,
            onSeekTo = onSeekTo,
            modifier = modifier
        )
    } else {
        SharedHorizontalRubyLyrics(
            lyrics = lyrics,
            activeLineIndex = activeLineIndex,
            showRuby = showRuby,
            showTranslation = showTranslation,
            onSeekTo = onSeekTo,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SharedHorizontalRubyLyrics(
    lyrics: ParsedLyrics,
    activeLineIndex: Int,
    showRuby: Boolean,
    showTranslation: Boolean,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val listState = rememberLazyListState()
    val rowShape = remember { FlamingoRoundedCornerShape(14.dp) }

    LaunchedEffect(activeLineIndex) {
        if (activeLineIndex in lyrics.lines.indices) {
            val target = (activeLineIndex - 1).coerceAtLeast(0)
            listState.animateScrollToItem(target)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 44.dp, horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        itemsIndexed(
            items = lyrics.lines,
            key = { idx, line -> "${idx}_${line.startMs}" }
        ) { idx, line ->
            if (line.isInterlude) {
                if (idx == activeLineIndex) {
                    Text(
                        text = "• • •",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
                return@itemsIndexed
            }

            val isActive = idx == activeLineIndex
            val textColor by animateColorAsState(
                targetValue = if (isActive) colors.onBackground else colors.onBackground.copy(alpha = 0.34f),
                animationSpec = tween(220),
                label = "lyric_line_color"
            )
            val rubyColor by animateColorAsState(
                targetValue = if (isActive) colors.primary else colors.textSecondary.copy(alpha = 0.55f),
                animationSpec = tween(220),
                label = "lyric_ruby_color"
            )
            val segments = remember(line.plainText, line.rubies, showRuby) {
                if (showRuby && line.hasRuby) {
                    splitLineIntoRubySegments(line.plainText, line.rubies)
                } else {
                    emptyList()
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(rowShape)
                    .clickable { onSeekTo(line.startMs) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (showRuby && line.hasRuby) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(0.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        segments.forEach { seg ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom
                            ) {
                                Text(
                                    text = seg.rubyText ?: " ",
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (seg.rubyText != null) rubyColor else Color.Transparent
                                )
                                Text(
                                    text = seg.text,
                                    fontSize = if (isActive) 24.sp else 20.sp,
                                    lineHeight = if (isActive) 30.sp else 26.sp,
                                    fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = textColor
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = line.plainText,
                        fontSize = if (isActive) 24.sp else 20.sp,
                        lineHeight = if (isActive) 32.sp else 28.sp,
                        fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                        color = textColor
                    )
                }

                if (showTranslation && line.hasTranslation) {
                    Text(
                        text = line.translation.orEmpty(),
                        fontSize = if (isActive) 15.sp else 13.sp,
                        lineHeight = 20.sp,
                        fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                        color = if (isActive) colors.onBackground.copy(alpha = 0.80f) else colors.textSecondary.copy(alpha = 0.55f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SharedVerticalRubyLyrics(
    lyrics: ParsedLyrics,
    activeLineIndex: Int,
    showRuby: Boolean,
    showTranslation: Boolean,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val rowState = rememberLazyListState()
    val colShape = remember { FlamingoRoundedCornerShape(14.dp) }

    LaunchedEffect(activeLineIndex) {
        if (activeLineIndex in lyrics.lines.indices) {
            rowState.animateScrollToItem(activeLineIndex)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        LazyRow(
            state = rowState,
            reverseLayout = true,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            itemsIndexed(
                items = lyrics.lines,
                key = { idx, line -> "v_${idx}_${line.startMs}" }
            ) { idx, line ->
                if (line.isInterlude) return@itemsIndexed
                val isActive = idx == activeLineIndex
                VerticalLyricColumn(
                    line = line,
                    isActive = isActive,
                    showRuby = showRuby,
                    shape = colShape,
                    onClick = { onSeekTo(line.startMs) }
                )
            }
        }

        if (showTranslation && activeLineIndex in lyrics.lines.indices) {
            val activeTranslation = lyrics.lines[activeLineIndex].translation
            if (!activeTranslation.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = activeTranslation,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onBackground.copy(alpha = 0.84f),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun VerticalLyricColumn(
    line: LyricLine,
    isActive: Boolean,
    showRuby: Boolean,
    shape: FlamingoRoundedCornerShape,
    onClick: () -> Unit
) {
    val colors = FlamingoTheme.colors
    val units = remember(line.plainText, line.rubies) {
        VerticalLyricHelper.tokenizeForVertical(line.plainText, line.rubies)
    }
    val rubyByStart = remember(line.rubies) {
        line.rubies.associateBy { it.startIndex }
    }
    val glyphColor by animateColorAsState(
        targetValue = if (isActive) colors.onBackground else colors.onBackground.copy(alpha = 0.34f),
        animationSpec = tween(220),
        label = "v_lyric_color"
    )
    val rubyColor = if (isActive) colors.primary else colors.textSecondary.copy(alpha = 0.55f)

    Row(
        modifier = Modifier
            .fillMaxHeight()
            .clip(shape)
            .clickable(onClick = onClick)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            units.forEach { unit ->
                val matchingRuby = if (showRuby) rubyByStart[unit.startCharIndex] else null
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    when (unit) {
                        is VerticalUnit.UprightChar -> Text(
                            text = unit.ch.toString(),
                            fontSize = if (isActive) 22.sp else 19.sp,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                            color = glyphColor
                        )
                        is VerticalUnit.RotatedChar -> Text(
                            text = unit.ch.toString(),
                            fontSize = if (isActive) 20.sp else 18.sp,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                            color = glyphColor,
                            modifier = Modifier.rotate(90f)
                        )
                        is VerticalUnit.LatinRun -> if (unit.isTateChuYoko) {
                            Text(
                                text = unit.text,
                                fontSize = if (isActive) 16.sp else 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = glyphColor
                            )
                        } else {
                            unit.text.forEach { ch ->
                                Text(
                                    text = ch.toString(),
                                    fontSize = 14.sp,
                                    color = glyphColor,
                                    modifier = Modifier.rotate(90f)
                                )
                            }
                        }
                        is VerticalUnit.SpaceUnit -> Spacer(modifier = Modifier.height(10.dp))
                    }

                    if (matchingRuby != null) {
                        Column(
                            modifier = Modifier.width(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            matchingRuby.rubyText.forEach { rCh ->
                                Text(
                                    text = rCh.toString(),
                                    fontSize = 9.sp,
                                    lineHeight = 10.sp,
                                    color = rubyColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
