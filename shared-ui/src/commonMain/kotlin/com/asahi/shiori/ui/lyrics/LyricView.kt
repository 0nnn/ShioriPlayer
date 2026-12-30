package com.asahi.shiori.ui.lyrics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.lyrics.model.LyricAlignment
import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.playback.findActiveLyricIndex
import com.asahi.shiori.ui.components.platformSupportsBlur
import com.asahi.shiori.ui.components.rememberPlatformHapticClick
import com.asahi.shiori.ui.strings.LocalShioriStrings
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * High-performance Compose lyric view with zero singleton reads and a single
 * `withFrameNanos` clock active only when [isVisible] && [isPlaying].
 */
@Composable
fun LyricView(
    lyrics: ParsedLyrics,
    activeLyricIndex: Int,
    positionProvider: () -> Long,
    lyricTimeOffsetMs: Int,
    isPlaying: Boolean,
    isVisible: Boolean,
    config: LyricStyleConfig,
    compactHeight: Boolean,
    onSeekLine: (Long) -> Unit,
    onBackgroundTap: () -> Unit,
    modifier: Modifier = Modifier,
    positionMs: Long = 0L,
    scrubPreviewPositionMs: Long? = null,
    applyInternalFade: Boolean = true,
    contentAlphaProvider: () -> Float = { 1f },
    onUserScrollingChanged: (Boolean) -> Unit = {}
) {
    val hapticClick = rememberPlatformHapticClick()
    val strings = LocalShioriStrings.current
    val density = LocalDensity.current

    if (lyrics.isEmpty) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxHeight(if (compactHeight) 0.56f else 1f)
                .fillMaxWidth()
                .graphicsLayer { alpha = contentAlphaProvider() }
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onBackgroundTap
                )
        ) {
            Text(
                text = strings.noLyrics,
                fontSize = 18.sp,
                color = Color.White.copy(alpha = 0.85f)
            )
        }
        return
    }

    val initialListIndex = (activeLyricIndex.coerceAtLeast(0) + 1).coerceAtMost(lyrics.lines.size)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialListIndex)
    val scrollController = remember(listState) { LyricScrollController(listState) }
    val measurer = rememberTextMeasurer(cacheSize = 256)
    val mainTextStyle = remember(config.fontSizeSp, config.weight, config.lineBalance) {
        buildLyricMainTextStyle(config.fontSizeSp, config.weight, config.lineBalance)
    }
    val rubyTextStyle = remember(mainTextStyle) { buildLyricRubyTextStyle(mainTextStyle) }
    val subTextSizeSp = remember(config.fontSizeSp) {
        (config.fontSizeSp * 0.60f).coerceIn(14f, 24f).roundToInt()
    }
    val supportBlur = platformSupportsBlur()

    val isScrubPreviewing = scrubPreviewPositionMs != null
    val effectiveActiveIndex = remember(activeLyricIndex, scrubPreviewPositionMs, lyrics.lines, lyricTimeOffsetMs) {
        if (scrubPreviewPositionMs != null) {
            findActiveLyricIndex(
                lyrics.lines,
                (scrubPreviewPositionMs + lyricTimeOffsetMs).coerceAtLeast(0L)
            )
        } else {
            activeLyricIndex
        }
    }

    // Single frame-synced clock for the entire lyric list (refreshes immediately on paused seeks or scrub preview)
    val frameTimeMs = remember {
        mutableLongStateOf(((scrubPreviewPositionMs ?: positionProvider()) + lyricTimeOffsetMs).coerceAtLeast(0L))
    }
    LaunchedEffect(effectiveActiveIndex, lyrics, isVisible, lyricTimeOffsetMs, positionMs, scrubPreviewPositionMs) {
        frameTimeMs.longValue = ((scrubPreviewPositionMs ?: positionProvider()) + lyricTimeOffsetMs).coerceAtLeast(0L)
    }
    LaunchedEffect(isVisible, isPlaying, lyricTimeOffsetMs, isScrubPreviewing) {
        while (isVisible && isPlaying && !isScrubPreviewing) {
            withFrameNanos {
                frameTimeMs.longValue = (positionProvider() + lyricTimeOffsetMs).coerceAtLeast(0L)
            }
        }
    }

    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()
    val isScrolling = listState.isScrollInProgress
    LaunchedEffect(isUserDragging, isScrolling, scrollController.userScrollVersion) {
        if (isUserDragging) {
            scrollController.isUserScrolling = true
            scrollController.autoScrollEnabled = false
            onUserScrollingChanged(true)
        } else if (isScrolling && scrollController.isUserScrolling) {
            // Wait for momentum fling to finish before starting the auto-resume countdown
            onUserScrollingChanged(true)
        } else if (!scrollController.autoScrollEnabled || scrollController.isUserScrolling) {
            delay(1800L)
            scrollController.isUserScrolling = false
            scrollController.autoScrollEnabled = true
            onUserScrollingChanged(false)
        } else {
            onUserScrollingChanged(false)
        }
    }

    // Initial jump once viewport height is measured
    LaunchedEffect(lyrics, scrollController.viewportHeightPx) {
        if (scrollController.viewportHeightPx <= 0) return@LaunchedEffect
        val target = effectiveActiveIndex.coerceAtLeast(0)
        scrollController.resumeImmediately(target)
        runCatching {
            scrollController.scrollToActiveLine(
                activeIndex = target,
                density = density.density,
                animated = false
            )
        }
    }

    LaunchedEffect(
        effectiveActiveIndex,
        isScrubPreviewing,
        scrollController.autoScrollEnabled,
        scrollController.viewportHeightPx,
        config.showTranslation,
        config.showFurigana
    ) {
        if (scrollController.viewportHeightPx <= 0 || effectiveActiveIndex < 0) return@LaunchedEffect
        if (isScrubPreviewing) {
            scrollController.resumeImmediately(effectiveActiveIndex)
            runCatching {
                scrollController.scrollToActiveLine(
                    activeIndex = effectiveActiveIndex,
                    density = density.density,
                    animated = true
                )
            }
        } else if (scrollController.autoScrollEnabled) {
            runCatching {
                scrollController.scrollToActiveLine(
                    activeIndex = effectiveActiveIndex,
                    density = density.density,
                    animated = true
                )
            }
        }
    }

    val focusIndex = if (effectiveActiveIndex < 0 && lyrics.lines.firstOrNull()?.isInterlude == true) {
        0
    } else {
        effectiveActiveIndex
    }

    val activeVisible by remember(listState, focusIndex, scrollController.autoScrollEnabled) {
        derivedStateOf {
            focusIndex >= 0 &&
                scrollController.autoScrollEnabled &&
                listState.layoutInfo.visibleItemsInfo.any { it.index == focusIndex + 1 }
        }
    }

    val listModifier = modifier
        .fillMaxSize()
        .then(
            if (applyInternalFade) {
                Modifier
                    .graphicsLayer {
                        alpha = contentAlphaProvider()
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.05f to Color.Black,
                                0.86f to Color.Black,
                                1f to Color.Transparent
                            ),
                            blendMode = BlendMode.DstIn
                        )
                    }
            } else {
                Modifier
            }
        )
        .clickable(
            indication = null,
            interactionSource = remember { MutableInteractionSource() },
            onClick = onBackgroundTap
        )
        .nestedScroll(scrollController.nestedScrollConnection)
        .onSizeChanged {
            if (it.height > 0 && it.height != scrollController.viewportHeightPx) {
                scrollController.viewportHeightPx = it.height
            }
        }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 16.dp),
        modifier = listModifier
    ) {
        item(key = "__lyric_top_spacer__") {
            Spacer(modifier = Modifier.height(60.dp))
        }

        itemsIndexed(
            items = lyrics.lines,
            key = { index, line -> "${index}_${line.startMs}_${line.plainText.hashCode()}" }
        ) { index, line ->
            val isCurrent = index == focusIndex
            val nextStartMs = lyrics.lines.getOrNull(index + 1)?.startMs ?: line.endMs.coerceAtLeast(line.startMs)

            val blurDp = if (!activeVisible || isCurrent || !config.blurEnabled || !supportBlur || focusIndex < 0) {
                0f
            } else {
                val dist = abs(index - focusIndex)
                if (dist <= 1) 1.5f else (1.5f + (dist - 1) * 1.6f).coerceAtMost(6.5f)
            }

            // Authentic Apple Music elastic lag wave cascade (matching dd8325e)
            val waveOffset = remember(line) { Animatable(0f) }
            LaunchedEffect(scrollController.waveEpoch, scrollController.isUserScrolling) {
                if (scrollController.isUserScrolling) {
                    if (waveOffset.value != 0f) {
                        waveOffset.animateTo(0f, spring(dampingRatio = 0.92f, stiffness = 360f))
                    }
                    return@LaunchedEffect
                }
                if (scrollController.waveEpoch == 0) return@LaunchedEffect
                val dir = scrollController.waveDirection
                val rank = if (dir > 0) index - focusIndex else focusIndex - index
                if (rank in 1..8 && activeVisible) {
                    val lagFactor = (0.18f + rank * 0.055f).coerceAtMost(0.52f)
                    val initialLag = scrollController.waveMagnitudePx * lagFactor * dir
                    waveOffset.snapTo(initialLag)
                    delay((rank * 24L).coerceAtMost(150L))
                    waveOffset.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = 145f)
                    )
                } else if (waveOffset.value != 0f) {
                    waveOffset.animateTo(0f, spring(dampingRatio = 0.90f, stiffness = 210f))
                }
            }

            LyricLineItem(
                line = line,
                isCurrent = isCurrent,
                isPlaying = isPlaying,
                nextLineStartMs = nextStartMs,
                mainTextStyle = mainTextStyle,
                rubyTextStyle = rubyTextStyle,
                subTextSizeSp = subTextSizeSp,
                config = config,
                blurTargetDp = blurDp,
                waveTranslationY = { waveOffset.value },
                timeMsProvider = { frameTimeMs.longValue },
                measurer = measurer,
                onClick = {
                    hapticClick()
                    scrollController.resumeImmediately(index)
                    val targetSeekMs = (line.startMs - lyricTimeOffsetMs).coerceAtLeast(0L)
                    onSeekLine(targetSeekMs)
                }
            )
        }

        item(key = "__lyric_bottom_spacer__") {
            Spacer(modifier = Modifier.height(500.dp))
        }
    }
}

@Composable
private fun LyricLineItem(
    line: LyricLine,
    isCurrent: Boolean,
    isPlaying: Boolean,
    nextLineStartMs: Long,
    mainTextStyle: androidx.compose.ui.text.TextStyle,
    rubyTextStyle: androidx.compose.ui.text.TextStyle,
    subTextSizeSp: Int,
    config: LyricStyleConfig,
    blurTargetDp: Float,
    waveTranslationY: () -> Float,
    timeMsProvider: () -> Long,
    measurer: androidx.compose.ui.text.TextMeasurer,
    onClick: () -> Unit
) {
    val isRightAligned = line.alignment == LyricAlignment.RIGHT
    val viewAlign = if (isRightAligned) Alignment.End else Alignment.Start
    val origin = if (isRightAligned) TransformOrigin(1f, 0.5f) else TransformOrigin(0f, 0.5f)

    val scale by animateFloatAsState(
        targetValue = if (isCurrent) 1.0f else 0.95f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 175f),
        label = "lyric_line_scale"
    )
    val activeProgress = animateFloatAsState(
        targetValue = if (isCurrent) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 170f),
        label = "lyric_active_progress"
    )
    val rubyProgress by animateFloatAsState(
        targetValue = if (config.showFurigana && line.hasRuby) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 280f),
        label = "lyric_ruby_progress"
    )
    val blurDp by animateDpAsState(
        targetValue = blurTargetDp.dp,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "lyric_blur_dp"
    )

    val clampedFontSp = config.fontSizeSp.coerceIn(18f, 44f)
    val lineVerticalPadding = (clampedFontSp * 0.42f).coerceIn(10f, 20f).dp
    val translationTopPadding = (clampedFontSp * 0.16f).coerceIn(4f, 8f).dp
    val interludeVerticalPadding = (clampedFontSp * 0.30f).coerceIn(6f, 14f).dp

    if (line.isInterlude) {
        val durationMs = (nextLineStartMs - line.startMs).coerceAtLeast(1L)
        val showInterlude = isCurrent && durationMs > 1200L
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = if (isRightAligned) 56.dp else 28.dp,
                    end = if (isRightAligned) 28.dp else 56.dp,
                    top = if (showInterlude) interludeVerticalPadding else 0.dp,
                    bottom = if (showInterlude) interludeVerticalPadding else 0.dp
                )
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationY = waveTranslationY()
                    transformOrigin = origin
                }
                .animateContentSize()
                .clickable(
                    enabled = showInterlude,
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onClick
                ),
            horizontalAlignment = viewAlign
        ) {
            InterludeDots(
                visible = showInterlude,
                isPlaying = isPlaying,
                progressProvider = {
                    ((timeMsProvider() - line.startMs).coerceAtLeast(0L).toFloat() / durationMs.toFloat())
                        .coerceIn(0f, 1f)
                },
                alignEnd = isRightAligned
            )
        }
        return
    }

    val blurModifier = if (blurDp > 0.1.dp) {
        Modifier.blur(blurDp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
    } else {
        Modifier
    }

    val useDynamicSweep = line.isWordTimed || (config.smartWordByWord && isCurrent)

    // Left padding 28.dp matches PlayingBar cover edge exactly; vertical spacing scales with font size
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (isRightAligned) 56.dp else 28.dp,
                end = if (isRightAligned) 28.dp else 56.dp
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = waveTranslationY()
                transformOrigin = origin
            }
            .padding(vertical = lineVerticalPadding),
        horizontalAlignment = viewAlign
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(blurModifier)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onClick
                ),
            horizontalAlignment = viewAlign
        ) {
            RubyLineLayout(
                line = line,
                mainStyle = mainTextStyle,
                rubyStyle = rubyTextStyle,
                measurer = measurer,
                rubyProgress = rubyProgress,
                lineBalance = config.lineBalance,
                alignment = viewAlign,
                isCurrent = isCurrent,
                isWordSweepActive = true,
                smartWordByWord = config.smartWordByWord,
                nextLineStartMs = nextLineStartMs,
                activeProgressProvider = { activeProgress.value },
                timeMsProvider = timeMsProvider,
                modifier = Modifier
                    .padding(vertical = 2.dp)
                    .graphicsLayer {
                        alpha = if (!useDynamicSweep) {
                            0.40f + 0.60f * activeProgress.value
                        } else {
                            1f
                        }
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
            )

            AnimatedVisibility(visible = config.showTranslation && line.hasTranslation) {
                val trans = line.translation ?: return@AnimatedVisibility
                Text(
                    text = trans,
                    fontSize = subTextSizeSp.sp,
                    fontFamily = mainTextStyle.fontFamily,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    lineHeight = (subTextSizeSp * 1.30f).sp,
                    letterSpacing = 0.2.sp,
                    textAlign = if (isRightAligned) TextAlign.End else TextAlign.Start,
                    modifier = Modifier
                        .padding(top = translationTopPadding)
                        .graphicsLayer {
                            alpha = 0.36f + 0.36f * activeProgress.value
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        }
                )
            }
        }
    }
}
