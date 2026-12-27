package com.asahi.shiori.ui.nowplaying

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.AudioQuality
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.ui.components.FlamingoHaptics
import com.asahi.shiori.ui.components.LocalHapticEnabled
import com.asahi.shiori.ui.components.MusicQualityIndicator
import com.asahi.shiori.ui.components.effects.cutoutEffect
import com.asahi.shiori.ui.components.effects.overlayEffect
import kotlin.math.abs

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NowPlayingControls(
    currentPage: NowPlayingPage,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    lyrics: ParsedLyrics,
    audioQuality: AudioQuality,
    settings: AppSettings,
    volumeFraction: Float,
    activeOutputDevice: String?,
    onSeek: (Long) -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleTranslation: () -> Unit,
    onToggleFurigana: () -> Unit,
    onSetVocalActive: (Boolean) -> Unit,
    onVocalStrengthLive: (Float) -> Unit,
    onCommitVocalStrength: (Float) -> Unit,
    onVocalExpandedChange: (Boolean) -> Unit = {},
    onVolumeChange: (Float) -> Unit,
    onOpenOutputSwitcher: () -> Unit,
    onToggleLyricPage: () -> Unit,
    onToggleQueuePage: () -> Unit,
    onUserInteract: () -> Unit,
    onDragStateChange: (Boolean) -> Unit,
    coverMorphState: OrientationCoverMorphState? = null,
    progressAnchorActive: Boolean = true,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current

    val safeDuration = durationMs.coerceAtLeast(1L)
    val externalProgress = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    var isSeeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(externalProgress) }
    val displayFraction = if (isSeeking) seekFraction else externalProgress
    val displayPositionMs = if (isSeeking) (seekFraction * safeDuration).toLong() else positionMs

    var isDraggingVolume by remember { mutableStateOf(false) }
    var draftVolume by remember { mutableFloatStateOf(volumeFraction) }
    val smoothExternalVolume by animateFloatAsState(
        targetValue = volumeFraction,
        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
        label = "volume_external_smooth"
    )
    val displayedVolume = if (isDraggingVolume) draftVolume else smoothExternalVolume

    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(bottom = 16.dp)
    ) {
        // Fixed 40.dp Lyric floating action row (keeps controls height locked)
        if (currentPage == NowPlayingPage.LYRIC) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .padding(horizontal = 28.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: Translation button (ONLY when lyrics.hasTranslation)
                if (lyrics.hasTranslation) {
                    TranslationFuriganaButton(
                        isTranslateOn = settings.nowPlayingTranslation,
                        hasRuby = lyrics.hasRuby,
                        isFuriganaOn = settings.lyricFuriganaEnabled,
                        onToggleTranslation = {
                            onToggleTranslation()
                            onUserInteract()
                        },
                        onToggleFurigana = {
                            onToggleFurigana()
                            onUserInteract()
                        }
                    )
                } else {
                    Spacer(modifier = Modifier.size(40.dp))
                }

                // Right: In-window upward-anchored Vocal Separation capsule
                if (settings.vocalSeparationEnabled) {
                    val externalVocalGain = (1f - settings.vocalSeparationStrength).coerceIn(0f, 1f)

                    VocalMicCapsule(
                        isActive = settings.vocalSeparationActive,
                        externalVocalGain = externalVocalGain,
                        onSetActive = { active ->
                            FlamingoHaptics.click(view, hapticEnabled)
                            onSetVocalActive(active)
                            if (!active) onDragStateChange(false)
                            onUserInteract()
                        },
                        onExpandedChange = onVocalExpandedChange,
                        onDragStateChange = { dragging ->
                            onDragStateChange(dragging)
                            onUserInteract()
                        },
                        onVocalGainLive = { nextGain ->
                            onVocalStrengthLive(1f - nextGain)
                            onUserInteract()
                        },
                        onVocalGainCommit = { finalGain ->
                            onCommitVocalStrength(1f - finalGain)
                            onUserInteract()
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        // Progress bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp)
        ) {
            SleekTrackSlider(
                fraction = displayFraction,
                trackHeight = 6.5.dp,
                onDragStart = {
                    isSeeking = true
                    onDragStateChange(true)
                    onUserInteract()
                },
                onFractionChange = { next ->
                    seekFraction = next
                    onUserInteract()
                },
                onDragEnd = {
                    val targetMs = (seekFraction * safeDuration).toLong()
                    isSeeking = false
                    onDragStateChange(false)
                    FlamingoHaptics.tick(view, hapticEnabled)
                    onSeek(targetMs)
                    onUserInteract()
                },
                onDragCancel = {
                    isSeeking = false
                    onDragStateChange(false)
                },
                trackModifier = Modifier.orientationProgressAnchor(
                    morphState = coverMorphState,
                    isVertical = false,
                    trackAlpha = 0.24f,
                    fillAlpha = 0.92f,
                    isActive = progressAnchorActive
                )
            )
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
            ) {
                Text(
                    text = formatTime((displayPositionMs / 1000L).coerceAtLeast(0L)),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.3.sp,
                    color = Color.White.copy(alpha = 0.62f),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .overlayEffect()
                )
                MusicQualityIndicator(
                    quality = audioQuality,
                    modifier = Modifier.align(Alignment.Center)
                )
                val remainSec = ((safeDuration - displayPositionMs).coerceAtLeast(0L) / 1000L)
                Text(
                    text = "-${formatTime(remainSec)}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.3.sp,
                    color = Color.White.copy(alpha = 0.62f),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .overlayEffect()
                )
            }
        }

        // Transport controls centered in remaining space (matches OLD_BLUE with or without Volume Bar)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TransportIconButton(
                    iconRes = R.drawable.ic_nowplaying_rewind,
                    iconSize = 41.dp,
                    buttonSize = 61.dp,
                    contentDescription = stringResource(id = R.string.action_previous),
                    onClick = {
                        FlamingoHaptics.click(view, hapticEnabled)
                        onPrevious()
                        onUserInteract()
                    }
                )
                Spacer(modifier = Modifier.width(43.dp))
                Box(
                    modifier = Modifier
                        .size(58.5.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = false)
                        ) {
                            FlamingoHaptics.click(view, hapticEnabled)
                            onTogglePlayPause()
                            onUserInteract()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = isPlaying,
                        transitionSpec = {
                            (scaleIn(initialScale = 0.3f) + fadeIn()) togetherWith
                                (scaleOut(targetScale = 0.3f) + fadeOut())
                        },
                        label = "transport_play_pause"
                    ) { playing ->
                        Icon(
                            painter = painterResource(
                                id = if (playing) R.drawable.ic_nowplaying_pause else R.drawable.ic_nowplaying_play
                            ),
                            contentDescription = stringResource(
                                id = if (playing) R.string.action_pause else R.string.action_play
                            ),
                            tint = Color.White,
                            modifier = Modifier.size(if (playing) 39.dp else 41.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(43.dp))
                TransportIconButton(
                    iconRes = R.drawable.ic_nowplaying_fforward,
                    iconSize = 41.dp,
                    buttonSize = 61.dp,
                    contentDescription = stringResource(id = R.string.action_next),
                    onClick = {
                        FlamingoHaptics.click(view, hapticEnabled)
                        onNext()
                        onUserInteract()
                    }
                )
            }
        }

        // Volume bar (hidden on Lyric page, translucent overlay blend matching dd8325e)
        if (settings.nowPlayingShowVolumeBar && currentPage != NowPlayingPage.LYRIC) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 26.dp)
                    .padding(top = 4.dp, bottom = 10.dp)
                    .overlayEffect()
                    .alpha(0.45f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            FlamingoHaptics.click(view, hapticEnabled)
                            onVolumeChange(0f)
                            onUserInteract()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_nowplaying_volume),
                        contentDescription = "Min Volume",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                SleekTrackSlider(
                    fraction = displayedVolume,
                    trackHeight = 7.dp,
                    onDragStart = {
                        isDraggingVolume = true
                        draftVolume = volumeFraction
                        onDragStateChange(true)
                        onUserInteract()
                    },
                    onFractionChange = { next ->
                        draftVolume = next
                        onVolumeChange(next)
                        onUserInteract()
                    },
                    onDragEnd = {
                        isDraggingVolume = false
                        onDragStateChange(false)
                        FlamingoHaptics.tick(view, hapticEnabled)
                        onUserInteract()
                    },
                    onDragCancel = {
                        isDraggingVolume = false
                        onDragStateChange(false)
                    },
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            FlamingoHaptics.click(view, hapticEnabled)
                            onVolumeChange(1f)
                            onUserInteract()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_nowplaying_volume_full),
                        contentDescription = "Max Volume",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Bottom 3-button mode bar (ic_nowplaying_*on drawables already include their cutout rounded square)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 25.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.Top
        ) {
            BottomModeButton(
                active = currentPage == NowPlayingPage.LYRIC,
                activeIconRes = R.drawable.ic_nowplaying_lyricson,
                inactiveIconRes = R.drawable.ic_nowplaying_lyrics,
                contentDescription = "Lyrics",
                modifier = Modifier.weight(1f),
                onClick = {
                    FlamingoHaptics.click(view, hapticEnabled)
                    onToggleLyricPage()
                    onUserInteract()
                }
            )

            Spacer(modifier = Modifier.weight(0.1f))

            val hasExternalDevice = !activeOutputDevice.isNullOrBlank()
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        indication = ripple(bounded = false, radius = 28.dp),
                        interactionSource = remember { MutableInteractionSource() }
                    ) {
                        FlamingoHaptics.click(view, hapticEnabled)
                        onOpenOutputSwitcher()
                    }
            ) {
                Box(
                    modifier = Modifier.height(38.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = hasExternalDevice,
                        transitionSpec = {
                            (scaleIn(initialScale = 0.3f) + fadeIn()) togetherWith
                                (scaleOut(targetScale = 0.3f) + fadeOut())
                        },
                        label = "audio_output_icon"
                    ) { isExternal ->
                        Icon(
                            painter = painterResource(
                                id = if (isExternal) R.drawable.ic_earphone else R.drawable.ic_nowplaying_airplay
                            ),
                            contentDescription = "Audio Output",
                            tint = Color.White.copy(alpha = if (isExternal) 0.94f else 0.72f),
                            modifier = Modifier.size(if (isExternal) 27.dp else 21.5.dp)
                        )
                    }
                }
                AnimatedVisibility(
                    visible = hasExternalDevice,
                    enter = scaleIn(initialScale = 0.3f) + fadeIn(),
                    exit = scaleOut(targetScale = 0.3f) + fadeOut()
                ) {
                    Text(
                        text = activeOutputDevice.orEmpty(),
                        fontSize = 11.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.1f))

            BottomModeButton(
                active = currentPage == NowPlayingPage.QUEUE,
                activeIconRes = R.drawable.ic_nowplaying_queueon,
                inactiveIconRes = R.drawable.ic_nowplaying_queue,
                contentDescription = "Queue",
                modifier = Modifier.weight(1f),
                onClick = {
                    FlamingoHaptics.click(view, hapticEnabled)
                    onToggleQueuePage()
                    onUserInteract()
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TranslationFuriganaButton(
    isTranslateOn: Boolean,
    hasRuby: Boolean,
    isFuriganaOn: Boolean,
    onToggleTranslation: () -> Unit,
    onToggleFurigana: () -> Unit,
    buttonSize: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current
    val showKanaState = hasRuby && isFuriganaOn
    val translateBgAlpha by animateFloatAsState(
        targetValue = if (isTranslateOn) 0.90f else 0.16f,
        animationSpec = tween(180),
        label = "translate_btn_bg_alpha"
    )
    val iconSize = (buttonSize.value * 0.525f).dp
    val cornerSize = (buttonSize.value * 0.30f).dp

    Box(
        modifier = modifier
            .size(buttonSize)
            .combinedClickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = {
                    FlamingoHaptics.click(view, hapticEnabled)
                    onToggleTranslation()
                },
                onLongClick = if (hasRuby) {
                    {
                        FlamingoHaptics.longClick(view, hapticEnabled)
                        onToggleFurigana()
                    }
                } else null
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .clip(RoundedCornerShape(cornerSize))
                .background(Color.White.copy(alpha = translateBgAlpha)),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = showKanaState,
                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(150)) },
                label = "translate_furigana_glyph"
            ) { showKana ->
                val useCutout = translateBgAlpha > 0.5f
                if (showKana) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_nowplaying_translate_furi),
                        contentDescription = stringResource(id = R.string.nowplaying_furigana_desc),
                        tint = if (useCutout) Color.White else Color.White.copy(alpha = 0.92f),
                        modifier = Modifier
                            .size(iconSize)
                            .cutoutEffect(enabled = useCutout)
                    )
                } else {
                    Icon(
                        imageVector = ShioriIcons.Translate,
                        contentDescription = "Translation",
                        tint = if (useCutout) Color.White else Color.White.copy(alpha = 0.92f),
                        modifier = Modifier
                            .size(iconSize)
                            .cutoutEffect(enabled = useCutout)
                    )
                }
            }
        }
    }
}

@Composable
internal fun TransportIconButton(
    iconRes: Int,
    iconSize: Dp,
    buttonSize: Dp,
    contentDescription: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(buttonSize)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
internal fun BottomModeButton(
    active: Boolean,
    activeIconRes: Int,
    inactiveIconRes: Int,
    contentDescription: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = 24.dp),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = active,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(180)) },
            label = "bottom_mode_icon"
        ) { isActive ->
            Icon(
                painter = painterResource(id = if (isActive) activeIconRes else inactiveIconRes),
                contentDescription = contentDescription,
                tint = Color.White.copy(alpha = if (isActive) 0.94f else 0.65f),
                modifier = Modifier
                    .size(28.dp)
                    .then(if (!isActive) Modifier.overlayEffect() else Modifier)
            )
        }
    }
}

@Composable
internal fun SleekTrackSlider(
    fraction: Float,
    trackHeight: Dp,
    onDragStart: () -> Unit,
    onFractionChange: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    modifier: Modifier = Modifier,
    trackModifier: Modifier = Modifier
) {
    val clamped = fraction.coerceIn(0f, 1f)
    var isDragging by remember { mutableStateOf(false) }
    val activeHeight by animateDpAsState(
        targetValue = if (isDragging) trackHeight + 3.dp else trackHeight,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
        label = "sleek_track_h"
    )

    val curOnDragStart by rememberUpdatedState(onDragStart)
    val curOnFractionChange by rememberUpdatedState(onFractionChange)
    val curOnDragEnd by rememberUpdatedState(onDragEnd)
    val curOnDragCancel by rememberUpdatedState(onDragCancel)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(22.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    isDragging = true
                    var completed = false
                    curOnDragStart()
                    fun compute(x: Float): Float =
                        (x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                    curOnFractionChange(compute(down.position.x))
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (change.changedToUpIgnoreConsumed()) {
                                change.consume()
                                completed = true
                                break
                            }
                            change.consume()
                            curOnFractionChange(compute(change.position.x))
                        }
                    } finally {
                        isDragging = false
                        if (completed) {
                            curOnDragEnd()
                        } else {
                            curOnDragCancel()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val pillPath = remember { Path() }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(activeHeight)
                .then(trackModifier)
        ) {
            val radius = CornerRadius(size.height * 0.5f, size.height * 0.5f)
            pillPath.reset()
            pillPath.addRoundRect(RoundRect(0f, 0f, size.width, size.height, radius))
            clipPath(pillPath) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.24f),
                    cornerRadius = radius
                )
                val fillW = size.width * clamped
                if (fillW > 0f) {
                    drawRect(
                        color = Color.White.copy(alpha = 0.92f),
                        topLeft = Offset.Zero,
                        size = Size(fillW, size.height)
                    )
                }
            }
        }
    }
}

@Composable
private fun VocalMicIcon(tint: Color) {
    Box(
        modifier = Modifier.size(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = ShioriIcons.Mic,
            contentDescription = stringResource(id = R.string.nowplaying_vocal_separation_desc),
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
        Icon(
            imageVector = ShioriIcons.AutoAwesome,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(10.dp)
                .align(Alignment.TopEnd)
        )
    }
}

@Composable
internal fun VocalMicCapsule(
    isActive: Boolean,
    externalVocalGain: Float,
    onSetActive: (Boolean) -> Unit,
    onExpandedChange: (Boolean) -> Unit = {},
    onDragStateChange: (Boolean) -> Unit,
    onVocalGainLive: (Float) -> Unit,
    onVocalGainCommit: (Float) -> Unit
) {
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current
    val density = LocalDensity.current

    var isExpanded by remember { mutableStateOf(false) }
    var isAdjustingGain by remember { mutableStateOf(false) }
    var draftVocalGain by remember { mutableFloatStateOf(externalVocalGain) }
    var hitBoundary by remember { mutableStateOf(false) }
    var retractTick by remember { mutableIntStateOf(0) }
    var retractDelayMs by remember { mutableStateOf(2200L) }

    LaunchedEffect(isActive) {
        if (!isActive) isExpanded = false
    }
    LaunchedEffect(isExpanded) {
        onExpandedChange(isExpanded)
    }
    DisposableEffect(Unit) {
        onDispose { onExpandedChange(false) }
    }
    LaunchedEffect(isExpanded, isAdjustingGain, retractTick) {
        if (isExpanded && !isAdjustingGain) {
            delay(retractDelayMs)
            isExpanded = false
        }
    }

    val targetGain = (if (isAdjustingGain) draftVocalGain else externalVocalGain).coerceIn(0f, 1f)
    val animatedGain by animateFloatAsState(
        targetValue = targetGain,
        animationSpec = tween(durationMillis = 55, easing = FastOutSlowInEasing),
        label = "vocal_gain_fill"
    )
    val expandedHeightDp = 112.dp
    val capsuleHeight by animateDpAsState(
        targetValue = if (isExpanded) expandedHeightDp else 40.dp,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f),
        label = "vocal_capsule_height"
    )

    val collapsedPx = with(density) { 40.dp.toPx() }
    val expandedPx = with(density) { expandedHeightDp.toPx() }
    val dragSlopPx = with(density) { 6.dp.toPx() }
    val slotPx = with(density) { 40.dp.roundToPx() }
    val openProgress = ((with(density) { capsuleHeight.toPx() } - collapsedPx) / (expandedPx - collapsedPx))
        .coerceIn(0f, 1f)

    val curIsActive by rememberUpdatedState(isActive)
    val curIsExpanded by rememberUpdatedState(isExpanded)
    val curOnSetActive by rememberUpdatedState(onSetActive)
    val curOnDragStateChange by rememberUpdatedState(onDragStateChange)
    val curOnLive by rememberUpdatedState(onVocalGainLive)
    val curOnCommit by rememberUpdatedState(onVocalGainCommit)

    val iconCovered = if (openProgress > 0.5f) animatedGain > 0.18f else isActive

    Box(
        modifier = Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(
                    constraints.copy(minHeight = 0, maxHeight = Int.MAX_VALUE)
                )
                layout(slotPx, slotPx) {
                    placeable.place(0, slotPx - placeable.height)
                }
            }
            .width(40.dp)
            .height(capsuleHeight)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = if (openProgress > 0.05f) 0.22f else 0.16f))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()

                    val wasExpanded = curIsExpanded
                    val downInBottomIcon = down.position.y >= (size.height - collapsedPx)
                    var adjusting = wasExpanded && !downInBottomIcon
                    var latestGain = draftVocalGain
                    var completed = false

                    fun updateFromY(y: Float) {
                        val trackH = maxOf(size.height.toFloat(), expandedPx)
                        val adjustedY = y + (trackH - size.height.toFloat())
                        val fraction = (1f - (adjustedY / trackH)).coerceIn(0f, 1f)
                        val atEdge = fraction <= 0.01f || fraction >= 0.99f
                        if (atEdge && !hitBoundary) {
                            hitBoundary = true
                            FlamingoHaptics.tick(view, hapticEnabled)
                        } else if (!atEdge && hitBoundary) {
                            hitBoundary = false
                        }
                        latestGain = fraction
                        draftVocalGain = fraction
                        curOnLive(fraction)
                    }

                    if (adjusting) {
                        isAdjustingGain = true
                        curOnDragStateChange(true)
                        updateFromY(down.position.y)
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (change.changedToUpIgnoreConsumed()) {
                                change.consume()
                                completed = true
                                if (!adjusting) {
                                    if (!wasExpanded) {
                                        if (!curIsActive) {
                                            curOnSetActive(true)
                                            isExpanded = true
                                            retractDelayMs = 2200L
                                            retractTick++
                                        } else {
                                            curOnSetActive(false)
                                        }
                                    } else if (downInBottomIcon) {
                                        curOnSetActive(false)
                                        isExpanded = false
                                    }
                                }
                                break
                            }
                            change.consume()
                            if (!adjusting && abs(change.position.y - down.position.y) > dragSlopPx) {
                                if (!curIsActive) curOnSetActive(true)
                                isExpanded = true
                                adjusting = true
                                isAdjustingGain = true
                                curOnDragStateChange(true)
                            }
                            if (adjusting) {
                                updateFromY(change.position.y)
                            }
                        }
                    } finally {
                        if (adjusting) {
                            isAdjustingGain = false
                            curOnDragStateChange(false)
                            if (completed) {
                                curOnCommit(latestGain)
                                retractDelayMs = 650L
                                retractTick++
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (isActive && openProgress < 0.99f) {
                drawRect(
                    color = Color.White.copy(alpha = 0.90f * (1f - openProgress)),
                    topLeft = Offset.Zero,
                    size = size
                )
            }
            if (openProgress > 0.01f) {
                val totalFillH = size.height * animatedGain
                if (totalFillH > 0f) {
                    drawRect(
                        color = Color.White.copy(alpha = 0.92f * openProgress),
                        topLeft = Offset(0f, size.height - totalFillH),
                        size = Size(size.width, totalFillH)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .size(40.dp)
                .cutoutEffect(enabled = iconCovered),
            contentAlignment = Alignment.Center
        ) {
            VocalMicIcon(tint = if (iconCovered) Color.White else Color.White.copy(alpha = 0.92f))
        }
    }
}

fun formatTime(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val minutes = safe / 60L
    val secs = safe % 60L
    return "$minutes:${if (secs < 10) "0$secs" else "$secs"}"
}
