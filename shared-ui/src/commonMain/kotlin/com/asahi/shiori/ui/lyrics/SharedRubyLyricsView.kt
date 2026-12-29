package com.asahi.shiori.ui.lyrics

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.model.LyricWeight
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.lyrics.model.RubySpan
import com.asahi.shiori.lyrics.model.VerticalLyricHelper
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.ShioriMotion
import kotlin.math.abs

data class RubySegment(
    val text: String,
    val rubyText: String? = null
)

/**
 * Splits [plainText] into ordered display segments using [rubies].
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
 * Multiplatform synced lyrics renderer powered by Shiori's shared [RubyLineLayout]
 * and [VerticalRubyColumn] engines, supporting both Horizontal Furigana and
 * Right-to-Left Vertical CJK modes with depth-of-field blur and edge fade masks.
 */
@Composable
fun SharedRubyLyricsView(
    lyrics: ParsedLyrics,
    activeLineIndex: Int,
    positionMs: Long = 0L,
    durationMs: Long = 0L,
    showRuby: Boolean,
    showTranslation: Boolean,
    verticalCjkMode: Boolean,
    blurEnabled: Boolean = true,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
    emptyMessage: String? = null
) {
    val strings = LocalShioriStrings.current
    if (lyrics.isEmpty) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = emptyMessage ?: strings.noLyrics,
                color = Color.White.copy(alpha = 0.56f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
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
            positionMs = positionMs,
            durationMs = durationMs,
            showRuby = showRuby,
            showTranslation = showTranslation,
            blurEnabled = blurEnabled,
            onSeekTo = onSeekTo,
            modifier = modifier
        )
    } else {
        SharedHorizontalRubyLyrics(
            lyrics = lyrics,
            activeLineIndex = activeLineIndex,
            positionMs = positionMs,
            showRuby = showRuby,
            showTranslation = showTranslation,
            blurEnabled = blurEnabled,
            onSeekTo = onSeekTo,
            modifier = modifier
        )
    }
}

@Composable
private fun SharedHorizontalRubyLyrics(
    lyrics: ParsedLyrics,
    activeLineIndex: Int,
    positionMs: Long,
    showRuby: Boolean,
    showTranslation: Boolean,
    blurEnabled: Boolean,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val rowShape = remember { FlamingoRoundedCornerShape(16.dp) }

    val mainStyle = remember {
        buildLyricMainTextStyle(
            fontSizeSp = 29f,
            weight = LyricWeight.EXTRA_BOLD,
            lineBalance = false
        )
    }
    val rubyStyle = remember(mainStyle) { buildLyricRubyTextStyle(mainStyle) }
    val rubyProgress by animateFloatAsState(
        targetValue = if (showRuby) 1f else 0f,
        animationSpec = ShioriMotion.lyricalTween(380),
        label = "shared_ruby_bloom"
    )

    LaunchedEffect(activeLineIndex) {
        if (activeLineIndex in lyrics.lines.indices) {
            val target = (activeLineIndex - 1).coerceAtLeast(0)
            listState.animateScrollToItem(target)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.08f to Color.Black,
                        0.84f to Color.Black,
                        0.96f to Color.Transparent,
                        1f to Color.Transparent
                    ),
                    blendMode = BlendMode.DstIn
                )
            },
        contentPadding = PaddingValues(top = 84.dp, bottom = 140.dp, start = 8.dp, end = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        itemsIndexed(
            items = lyrics.lines,
            key = { idx, line -> "${idx}_${line.startMs}" }
        ) { idx, line ->
            if (line.isInterlude) {
                if (idx == activeLineIndex) {
                    Text(
                        text = "•  •  •",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.86f),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
                return@itemsIndexed
            }

            val isActive = idx == activeLineIndex
            val distance = if (activeLineIndex >= 0) abs(idx - activeLineIndex) else 1
            val hoverSource = remember { MutableInteractionSource() }
            val hovered by hoverSource.collectIsHoveredAsState()

            val activeProgress by animateFloatAsState(
                targetValue = if (isActive) 1f else 0f,
                animationSpec = ShioriMotion.lyricalTween(ShioriMotion.LYRIC_FOCUS_DURATION_MS),
                label = "lyric_focus_progress"
            )
            val lineAlpha by animateFloatAsState(
                targetValue = when {
                    isActive -> 1f
                    hovered -> 0.86f
                    distance == 1 -> 0.48f
                    else -> 0.28f
                },
                animationSpec = ShioriMotion.lyricalTween(ShioriMotion.LYRIC_FOCUS_DURATION_MS),
                label = "lyric_alpha"
            )
            val lineScale by animateFloatAsState(
                targetValue = if (isActive) 1.02f else 0.97f,
                animationSpec = ShioriMotion.lyricalTween(ShioriMotion.LYRIC_FOCUS_DURATION_MS),
                label = "lyric_scale"
            )
            val blurRadius by animateDpAsState(
                targetValue = when {
                    !blurEnabled || isActive || hovered -> 0.dp
                    distance == 1 -> 1.4.dp
                    else -> 2.8.dp
                },
                animationSpec = ShioriMotion.lyricalTween(ShioriMotion.LYRIC_FOCUS_DURATION_MS),
                label = "lyric_depth_blur"
            )

            val nextStartMs = lyrics.lines.getOrNull(idx + 1)?.startMs ?: (line.startMs + 4200L)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(rowShape)
                    .background(if (hovered) Color.White.copy(alpha = 0.06f) else Color.Transparent)
                    .hoverable(hoverSource)
                    .clickable { onSeekTo(line.startMs) }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .graphicsLayer {
                        alpha = lineAlpha
                        scaleX = lineScale
                        scaleY = lineScale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                    .then(if (blurRadius > 0.1.dp) Modifier.blur(blurRadius) else Modifier),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RubyLineLayout(
                    line = line,
                    mainStyle = mainStyle,
                    rubyStyle = rubyStyle,
                    measurer = measurer,
                    rubyProgress = rubyProgress,
                    lineBalance = false,
                    isCurrent = isActive,
                    isWordSweepActive = isActive && line.isWordTimed,
                    smartWordByWord = false,
                    nextLineStartMs = nextStartMs,
                    activeProgressProvider = { activeProgress },
                    timeMsProvider = { positionMs },
                    focusedColor = Color.White,
                    unfocusedColor = Color.White.copy(alpha = 0.72f),
                    rubyFocusedColor = Color.White.copy(alpha = 0.92f),
                    rubyUnfocusedColor = Color.White.copy(alpha = 0.62f),
                    modifier = Modifier.fillMaxWidth()
                )

                if (showTranslation && line.hasTranslation) {
                    Text(
                        text = line.translation.orEmpty(),
                        fontSize = 16.5.sp,
                        lineHeight = 22.sp,
                        fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                        color = Color.White.copy(alpha = if (isActive) 0.78f else 0.58f)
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
    positionMs: Long,
    durationMs: Long,
    showRuby: Boolean,
    showTranslation: Boolean,
    blurEnabled: Boolean,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val rowState = rememberLazyListState()
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val colShape = remember { FlamingoRoundedCornerShape(14.dp) }

    val mainStyle = remember {
        buildLyricMainTextStyle(
            fontSizeSp = 26f,
            weight = LyricWeight.EXTRA_BOLD,
            lineBalance = false
        )
    }
    val rubyStyle = remember(mainStyle) { buildLyricRubyTextStyle(mainStyle) }
    val transStyle = remember {
        buildLyricMainTextStyle(
            fontSizeSp = 15f,
            weight = LyricWeight.MEDIUM,
            lineBalance = false
        )
    }
    val rubyProgress by animateFloatAsState(
        targetValue = if (showRuby) 1f else 0f,
        animationSpec = ShioriMotion.lyricalTween(380),
        label = "v_ruby_bloom"
    )
    val transProgress by animateFloatAsState(
        targetValue = if (showTranslation) 1f else 0f,
        animationSpec = ShioriMotion.lyricalTween(380),
        label = "v_trans_fade"
    )

    LaunchedEffect(activeLineIndex) {
        if (activeLineIndex in lyrics.lines.indices) {
            val target = (activeLineIndex - 1).coerceAtLeast(0)
            rowState.animateScrollToItem(target)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val columnMaxHeight = (maxHeight - 48.dp).coerceAtLeast(220.dp)

        LazyRow(
            state = rowState,
            reverseLayout = true,
            modifier = Modifier
                .fillMaxSize()
                .padding(end = 14.dp)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Transparent,
                            0.12f to Color.Black,
                            0.90f to Color.Black,
                            1f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                },
            contentPadding = PaddingValues(horizontal = 36.dp, vertical = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(26.dp),
            verticalAlignment = Alignment.Top
        ) {
            itemsIndexed(
                items = lyrics.lines,
                key = { idx, line -> "v_${idx}_${line.startMs}" }
            ) { idx, line ->
                if (line.isInterlude) return@itemsIndexed
                val isActive = idx == activeLineIndex
                val distance = if (activeLineIndex >= 0) abs(idx - activeLineIndex) else 1
                val hoverSource = remember { MutableInteractionSource() }
                val hovered by hoverSource.collectIsHoveredAsState()

                val activeProgress by animateFloatAsState(
                    targetValue = if (isActive) 1f else 0f,
                    animationSpec = ShioriMotion.lyricalTween(ShioriMotion.LYRIC_FOCUS_DURATION_MS),
                    label = "v_lyric_focus"
                )
                val colAlpha by animateFloatAsState(
                    targetValue = when {
                        isActive -> 1f
                        hovered -> 0.88f
                        distance == 1 -> 0.46f
                        else -> 0.25f
                    },
                    animationSpec = ShioriMotion.lyricalTween(ShioriMotion.LYRIC_FOCUS_DURATION_MS),
                    label = "v_lyric_alpha"
                )
                val blurRadius by animateDpAsState(
                    targetValue = when {
                        !blurEnabled || isActive || hovered -> 0.dp
                        distance == 1 -> 1.5.dp
                        else -> 3.0.dp
                    },
                    animationSpec = ShioriMotion.lyricalTween(ShioriMotion.LYRIC_FOCUS_DURATION_MS),
                    label = "v_lyric_blur"
                )
                val nextStartMs = lyrics.lines.getOrNull(idx + 1)?.startMs ?: (line.startMs + 4200L)

                Box(
                    modifier = Modifier
                        .clip(colShape)
                        .background(if (hovered) Color.White.copy(alpha = 0.06f) else Color.Transparent)
                        .hoverable(hoverSource)
                        .clickable { onSeekTo(line.startMs) }
                        .padding(horizontal = 6.dp, vertical = 8.dp)
                        .graphicsLayer { alpha = colAlpha }
                        .then(if (blurRadius > 0.1.dp) Modifier.blur(blurRadius) else Modifier)
                ) {
                    VerticalRubyColumn(
                        line = line,
                        mainStyle = mainStyle,
                        rubyStyle = rubyStyle,
                        translationStyle = transStyle,
                        measurer = measurer,
                        rubyProgress = rubyProgress,
                        translationProgress = transProgress,
                        maxColumnHeight = columnMaxHeight,
                        isCurrent = isActive,
                        isWordSweepActive = isActive && line.isWordTimed,
                        smartWordByWord = false,
                        nextLineStartMs = nextStartMs,
                        activeProgressProvider = { activeProgress },
                        timeMsProvider = { positionMs },
                        focusedColor = Color.White,
                        unfocusedColor = Color.White.copy(alpha = 0.72f),
                        rubyFocusedColor = Color.White.copy(alpha = 0.90f),
                        rubyUnfocusedColor = Color.White.copy(alpha = 0.62f),
                        translationFocusedColor = Color.White.copy(alpha = 0.78f),
                        translationUnfocusedColor = Color.White.copy(alpha = 0.56f)
                    )
                }
            }
        }

        // Sleek right-edge vertical progress accent (matching Android vertical lyrics)
        if (durationMs > 0L) {
            val fraction = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 2.dp, top = 24.dp, bottom = 24.dp)
                    .width(4.dp)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(fraction.coerceAtLeast(0.02f))
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.85f))
                )
            }
        }
    }
}
