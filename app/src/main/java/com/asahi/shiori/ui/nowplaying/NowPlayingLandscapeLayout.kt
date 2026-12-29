package com.asahi.shiori.ui.nowplaying

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.AudioQuality
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.ui.components.CoverQuality
import com.asahi.shiori.ui.components.FlamingoCoverImage
import com.asahi.shiori.ui.components.FlamingoHaptics
import com.asahi.shiori.ui.components.LocalHapticEnabled
import com.asahi.shiori.ui.components.MusicQualityIndicator
import com.asahi.shiori.ui.components.TranslationFuriganaButton
import com.asahi.shiori.ui.components.effects.ShadowType
import com.asahi.shiori.ui.components.effects.overlayEffect
import com.asahi.shiori.ui.lyrics.LyricStyleConfig
import com.asahi.shiori.ui.lyrics.LyricView

/**
 * Standard 2-pane NowPlaying layout for tablets and wide landscape windows.
 * Left pane: Cover + Metadata + Star/More + Progress + Transport + Volume + Mode buttons.
 * Right pane: Persistent horizontal LyricView (or Queue when selected).
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun NowPlayingLandscapeLayout(
    track: Track,
    currentPage: NowPlayingPage,
    isPlaying: Boolean,
    isVisible: Boolean,
    isFavorite: Boolean,
    positionMs: Long,
    durationMs: Long,
    positionProvider: () -> Long,
    activeLyricIndex: Int,
    lyrics: ParsedLyrics,
    lyricStyleConfig: LyricStyleConfig,
    audioQuality: AudioQuality,
    settings: AppSettings,
    queue: List<Track>,
    playOrderIndices: List<Int>,
    currentIndex: Int,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    volumeFraction: Float,
    activeOutputDevice: String?,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMoreClick: () -> Unit,
    onSeek: (Long) -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleTranslation: () -> Unit,
    onToggleFurigana: () -> Unit,
    onSetVocalActive: (Boolean) -> Unit,
    onVocalStrengthLive: (Float) -> Unit,
    onCommitVocalStrength: (Float) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onOpenOutputSwitcher: () -> Unit,
    onToggleLyricPage: () -> Unit,
    onToggleQueuePage: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSelectQueueIndex: (Int) -> Unit,
    useAlbumShowcase: Boolean,
    isPhoneImmersive: Boolean = false,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    modifier: Modifier = Modifier,
    sharedCoverModifier: Modifier = Modifier,
    coverMorphState: OrientationCoverMorphState? = null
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
        animationSpec = tween(durationMillis = 160),
        label = "land_volume_smooth"
    )
    val displayedVolume = if (isDraggingVolume) draftVolume else smoothExternalVolume

    val coverInset by animateDpAsState(
        targetValue = if (isPlaying) 4.dp else 18.dp,
        animationSpec = if (isPlaying) {
            SpringSpec(stiffness = 300f, dampingRatio = 1f)
        } else {
            TweenSpec(durationMillis = 320, easing = EaseOutQuart)
        },
        label = "land_cover_inset"
    )

    val queueProgress by animateFloatAsState(
        targetValue = if (currentPage == NowPlayingPage.QUEUE) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 340f),
        label = "land_queue_progress"
    )

    val useAlbumShowcaseRight = useAlbumShowcase

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val sysBars = if (isPhoneImmersive) WindowInsets.systemBarsIgnoringVisibility else WindowInsets.systemBars
    val cutout = WindowInsets.displayCutout
    val sysTopDp = with(density) { sysBars.getTop(density).toDp().value }
    val sysBottomDp = with(density) { sysBars.getBottom(density).toDp().value }
    val sysLeftDp = with(density) { sysBars.getLeft(density, layoutDirection).toDp().value }
    val sysRightDp = with(density) { sysBars.getRight(density, layoutDirection).toDp().value }
    val cutoutTopDpVal = with(density) { cutout.getTop(density).toDp().value }
    val cutoutBottomDpVal = with(density) { cutout.getBottom(density).toDp().value }
    val cutoutLeftDpVal = with(density) { cutout.getLeft(density, layoutDirection).toDp().value }
    val cutoutRightDpVal = with(density) { cutout.getRight(density, layoutDirection).toDp().value }
    val insets = resolveLandscapeContentInsets(
        sysTopDp = sysTopDp,
        sysBottomDp = sysBottomDp,
        sysLeftDp = sysLeftDp,
        sysRightDp = sysRightDp,
        cutoutTopDp = cutoutTopDpVal,
        cutoutBottomDp = cutoutBottomDpVal,
        cutoutLeftDp = cutoutLeftDpVal,
        cutoutRightDp = cutoutRightDpVal,
        isPhoneImmersive = isPhoneImmersive
    )
    val cutoutTopDp = cutoutTopDpVal.dp
    val contentPadding = PaddingValues(
        start = (if (isRtl) insets.rightDp else insets.leftDp).dp,
        end = (if (isRtl) insets.leftDp else insets.rightDp).dp,
        top = insets.topDp.dp,
        bottom = insets.bottomDp.dp
    )

    Box(modifier = modifier.fillMaxSize()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            val isCompactHeight = maxHeight < 520.dp

            Column(modifier = Modifier.fillMaxSize()) {
                Spacer(modifier = Modifier.height(if (isCompactHeight) 6.dp else 10.dp))

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = if (isCompactHeight) 20.dp else 32.dp)
                        .padding(bottom = if (isCompactHeight) 12.dp else 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (isCompactHeight) 24.dp else 36.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                // LEFT PANE: Cover + Controls (or large Cover only in vertical-mode Album showcase)
                if (useAlbumShowcaseRight) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(0.46f)
                            .fillMaxHeight()
                            .windowVerticalDismissDrag(
                                onDragStart = onDragStart,
                                onDragDelta = onDragDelta,
                                onDragEnd = onDragEnd
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        val sizeDp = minOf(maxWidth - coverInset * 2, maxHeight - coverInset * 2)
                            .coerceIn(120.dp, 460.dp)
                        Box(
                            modifier = sharedCoverModifier.size(sizeDp),
                            contentAlignment = Alignment.Center
                        ) {
                            FlamingoCoverImage(
                                uri = track.artworkUri,
                                cornerRadius = 12.dp,
                                quality = CoverQuality.FULL,
                                shadowAlpha = 0.28f,
                                shadowType = ShadowType.Large,
                                shadowOverlay = true,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .orientationCoverAnchor(
                                        morphState = coverMorphState,
                                        cornerRadiusDp = 12.dp,
                                        isActive = useAlbumShowcaseRight
                                    )
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(0.43f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Artwork
                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .windowVerticalDismissDrag(
                                    onDragStart = onDragStart,
                                    onDragDelta = onDragDelta,
                                    onDragEnd = onDragEnd
                                )
                                .padding(bottom = if (isCompactHeight) 10.dp else 18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val maxCover = if (isCompactHeight) 260.dp else 400.dp
                            val coverSize = minOf(maxWidth - coverInset * 2, maxHeight - coverInset)
                                .coerceIn(72.dp, maxCover)
                            Box(
                                modifier = sharedCoverModifier.size(coverSize),
                                contentAlignment = Alignment.Center
                            ) {
                                FlamingoCoverImage(
                                    uri = track.artworkUri,
                                    cornerRadius = 10.dp,
                                    quality = CoverQuality.FULL,
                                    shadowAlpha = 0.26f,
                                    shadowType = ShadowType.Large,
                                    shadowOverlay = true,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .orientationCoverAnchor(
                                            morphState = coverMorphState,
                                            cornerRadiusDp = 10.dp,
                                            isActive = !useAlbumShowcaseRight
                                        )
                                )
                            }
                        }

                        // Metadata + Star/More
                        LandscapeTrackMetaAndControls(
                            track = track,
                            currentPage = currentPage,
                            lyricsButtonActive = currentPage == NowPlayingPage.LYRIC || (!useAlbumShowcaseRight && currentPage == NowPlayingPage.ALBUM),
                            isPlaying = isPlaying,
                            isFavorite = isFavorite,
                            displayFraction = displayFraction,
                            displayPositionMs = displayPositionMs,
                            safeDuration = safeDuration,
                            audioQuality = audioQuality,
                            showVolumeBar = settings.nowPlayingShowVolumeBar && !isCompactHeight,
                            displayedVolume = displayedVolume,
                            activeOutputDevice = activeOutputDevice,
                            onToggleFavorite = onToggleFavorite,
                            onMoreClick = onMoreClick,
                            onSeekStart = { isSeeking = true },
                            onSeekFraction = { seekFraction = it },
                            onSeekEnd = {
                                val target = (seekFraction * safeDuration).toLong()
                                isSeeking = false
                                FlamingoHaptics.tick(view, hapticEnabled)
                                onSeek(target)
                            },
                            onSeekCancel = { isSeeking = false },
                            onPrevious = onPrevious,
                            onTogglePlayPause = onTogglePlayPause,
                            onNext = onNext,
                            onVolumeDragStart = {
                                isDraggingVolume = true
                                draftVolume = volumeFraction
                            },
                            onVolumeChange = {
                                draftVolume = it
                                onVolumeChange(it)
                            },
                            onVolumeDragEnd = {
                                isDraggingVolume = false
                                FlamingoHaptics.tick(view, hapticEnabled)
                            },
                            onOpenOutputSwitcher = onOpenOutputSwitcher,
                            onToggleLyricPage = onToggleLyricPage,
                            onToggleQueuePage = onToggleQueuePage,
                            compact = isCompactHeight,
                            coverMorphState = coverMorphState
                        )
                    }
                }

                // RIGHT PANE: Controls (in showcase mode), Queue, or Persistent Lyrics
                Box(
                    modifier = Modifier
                        .weight(if (useAlbumShowcaseRight) 0.54f else 0.57f)
                        .fillMaxHeight()
                ) {
                    when {
                        useAlbumShowcaseRight -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 8.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                LandscapeTrackMetaAndControls(
                                    track = track,
                                    currentPage = currentPage,
                                    lyricsButtonActive = currentPage == NowPlayingPage.LYRIC || (!useAlbumShowcaseRight && currentPage == NowPlayingPage.ALBUM),
                                    isPlaying = isPlaying,
                                    isFavorite = isFavorite,
                                    displayFraction = displayFraction,
                                    displayPositionMs = displayPositionMs,
                                    safeDuration = safeDuration,
                                    audioQuality = audioQuality,
                                    showVolumeBar = settings.nowPlayingShowVolumeBar && !isCompactHeight,
                                    displayedVolume = displayedVolume,
                                    activeOutputDevice = activeOutputDevice,
                                    onToggleFavorite = onToggleFavorite,
                                    onMoreClick = onMoreClick,
                                    onSeekStart = { isSeeking = true },
                                    onSeekFraction = { seekFraction = it },
                                    onSeekEnd = {
                                        val target = (seekFraction * safeDuration).toLong()
                                        isSeeking = false
                                        FlamingoHaptics.tick(view, hapticEnabled)
                                        onSeek(target)
                                    },
                                    onSeekCancel = { isSeeking = false },
                                    onPrevious = onPrevious,
                                    onTogglePlayPause = onTogglePlayPause,
                                    onNext = onNext,
                                    onVolumeDragStart = {
                                        isDraggingVolume = true
                                        draftVolume = volumeFraction
                                    },
                                    onVolumeChange = {
                                        draftVolume = it
                                        onVolumeChange(it)
                                    },
                                    onVolumeDragEnd = {
                                        isDraggingVolume = false
                                        FlamingoHaptics.tick(view, hapticEnabled)
                                    },
                                    onOpenOutputSwitcher = onOpenOutputSwitcher,
                                    onToggleLyricPage = onToggleLyricPage,
                                    onToggleQueuePage = onToggleQueuePage,
                                    compact = isCompactHeight,
                                    coverMorphState = coverMorphState
                                )
                            }
                        }

                        else -> {
                            // Keep LyricView permanently mounted and smoothly crossfade/slide with Queue
                            Box(modifier = Modifier.fillMaxSize()) {
                                val lyricAlpha = (1f - queueProgress).coerceIn(0f, 1f)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            alpha = lyricAlpha
                                            val s = 1f - queueProgress * 0.03f
                                            scaleX = s
                                            scaleY = s
                                            translationX = -queueProgress * 28.dp.toPx()
                                        }
                                ) {
                                    LyricView(
                                        lyrics = lyrics,
                                        activeLyricIndex = activeLyricIndex,
                                        positionMs = positionMs,
                                        positionProvider = positionProvider,
                                        lyricTimeOffsetMs = settings.effectiveLyricOffsetMs(track.uri.toString()),
                                        isPlaying = isPlaying,
                                        isVisible = isVisible && currentPage != NowPlayingPage.QUEUE,
                                        config = lyricStyleConfig,
                                        compactHeight = false,
                                        applyInternalFade = false,
                                        onSeekLine = onSeek,
                                        onBackgroundTap = {},
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(bottom = 52.dp)
                                            .graphicsLayer {
                                                alpha = coverMorphState?.contentRevealAlpha ?: 1f
                                                compositingStrategy = CompositingStrategy.Offscreen
                                            }
                                            .drawWithContent {
                                                drawContent()
                                                drawRect(
                                                    brush = Brush.verticalGradient(
                                                        0f to Color.Transparent,
                                                        0.06f to Color.Black,
                                                        0.80f to Color.Black,
                                                        0.94f to Color.Transparent,
                                                        1f to Color.Transparent
                                                    ),
                                                    blendMode = BlendMode.DstIn
                                                )
                                            }
                                    )

                                    // Floating action row anchored cleanly at bottom of right pane
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Bottom
                                    ) {
                                        if (lyrics.hasTranslation) {
                                            TranslationFuriganaButton(
                                                isTranslateOn = settings.nowPlayingTranslation,
                                                hasRuby = lyrics.hasRuby,
                                                isFuriganaOn = settings.lyricFuriganaEnabled,
                                                onToggleTranslation = onToggleTranslation,
                                                onToggleFurigana = onToggleFurigana
                                            )
                                        } else {
                                            Spacer(modifier = Modifier.size(40.dp))
                                        }

                                        if (settings.vocalSeparationEnabled) {
                                            val externalVocalGain = (1f - settings.vocalSeparationStrength).coerceIn(0f, 1f)
                                            VocalMicCapsule(
                                                isActive = settings.vocalSeparationActive,
                                                externalVocalGain = externalVocalGain,
                                                onSetActive = { active ->
                                                    FlamingoHaptics.click(view, hapticEnabled)
                                                    onSetVocalActive(active)
                                                },
                                                onDragStateChange = {},
                                                onVocalGainLive = { nextGain ->
                                                    onVocalStrengthLive(1f - nextGain)
                                                },
                                                onVocalGainCommit = { finalGain ->
                                                    onCommitVocalStrength(1f - finalGain)
                                                }
                                            )
                                        }
                                    }
                                }

                                if (queueProgress > 0.01f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                alpha = queueProgress
                                                val s = 0.97f + 0.03f * queueProgress
                                                scaleX = s
                                                scaleY = s
                                                translationX = (1f - queueProgress) * 32.dp.toPx()
                                            }
                                    ) {
                                        NowPlayingQueuePage(
                                            queue = queue,
                                            playOrderIndices = playOrderIndices,
                                            currentIndex = currentIndex,
                                            shuffleEnabled = shuffleEnabled,
                                            repeatMode = repeatMode,
                                            onToggleShuffle = onToggleShuffle,
                                            onCycleRepeat = onCycleRepeat,
                                            onSelectIndex = onSelectQueueIndex,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        ImmersiveStatusOverlay(
            visible = isPhoneImmersive && settings.landscapeImmersiveStatusInfoEnabled,
            dimmed = isSeeking,
            topPillOffsetDp = insets.topPillOffsetDp.dp,
            cutoutTopDp = cutoutTopDp,
            startPaddingDp = insets.topStatusStartDp.dp,
            endPaddingDp = insets.topStatusEndDp.dp,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = cutoutTopDp)
                .width(160.dp)
                .height(28.dp)
                .windowVerticalDismissDrag(
                    onDragStart = onDragStart,
                    onDragDelta = onDragDelta,
                    onDragEnd = onDragEnd
                )
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .padding(top = (insets.topPillOffsetDp.dp - cutoutTopDp).coerceAtLeast(0.dp))
                    .overlayEffect()
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0x4DFFFFFF))
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LandscapeTrackMetaAndControls(
    track: Track,
    currentPage: NowPlayingPage,
    lyricsButtonActive: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    displayFraction: Float,
    displayPositionMs: Long,
    safeDuration: Long,
    audioQuality: AudioQuality,
    showVolumeBar: Boolean,
    displayedVolume: Float,
    activeOutputDevice: String?,
    onToggleFavorite: () -> Unit,
    onMoreClick: () -> Unit,
    onSeekStart: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onSeekEnd: () -> Unit,
    onSeekCancel: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onVolumeDragStart: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onVolumeDragEnd: () -> Unit,
    onOpenOutputSwitcher: () -> Unit,
    onToggleLyricPage: () -> Unit,
    onToggleQueuePage: () -> Unit,
    compact: Boolean,
    coverMorphState: OrientationCoverMorphState? = null
) {
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = coverMorphState?.contentRevealAlpha ?: 1f }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            ) {
                Text(
                    text = track.title,
                    fontSize = if (compact) 16.sp else 19.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, velocity = 36.dp)
                )
                Text(
                    text = track.artist,
                    fontSize = if (compact) 14.sp else 16.5.sp,
                    color = Color.White.copy(alpha = 0.52f),
                    maxLines = 1,
                    modifier = Modifier
                        .overlayEffect()
                        .basicMarquee(iterations = Int.MAX_VALUE, velocity = 36.dp)
                )
            }
            TrackMetaActionButtons(
                isFavorite = isFavorite,
                onToggleFavorite = onToggleFavorite,
                onMoreClick = onMoreClick
            )
        }

        Spacer(modifier = Modifier.height(if (compact) 10.dp else 18.dp))

        SleekTrackSlider(
            fraction = displayFraction,
            trackHeight = 6.dp,
            onDragStart = onSeekStart,
            onFractionChange = onSeekFraction,
            onDragEnd = onSeekEnd,
            onDragCancel = onSeekCancel,
            trackModifier = Modifier.orientationProgressAnchor(
                morphState = coverMorphState,
                isVertical = false,
                trackAlpha = 0.24f,
                fillAlpha = 0.92f,
                isActive = true
            )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp)
        ) {
            Text(
                text = formatTime((displayPositionMs / 1000L).coerceAtLeast(0L)),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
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
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.62f),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .overlayEffect()
            )
        }

        Spacer(modifier = Modifier.height(if (compact) 6.dp else 16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TransportIconButton(
                iconRes = R.drawable.ic_nowplaying_rewind,
                iconSize = if (compact) 32.dp else 38.dp,
                buttonSize = if (compact) 48.dp else 56.dp,
                contentDescription = stringResource(id = R.string.action_previous),
                onClick = {
                    FlamingoHaptics.click(view, hapticEnabled)
                    onPrevious()
                }
            )
            Spacer(modifier = Modifier.width(if (compact) 28.dp else 38.dp))
            Box(
                modifier = Modifier
                    .size(if (compact) 48.dp else 56.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = false)
                    ) {
                        FlamingoHaptics.click(view, hapticEnabled)
                        onTogglePlayPause()
                    },
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = isPlaying,
                    transitionSpec = {
                        (scaleIn(initialScale = 0.3f) + fadeIn()) togetherWith
                            (scaleOut(targetScale = 0.3f) + fadeOut())
                    },
                    label = "land_play_pause"
                ) { playing ->
                    Icon(
                        painter = painterResource(
                            id = if (playing) R.drawable.ic_nowplaying_pause else R.drawable.ic_nowplaying_play
                        ),
                        contentDescription = stringResource(
                            id = if (playing) R.string.action_pause else R.string.action_play
                        ),
                        tint = Color.White,
                        modifier = Modifier.size(if (compact) 32.dp else 38.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(if (compact) 28.dp else 38.dp))
            TransportIconButton(
                iconRes = R.drawable.ic_nowplaying_fforward,
                iconSize = if (compact) 32.dp else 38.dp,
                buttonSize = if (compact) 48.dp else 56.dp,
                contentDescription = stringResource(id = R.string.action_next),
                onClick = {
                    FlamingoHaptics.click(view, hapticEnabled)
                    onNext()
                }
            )
        }

        if (showVolumeBar) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .overlayEffect()
                    .alpha(0.45f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_nowplaying_volume),
                    contentDescription = "Min Volume",
                    tint = Color.White,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            FlamingoHaptics.click(view, hapticEnabled)
                            onVolumeChange(0f)
                        }
                )
                Spacer(modifier = Modifier.width(8.dp))
                SleekTrackSlider(
                    fraction = displayedVolume,
                    trackHeight = 6.5.dp,
                    onDragStart = onVolumeDragStart,
                    onFractionChange = onVolumeChange,
                    onDragEnd = onVolumeDragEnd,
                    onDragCancel = onVolumeDragEnd,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    painter = painterResource(id = R.drawable.ic_nowplaying_volume_full),
                    contentDescription = "Max Volume",
                    tint = Color.White,
                    modifier = Modifier
                        .size(19.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            FlamingoHaptics.click(view, hapticEnabled)
                            onVolumeChange(1f)
                        }
                )
            }
        }

        Spacer(modifier = Modifier.height(if (compact) 6.dp else 12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomModeButton(
                active = lyricsButtonActive,
                activeIconRes = R.drawable.ic_nowplaying_lyricson,
                inactiveIconRes = R.drawable.ic_nowplaying_lyrics,
                contentDescription = "Lyrics",
                modifier = Modifier.weight(1f),
                onClick = {
                    FlamingoHaptics.click(view, hapticEnabled)
                    onToggleLyricPage()
                }
            )
            val hasExternal = !activeOutputDevice.isNullOrBlank()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clickable(
                        indication = ripple(bounded = false, radius = 24.dp),
                        interactionSource = remember { MutableInteractionSource() }
                    ) {
                        FlamingoHaptics.click(view, hapticEnabled)
                        onOpenOutputSwitcher()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(
                        id = if (hasExternal) R.drawable.ic_earphone else R.drawable.ic_nowplaying_airplay
                    ),
                    contentDescription = "Audio Output",
                    tint = Color.White.copy(alpha = if (hasExternal) 0.94f else 0.72f),
                    modifier = Modifier.size(if (hasExternal) 25.dp else 21.dp)
                )
            }
            BottomModeButton(
                active = currentPage == NowPlayingPage.QUEUE,
                activeIconRes = R.drawable.ic_nowplaying_queueon,
                inactiveIconRes = R.drawable.ic_nowplaying_queue,
                contentDescription = "Queue",
                modifier = Modifier.weight(1f),
                onClick = {
                    FlamingoHaptics.click(view, hapticEnabled)
                    onToggleQueuePage()
                }
            )
        }
    }
}
