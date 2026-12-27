package com.asahi.shiori.ui.lyrics

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.R
import com.asahi.shiori.lyrics.model.LyricLine
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.playback.findActiveLyricIndex
import com.asahi.shiori.ui.components.FlamingoHaptics
import com.asahi.shiori.ui.components.LocalHapticEnabled
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Right-to-left vertical CJK lyric strip (縦書き / Tategaki).
 * Item 0 sits on the far right; scrolling advances leftward through the song.
 */
@Composable
fun VerticalLyricView(
    lyrics: ParsedLyrics,
    activeLyricIndex: Int,
    positionProvider: () -> Long,
    lyricTimeOffsetMs: Int,
    isPlaying: Boolean,
    isVisible: Boolean,
    config: LyricStyleConfig,
    onSeekLine: (Long) -> Unit,
    modifier: Modifier = Modifier,
    positionMs: Long = 0L,
    scrubPreviewPositionMs: Long? = null,
    contentAlphaProvider: () -> Float = { 1f },
    onBackgroundTap: () -> Unit = {}
) {
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current

    if (lyrics.isEmpty) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxSize()
                .graphicsLayer { alpha = contentAlphaProvider() }
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onBackgroundTap
                )
        ) {
            Text(
                text = stringResource(id = R.string.tip_no_lyrics),
                fontSize = 18.sp,
                color = Color.White.copy(alpha = 0.85f)
            )
        }
        return
    }

    val initialListIndex = (activeLyricIndex.coerceAtLeast(0) + 1).coerceAtMost(lyrics.lines.size)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialListIndex)
    var viewportWidthPx by remember { mutableIntStateOf(0) }
    var autoScrollEnabled by remember { mutableStateOf(true) }
    var isUserScrolling by remember { mutableStateOf(false) }

    // Authentic RTL elastic lag wave state mirroring horizontal LyricView
    var lastFocusIndex by remember { mutableIntStateOf(activeLyricIndex) }
    var waveEpoch by remember { mutableIntStateOf(0) }
    var waveDirection by remember { mutableIntStateOf(1) }
    var waveMagnitudePx by remember { mutableFloatStateOf(0f) }

    val measurer = rememberTextMeasurer(cacheSize = 256)
    val supportBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val isScrubbing = scrubPreviewPositionMs != null
    val previewOffsetMs = scrubPreviewPositionMs?.let { (it + lyricTimeOffsetMs).coerceAtLeast(0L) }
    val previewLyricIndex = remember(previewOffsetMs, lyrics) {
        previewOffsetMs?.let { findActiveLyricIndex(lyrics.lines, it) }
    }

    val frameTimeMs = remember {
        mutableLongStateOf(previewOffsetMs ?: (positionProvider() + lyricTimeOffsetMs).coerceAtLeast(0L))
    }
    LaunchedEffect(activeLyricIndex, lyrics, isVisible, lyricTimeOffsetMs, positionMs, scrubPreviewPositionMs) {
        frameTimeMs.longValue = previewOffsetMs ?: (positionProvider() + lyricTimeOffsetMs).coerceAtLeast(0L)
    }
    LaunchedEffect(isVisible, isPlaying, lyricTimeOffsetMs, isScrubbing) {
        while (isVisible && isPlaying && !isScrubbing) {
            withFrameNanos {
                frameTimeMs.longValue = (positionProvider() + lyricTimeOffsetMs).coerceAtLeast(0L)
            }
        }
    }

    LaunchedEffect(isScrubbing) {
        if (isScrubbing) {
            autoScrollEnabled = true
            isUserScrolling = false
        }
    }

    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()
    val isScrolling = listState.isScrollInProgress
    LaunchedEffect(isUserDragging, isScrolling, isScrubbing) {
        if (isScrubbing) return@LaunchedEffect
        if (isUserDragging) {
            isUserScrolling = true
            autoScrollEnabled = false
        } else if (isScrolling && isUserScrolling) {
            // Wait for momentum fling
        } else if (!autoScrollEnabled || isUserScrolling) {
            delay(1800L)
            isUserScrolling = false
            autoScrollEnabled = true
        }
    }

    val rawActiveIndex = previewLyricIndex ?: activeLyricIndex
    val focusIndex = if (rawActiveIndex < 0 && lyrics.lines.firstOrNull()?.isInterlude == true) {
        0
    } else {
        rawActiveIndex
    }
    val scrollTargetIndex = if (isScrubbing) focusIndex.coerceAtLeast(0) else focusIndex

    // Scroll active column to ~22% from the RIGHT edge (reverseLayout = true)
    suspend fun scrollToActiveColumn(target: Int, animated: Boolean, fastScrub: Boolean = false) {
        if (target < 0 || viewportWidthPx <= 0) return
        val itemIndex = target + 1 // +1 for right spacer
        val targetOffset = (viewportWidthPx * 0.22f).toInt()
        val visibleInfo = listState.layoutInfo.visibleItemsInfo.find { it.index == itemIndex }
        if (!animated) {
            listState.scrollToItem(index = itemIndex, scrollOffset = -targetOffset)
        } else if (visibleInfo != null) {
            // In reverseLayout=true, LazyListInfo.offset is still distance from start (right edge)
            listState.animateScrollBy(
                value = visibleInfo.offset - targetOffset.toFloat(),
                animationSpec = if (fastScrub) {
                    spring(dampingRatio = 0.90f, stiffness = 360f)
                } else {
                    spring(dampingRatio = 0.84f, stiffness = 165f)
                }
            )
        } else {
            listState.animateScrollToItem(index = itemIndex, scrollOffset = -targetOffset)
        }
    }

    LaunchedEffect(lyrics, viewportWidthPx) {
        if (viewportWidthPx <= 0) return@LaunchedEffect
        val target = focusIndex.coerceAtLeast(0)
        lastFocusIndex = target
        autoScrollEnabled = true
        isUserScrolling = false
        runCatching { scrollToActiveColumn(target, animated = false) }
    }

    LaunchedEffect(focusIndex, autoScrollEnabled, isUserScrolling, isScrubbing, viewportWidthPx) {
        if (viewportWidthPx <= 0 || focusIndex < 0) return@LaunchedEffect
        val delta = focusIndex - lastFocusIndex
        if (!isScrubbing && autoScrollEnabled && !isUserScrolling && lastFocusIndex >= 0 && abs(delta) in 1..6) {
            waveDirection = if (delta > 0) 1 else -1
            waveMagnitudePx = (viewportWidthPx * 0.14f).coerceIn(48f, 150f)
            waveEpoch++
        }
        lastFocusIndex = focusIndex
    }

    LaunchedEffect(scrollTargetIndex, autoScrollEnabled, viewportWidthPx, config.showTranslation, config.showFurigana, isScrubbing) {
        if (autoScrollEnabled && viewportWidthPx > 0 && scrollTargetIndex >= 0) {
            runCatching { scrollToActiveColumn(scrollTargetIndex, animated = true, fastScrub = isScrubbing) }
        }
    }

    val activeVisible by remember(listState, scrollTargetIndex, autoScrollEnabled) {
        derivedStateOf {
            scrollTargetIndex >= 0 &&
                autoScrollEnabled &&
                listState.layoutInfo.visibleItemsInfo.any { it.index == scrollTargetIndex + 1 }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged {
                if (it.width > 0 && it.width != viewportWidthPx) {
                    viewportWidthPx = it.width
                }
            }
    ) {
        val maxColHeight = (maxHeight - 28.dp).coerceAtLeast(180.dp)
        val effectiveFontSizeSp = if (maxHeight >= 520.dp) {
            config.fontSizeSp.coerceIn(20f, 34f)
        } else {
            (config.fontSizeSp * 0.78f).coerceIn(19f, 26f)
        }
        val mainStyle = remember(effectiveFontSizeSp, config.weight) {
            TextStyle(
                fontSize = effectiveFontSizeSp.sp,
                lineHeight = (effectiveFontSizeSp * 1.05f).sp,
                fontFamily = FontFamily.Default,
                fontWeight = config.weight.toFontWeight(),
                color = Color.White
            )
        }
        val rubyStyle = remember(mainStyle) {
            mainStyle.copy(
                fontSize = (mainStyle.fontSize.value * 0.36f).sp,
                lineHeight = (mainStyle.fontSize.value * 0.40f).sp,
                letterSpacing = 0.sp
            )
        }
        val translationStyle = remember(mainStyle) {
            mainStyle.copy(
                fontSize = (mainStyle.fontSize.value * 0.56f).coerceIn(12f, 18.5f).sp,
                lineHeight = (mainStyle.fontSize.value * 0.62f).coerceIn(13f, 20f).sp,
                fontWeight = mainStyle.fontWeight
            )
        }

        LazyRow(
            state = listState,
            reverseLayout = true,
            contentPadding = PaddingValues(vertical = 14.dp, horizontal = 8.dp),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = contentAlphaProvider()
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Transparent,
                            0.038f to Color.Black,
                            0.94f to Color.Black,
                            1f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onBackgroundTap
                )
        ) {
            item(key = "__vlyric_right_spacer__") {
                Spacer(modifier = Modifier.width(36.dp))
            }

            itemsIndexed(
                items = lyrics.lines,
                key = { index, line -> "v_${index}_${line.startMs}_${line.plainText.hashCode()}" }
            ) { index, line ->
                val isCurrent = index == focusIndex
                val nextStartMs = lyrics.lines.getOrNull(index + 1)?.startMs
                    ?: line.endMs.coerceAtLeast(line.startMs)
                val blurDp = if (!activeVisible || isCurrent || !config.blurEnabled || !supportBlur || focusIndex < 0) {
                    0f
                } else {
                    val dist = abs(index - focusIndex)
                    if (dist <= 1) 1.4f else (1.4f + (dist - 1) * 1.4f).coerceAtMost(5.5f)
                }

                // Authentic RTL elastic lag wave cascade for trailing columns
                val waveOffsetX = remember(line) { Animatable(0f) }
                LaunchedEffect(waveEpoch, isUserScrolling, isScrubbing) {
                    if (isUserScrolling || isScrubbing) {
                        if (waveOffsetX.value != 0f) {
                            waveOffsetX.animateTo(0f, spring(dampingRatio = 0.92f, stiffness = 360f))
                        }
                        return@LaunchedEffect
                    }
                    if (waveEpoch == 0) return@LaunchedEffect
                    val dir = waveDirection
                    val rank = if (dir > 0) index - focusIndex else focusIndex - index
                    if (rank in 1..7 && activeVisible) {
                        val lagFactor = (0.18f + rank * 0.055f).coerceAtMost(0.52f)
                        val initialLag = -waveMagnitudePx * lagFactor * dir
                        waveOffsetX.snapTo(initialLag)
                        delay((rank * 26L).coerceAtMost(160L))
                        waveOffsetX.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.82f, stiffness = 145f)
                        )
                    } else if (waveOffsetX.value != 0f) {
                        waveOffsetX.animateTo(0f, spring(dampingRatio = 0.90f, stiffness = 210f))
                    }
                }

                VerticalLyricColumnItem(
                    line = line,
                    isCurrent = isCurrent,
                    isPlaying = isPlaying,
                    nextLineStartMs = nextStartMs,
                    mainStyle = mainStyle,
                    rubyStyle = rubyStyle,
                    translationStyle = translationStyle,
                    maxColumnHeight = maxColHeight,
                    config = config,
                    blurTargetDp = blurDp,
                    waveTranslationX = { waveOffsetX.value },
                    timeMsProvider = { frameTimeMs.longValue },
                    measurer = measurer,
                    onClick = {
                        FlamingoHaptics.click(view, hapticEnabled)
                        autoScrollEnabled = true
                        isUserScrolling = false
                        onSeekLine((line.startMs - lyricTimeOffsetMs).coerceAtLeast(0L))
                    }
                )
            }

            item(key = "__vlyric_left_spacer__") {
                Spacer(modifier = Modifier.width(320.dp))
            }
        }
    }
}

@Composable
private fun VerticalLyricColumnItem(
    line: LyricLine,
    isCurrent: Boolean,
    isPlaying: Boolean,
    nextLineStartMs: Long,
    mainStyle: TextStyle,
    rubyStyle: TextStyle,
    translationStyle: TextStyle,
    maxColumnHeight: androidx.compose.ui.unit.Dp,
    config: LyricStyleConfig,
    blurTargetDp: Float,
    waveTranslationX: () -> Float,
    timeMsProvider: () -> Long,
    measurer: androidx.compose.ui.text.TextMeasurer,
    onClick: () -> Unit
) {
    val scale by animateFloatAsState(
        targetValue = if (isCurrent) 1.0f else 0.93f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 165f),
        label = "vlyric_scale"
    )
    val focusLiftDp by animateDpAsState(
        targetValue = if (isCurrent) 0.dp else 5.dp,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 180f),
        label = "vlyric_lift"
    )
    val activeProgress = animateFloatAsState(
        targetValue = if (isCurrent) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 170f),
        label = "vlyric_active"
    )
    val rubyProgress by animateFloatAsState(
        targetValue = if (config.showFurigana && line.hasRuby) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 280f),
        label = "vlyric_ruby"
    )
    val translationProgress by animateFloatAsState(
        targetValue = if (config.showTranslation && !line.translation.isNullOrBlank()) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 260f),
        label = "vlyric_trans"
    )
    val blurDp by animateDpAsState(
        targetValue = blurTargetDp.dp,
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "vlyric_blur_dp"
    )

    Box(
        modifier = Modifier
            .fillMaxHeight()
            .padding(horizontal = 14.dp)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onClick
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = waveTranslationX()
                translationY = focusLiftDp.toPx()
                transformOrigin = TransformOrigin(0.5f, 0.0f)
            }
            .then(
                if (blurDp > 0.1.dp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Modifier.blur(blurDp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.TopCenter
    ) {
        if (line.isInterlude) {
            VerticalInterludeDots(
                visible = isCurrent,
                isPlaying = isPlaying,
                progressProvider = {
                    val dur = (nextLineStartMs - line.startMs).coerceAtLeast(1L)
                    ((timeMsProvider() - line.startMs).toFloat() / dur).coerceIn(0f, 1f)
                }
            )
        } else {
            VerticalRubyColumn(
                line = line,
                mainStyle = mainStyle,
                rubyStyle = rubyStyle,
                translationStyle = translationStyle,
                measurer = measurer,
                rubyProgress = rubyProgress,
                translationProgress = translationProgress,
                maxColumnHeight = maxColumnHeight,
                isCurrent = isCurrent,
                isWordSweepActive = isCurrent && (line.isWordTimed || config.smartWordByWord),
                smartWordByWord = config.smartWordByWord,
                nextLineStartMs = nextLineStartMs,
                activeProgressProvider = { activeProgress.value },
                timeMsProvider = timeMsProvider
            )
        }
    }
}

@Composable
private fun VerticalInterludeDots(
    visible: Boolean,
    isPlaying: Boolean,
    progressProvider: () -> Float
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(420, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(280, easing = FastOutSlowInEasing))
    ) {
        val breathe = if (isPlaying) {
            val inf = rememberInfiniteTransition(label = "v_interlude_breathe")
            val s by inf.animateFloat(
                initialValue = 0.94f,
                targetValue = 1.08f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1600, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "v_interlude_scale"
            )
            s
        } else {
            1f
        }

        Box(
            modifier = Modifier
                .padding(top = 12.dp)
                .graphicsLayer {
                    scaleX = breathe
                    scaleY = breathe
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(width = 12.dp, height = 54.dp)) {
                val p = progressProvider().coerceIn(0f, 1f)
                val radius = 5.2.dp.toPx()
                val gap = 9.dp.toPx()
                val cx = size.width * 0.5f
                for (i in 0 until 3) {
                    val start = i / 3f
                    val local = ((p - start) * 3f).coerceIn(0f, 1f)
                    val dotAlpha = 0.28f + 0.67f * local
                    val cy = radius + i * (radius * 2f + gap)
                    drawCircle(
                        color = Color.White.copy(alpha = dotAlpha),
                        radius = radius,
                        center = Offset(cx, cy)
                    )
                }
            }
        }
    }
}
