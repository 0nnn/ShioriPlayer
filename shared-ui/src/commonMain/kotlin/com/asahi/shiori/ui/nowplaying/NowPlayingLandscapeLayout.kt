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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.AudioQuality
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.playback.RepeatMode
import com.asahi.shiori.ui.components.LocalShioriFormFactor
import com.asahi.shiori.ui.components.LocalShioriPlatformHost
import com.asahi.shiori.ui.components.MusicQualityIndicator
import com.asahi.shiori.ui.components.ShioriCoverArt
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.components.ShioriNowPlayingIcons
import com.asahi.shiori.ui.components.TranslationFuriganaButton
import com.asahi.shiori.ui.components.effects.overlayEffect
import com.asahi.shiori.ui.components.rememberPlatformHapticClick
import com.asahi.shiori.ui.components.rememberPlatformHapticTick
import com.asahi.shiori.ui.lyrics.LyricStyleConfig
import com.asahi.shiori.ui.lyrics.LyricView
import com.asahi.shiori.ui.lyrics.VerticalLyricView
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape

/**
 * Single-source 2-pane NowPlaying layout shared across Android tablets, landscape phones,
 * Samsung DeX, and Desktop.
 *
 * - Left pane: Cover + Metadata + Star/More + Progress + Transport + Volume + Mode buttons.
 * - Right pane: Persistent horizontal [LyricView] or vertical CJK [VerticalLyricView]
 *   (or [NowPlayingQueuePage] when Queue is selected).
 * - Top chrome adapts cleanly via [LocalShioriFormFactor] and [LocalShioriPlatformHost]:
 *   Desktop/DeX shows clean Collapse + Fullscreen buttons (no mobile swipe-down pill),
 *   while Android Phone keeps the subtle centered drag-to-dismiss pill.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NowPlayingLandscapeLayout(
    track: MediaTrack,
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
    queue: List<MediaTrack>,
    playOrderIndices: List<Int>,
    currentIndex: Int,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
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
    onSetVocalActive: (Boolean) -> Unit = {},
    onVocalStrengthLive: (Float) -> Unit = {},
    onCommitVocalStrength: (Float) -> Unit = {},
    onVolumeChange: (Float) -> Unit,
    onOpenOutputSwitcher: () -> Unit,
    onToggleLyricPage: () -> Unit,
    onToggleQueuePage: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSelectQueueIndex: (Int) -> Unit,
    useAlbumShowcase: Boolean = false,
    useVerticalCjk: Boolean = false,
    showVocalSeparation: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    showTopDismissPill: Boolean = !LocalShioriFormFactor.current.isDesktopClass,
    showDesktopTopControls: Boolean = LocalShioriFormFactor.current.isDesktopClass,
    cutoutTopDp: Dp = 0.dp,
    topPillOffsetDp: Dp = 8.dp,
    dismissDragModifier: Modifier = Modifier,
    sharedCoverModifier: Modifier = Modifier,
    coverAnchorModifier: Modifier = Modifier,
    progressAnchorModifier: Modifier = Modifier,
    contentRevealAlphaProvider: () -> Float = { 1f },
    immersiveStatusOverlay: (@Composable BoxScope.() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val hapticTick = rememberPlatformHapticTick()
    val hapticClick = rememberPlatformHapticClick()
    val strings = LocalShioriStrings.current
    val platformHost = LocalShioriPlatformHost.current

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

    Box(modifier = modifier.fillMaxSize()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            val rootWidth = maxWidth
            val isCompactHeight = maxHeight < 520.dp
            val desktopBalancedLayout = showDesktopTopControls && !isCompactHeight
            val topChromeReserve = if (showDesktopTopControls) {
                if (isCompactHeight) 34.dp else 18.dp
            } else {
                if (isCompactHeight) 6.dp else 10.dp
            }
            val outerHorizontalPadding = when {
                isCompactHeight -> 20.dp
                desktopBalancedLayout && rootWidth >= 1360.dp -> 64.dp
                desktopBalancedLayout && rootWidth >= 1040.dp -> 48.dp
                else -> 32.dp
            }
            val paneSpacing = when {
                isCompactHeight -> 24.dp
                desktopBalancedLayout && rootWidth >= 1360.dp -> 60.dp
                desktopBalancedLayout && rootWidth >= 1040.dp -> 44.dp
                else -> 36.dp
            }
            val effectiveLyricStyleConfig = remember(lyricStyleConfig, desktopBalancedLayout, rootWidth) {
                if (!desktopBalancedLayout) {
                    lyricStyleConfig
                } else {
                    val scale = when {
                        rootWidth >= 1440.dp -> 1.18f
                        rootWidth >= 1120.dp -> 1.10f
                        else -> 1f
                    }
                    if (scale > 1f) {
                        lyricStyleConfig.copy(
                            fontSizeSp = (lyricStyleConfig.fontSizeSp * scale).coerceAtMost(44f)
                        )
                    } else {
                        lyricStyleConfig
                    }
                }
            }

            Column(modifier = Modifier.fillMaxSize()) {
                Spacer(modifier = Modifier.height(topChromeReserve))

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = outerHorizontalPadding)
                        .padding(
                            bottom = when {
                                showDesktopTopControls -> 0.dp
                                isCompactHeight -> 12.dp
                                else -> 24.dp
                            }
                        ),
                    horizontalArrangement = Arrangement.spacedBy(paneSpacing),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // LEFT PANE: Cover + Controls (or large Cover only in vertical-mode Album showcase)
                    if (useAlbumShowcaseRight) {
                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(0.46f)
                                .fillMaxHeight()
                                .then(dismissDragModifier),
                            contentAlignment = Alignment.Center
                        ) {
                            val sizeDp = minOf(maxWidth - coverInset * 2, maxHeight - coverInset * 2)
                                .coerceIn(120.dp, 460.dp)
                            val coverShape = remember { FlamingoRoundedCornerShape(12.dp) }
                            Box(
                                modifier = sharedCoverModifier.size(sizeDp),
                                contentAlignment = Alignment.Center
                            ) {
                                ShioriCoverArt(
                                    artworkUri = track.artworkUri,
                                    contentDescription = track.title,
                                    cornerRadius = 12.dp,
                                    placeholderIconSize = 56.dp,
                                    showHairlineBorder = false,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .shadow(
                                            elevation = 22.dp,
                                            shape = coverShape,
                                            ambientColor = Color.Black.copy(alpha = 0.28f),
                                            spotColor = Color.Black.copy(alpha = 0.34f)
                                        )
                                        .then(coverAnchorModifier)
                                )
                            }
                        }
                    } else if (desktopBalancedLayout) {
                        // Balanced vertically-centered column for wide Desktop/DeX screens:
                        // Cover and controls scale proportionally with viewport height and width.
                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(0.45f)
                                .fillMaxHeight()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val alignedWidth = minOf(
                                maxWidth - 16.dp,
                                (maxHeight * 0.62f).coerceIn(340.dp, 540.dp)
                            ).coerceAtLeast(280.dp)
                            val controlsReserve = if (settings.nowPlayingShowVolumeBar) 316.dp else 276.dp
                            val maxCoverByHeight = (maxHeight - controlsReserve).coerceAtLeast(180.dp)
                            val coverFrameSize = minOf(
                                alignedWidth,
                                maxCoverByHeight,
                                (maxHeight * 0.56f).coerceAtLeast(180.dp)
                            )
                            val coverSize = (coverFrameSize - coverInset * 2).coerceIn(172.dp, 524.dp)
                            val coverShape = remember { FlamingoRoundedCornerShape(14.dp) }

                            Column(
                                modifier = Modifier.width(alignedWidth),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Box(
                                    modifier = Modifier.size(coverFrameSize),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = sharedCoverModifier.size(coverSize),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        ShioriCoverArt(
                                            artworkUri = track.artworkUri,
                                            contentDescription = track.title,
                                            cornerRadius = 14.dp,
                                            placeholderIconSize = 60.dp,
                                            showHairlineBorder = false,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .shadow(
                                                    elevation = 28.dp,
                                                    shape = coverShape,
                                                    ambientColor = Color.Black.copy(alpha = 0.28f),
                                                    spotColor = Color.Black.copy(alpha = 0.36f)
                                                )
                                                .then(coverAnchorModifier)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(22.dp))

                                LandscapeTrackMetaAndControls(
                                    track = track,
                                    currentPage = currentPage,
                                    lyricsButtonActive = currentPage == NowPlayingPage.LYRIC ||
                                        currentPage == NowPlayingPage.ALBUM,
                                    isPlaying = isPlaying,
                                    isFavorite = isFavorite,
                                    displayFraction = displayFraction,
                                    displayPositionMs = displayPositionMs,
                                    safeDuration = safeDuration,
                                    audioQuality = audioQuality,
                                    showVolumeBar = settings.nowPlayingShowVolumeBar,
                                    displayedVolume = displayedVolume,
                                    activeOutputDevice = activeOutputDevice,
                                    onToggleFavorite = onToggleFavorite,
                                    onMoreClick = onMoreClick,
                                    onSeekStart = { isSeeking = true },
                                    onSeekFraction = { seekFraction = it },
                                    onSeekEnd = {
                                        val target = (seekFraction * safeDuration).toLong()
                                        isSeeking = false
                                        hapticTick()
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
                                        hapticTick()
                                    },
                                    onOpenOutputSwitcher = onOpenOutputSwitcher,
                                    onToggleLyricPage = onToggleLyricPage,
                                    onToggleQueuePage = onToggleQueuePage,
                                    compact = false,
                                    spacious = true,
                                    progressAnchorModifier = progressAnchorModifier,
                                    contentRevealAlphaProvider = contentRevealAlphaProvider
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .weight(0.43f)
                                .fillMaxHeight()
                                .padding(bottom = if (showDesktopTopControls) 16.dp else 0.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .then(dismissDragModifier)
                                    .padding(bottom = if (isCompactHeight) 10.dp else 18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                val maxCover = if (isCompactHeight) 260.dp else 400.dp
                                val coverSize = minOf(maxWidth - coverInset * 2, maxHeight - coverInset)
                                    .coerceIn(72.dp, maxCover)
                                val coverShape = remember { FlamingoRoundedCornerShape(10.dp) }
                                Box(
                                    modifier = sharedCoverModifier.size(coverSize),
                                    contentAlignment = Alignment.Center
                                ) {
                                    ShioriCoverArt(
                                        artworkUri = track.artworkUri,
                                        contentDescription = track.title,
                                        cornerRadius = 10.dp,
                                        placeholderIconSize = 48.dp,
                                        showHairlineBorder = false,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .shadow(
                                                elevation = 20.dp,
                                                shape = coverShape,
                                                ambientColor = Color.Black.copy(alpha = 0.26f),
                                                spotColor = Color.Black.copy(alpha = 0.32f)
                                            )
                                            .then(coverAnchorModifier)
                                    )
                                }
                            }

                            LandscapeTrackMetaAndControls(
                                track = track,
                                currentPage = currentPage,
                                lyricsButtonActive = currentPage == NowPlayingPage.LYRIC ||
                                    (!useAlbumShowcaseRight && currentPage == NowPlayingPage.ALBUM),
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
                                    hapticTick()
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
                                    hapticTick()
                                },
                                onOpenOutputSwitcher = onOpenOutputSwitcher,
                                onToggleLyricPage = onToggleLyricPage,
                                onToggleQueuePage = onToggleQueuePage,
                                compact = isCompactHeight,
                                progressAnchorModifier = progressAnchorModifier,
                                contentRevealAlphaProvider = contentRevealAlphaProvider
                            )
                        }
                    }

                    // RIGHT PANE: Controls (in showcase mode), Queue, or Persistent Lyrics
                    Box(
                        modifier = Modifier
                            .weight(if (useAlbumShowcaseRight) 0.54f else if (desktopBalancedLayout) 0.55f else 0.57f)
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
                                        lyricsButtonActive = currentPage == NowPlayingPage.LYRIC ||
                                            (!useAlbumShowcaseRight && currentPage == NowPlayingPage.ALBUM),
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
                                            hapticTick()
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
                                            hapticTick()
                                        },
                                        onOpenOutputSwitcher = onOpenOutputSwitcher,
                                        onToggleLyricPage = onToggleLyricPage,
                                        onToggleQueuePage = onToggleQueuePage,
                                        compact = isCompactHeight,
                                        progressAnchorModifier = progressAnchorModifier,
                                        contentRevealAlphaProvider = contentRevealAlphaProvider
                                    )
                                }
                            }

                            else -> {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    val lyricAlpha = (1f - queueProgress).coerceIn(0f, 1f)
                                    val lyricOffsetMs = settings.effectiveLyricOffsetMs(track.uri)
                                    val lyricBottomPadding = if (showDesktopTopControls) 0.dp else 52.dp
                                    val lyricEndPadding = if (desktopBalancedLayout) 16.dp else 0.dp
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
                                        if (useVerticalCjk) {
                                            VerticalLyricView(
                                                lyrics = lyrics,
                                                activeLyricIndex = activeLyricIndex,
                                                positionMs = positionMs,
                                                positionProvider = positionProvider,
                                                lyricTimeOffsetMs = lyricOffsetMs,
                                                isPlaying = isPlaying,
                                                isVisible = isVisible && currentPage != NowPlayingPage.QUEUE,
                                                config = effectiveLyricStyleConfig,
                                                onSeekLine = onSeek,
                                                contentAlphaProvider = contentRevealAlphaProvider,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(end = lyricEndPadding, bottom = lyricBottomPadding)
                                            )
                                        } else {
                                            val fadeBottomStart = if (showDesktopTopControls) 0.89f else 0.80f
                                            val fadeBottomEnd = if (showDesktopTopControls) 0.99f else 0.94f
                                            LyricView(
                                                lyrics = lyrics,
                                                activeLyricIndex = activeLyricIndex,
                                                positionMs = positionMs,
                                                positionProvider = positionProvider,
                                                lyricTimeOffsetMs = lyricOffsetMs,
                                                isPlaying = isPlaying,
                                                isVisible = isVisible && currentPage != NowPlayingPage.QUEUE,
                                                config = effectiveLyricStyleConfig,
                                                compactHeight = false,
                                                applyInternalFade = false,
                                                onSeekLine = onSeek,
                                                onBackgroundTap = {},
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(end = lyricEndPadding, bottom = lyricBottomPadding)
                                                    .graphicsLayer {
                                                        alpha = contentRevealAlphaProvider()
                                                        compositingStrategy = CompositingStrategy.Offscreen
                                                    }
                                                    .drawWithContent {
                                                        drawContent()
                                                        drawRect(
                                                            brush = Brush.verticalGradient(
                                                                0f to Color.Transparent,
                                                                0.06f to Color.Black,
                                                                fadeBottomStart to Color.Black,
                                                                fadeBottomEnd to Color.Transparent,
                                                                1f to Color.Transparent
                                                            ),
                                                            blendMode = BlendMode.DstIn
                                                        )
                                                    }
                                            )
                                        }

                                        // Mobile/tablet landscape keeps bottom-left translation + vocal capsule;
                                        // Desktop places the translation/furigana toggle cleanly in the bottom-right corner.
                                        if (!showDesktopTopControls) {
                                            Row(
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 24.dp, vertical = 4.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.Bottom
                                            ) {
                                                if (lyrics.hasTranslation || lyrics.hasRuby) {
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

                                                if (showVocalSeparation && settings.vocalSeparationEnabled) {
                                                    val externalVocalGain = (1f - settings.vocalSeparationStrength)
                                                        .coerceIn(0f, 1f)
                                                    VocalMicCapsule(
                                                        isActive = settings.vocalSeparationActive,
                                                        externalVocalGain = externalVocalGain,
                                                        onSetActive = { active ->
                                                            hapticClick()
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
                                    }

                                    if (queueProgress > 0.01f) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(top = if (showDesktopTopControls) 28.dp else 0.dp)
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

        immersiveStatusOverlay?.invoke(this)

        if (showDesktopTopControls) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable {
                            hapticClick()
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = ShioriIcons.ExpandMore,
                        contentDescription = strings.collapseNowPlaying,
                        tint = Color.White.copy(alpha = 0.86f),
                        modifier = Modifier.size(22.dp)
                    )
                }

                if (platformHost.supportsFullscreenToggle) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable {
                                hapticClick()
                                platformHost.onToggleFullscreen()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (platformHost.isFullscreen) {
                                ShioriNowPlayingIcons.FullscreenExit
                            } else {
                                ShioriNowPlayingIcons.Fullscreen
                            },
                            contentDescription = if (platformHost.isFullscreen) {
                                strings.actionExitFullscreen
                            } else {
                                strings.actionEnterFullscreen
                            },
                            tint = Color.White.copy(alpha = 0.86f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (!useAlbumShowcaseRight &&
                currentPage != NowPlayingPage.QUEUE &&
                (lyrics.hasTranslation || lyrics.hasRuby)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 24.dp, bottom = 22.dp)
                        .graphicsLayer {
                            alpha = (1f - queueProgress).coerceIn(0f, 1f)
                        }
                ) {
                    TranslationFuriganaButton(
                        isTranslateOn = settings.nowPlayingTranslation,
                        hasRuby = lyrics.hasRuby,
                        isFuriganaOn = settings.lyricFuriganaEnabled,
                        onToggleTranslation = onToggleTranslation,
                        onToggleFurigana = onToggleFurigana,
                        buttonSize = 36.dp
                    )
                }
            }
        } else if (showTopDismissPill) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = cutoutTopDp)
                    .width(160.dp)
                    .height(28.dp)
                    .then(dismissDragModifier)
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = onDismiss
                    ),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = (topPillOffsetDp - cutoutTopDp).coerceAtLeast(0.dp))
                        .overlayEffect()
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0x4DFFFFFF))
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LandscapeTrackMetaAndControls(
    track: MediaTrack,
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
    spacious: Boolean = false,
    progressAnchorModifier: Modifier = Modifier,
    contentRevealAlphaProvider: () -> Float = { 1f }
) {
    val hapticClick = rememberPlatformHapticClick()
    val strings = LocalShioriStrings.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = contentRevealAlphaProvider() }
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
                    fontSize = when {
                        compact -> 16.sp
                        spacious -> 21.sp
                        else -> 19.sp
                    },
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE, velocity = 36.dp)
                )
                Text(
                    text = track.artist,
                    fontSize = when {
                        compact -> 14.sp
                        spacious -> 17.sp
                        else -> 16.5.sp
                    },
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

        Spacer(modifier = Modifier.height(when { compact -> 10.dp; spacious -> 18.dp; else -> 18.dp }))

        SleekTrackSlider(
            fraction = displayFraction,
            trackHeight = 6.dp,
            onDragStart = onSeekStart,
            onFractionChange = onSeekFraction,
            onDragEnd = onSeekEnd,
            onDragCancel = onSeekCancel,
            trackModifier = progressAnchorModifier
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp)
        ) {
            val timeFontSize = if (spacious) 12.sp else 11.5.sp
            Text(
                text = formatTime((displayPositionMs / 1000L).coerceAtLeast(0L)),
                fontSize = timeFontSize,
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
                fontSize = timeFontSize,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.62f),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .overlayEffect()
            )
        }

        Spacer(modifier = Modifier.height(when { compact -> 6.dp; spacious -> 18.dp; else -> 16.dp }))

        val transportIconSize = when {
            compact -> 32.dp
            spacious -> 42.dp
            else -> 38.dp
        }
        val transportButtonSize = when {
            compact -> 48.dp
            spacious -> 60.dp
            else -> 56.dp
        }
        val transportGap = when {
            compact -> 28.dp
            spacious -> 44.dp
            else -> 38.dp
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TransportIconButton(
                icon = ShioriNowPlayingIcons.Rewind,
                iconSize = transportIconSize,
                buttonSize = transportButtonSize,
                contentDescription = strings.actionPrevious,
                onClick = {
                    hapticClick()
                    onPrevious()
                }
            )
            Spacer(modifier = Modifier.width(transportGap))
            Box(
                modifier = Modifier
                    .size(transportButtonSize)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = false)
                    ) {
                        hapticClick()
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
                        imageVector = if (playing) {
                            ShioriNowPlayingIcons.Pause
                        } else {
                            ShioriNowPlayingIcons.Play
                        },
                        contentDescription = if (playing) strings.actionPause else strings.actionPlay,
                        tint = Color.White,
                        modifier = Modifier.size(transportIconSize)
                    )
                }
            }
            Spacer(modifier = Modifier.width(transportGap))
            TransportIconButton(
                icon = ShioriNowPlayingIcons.FastForward,
                iconSize = transportIconSize,
                buttonSize = transportButtonSize,
                contentDescription = strings.actionNext,
                onClick = {
                    hapticClick()
                    onNext()
                }
            )
        }

        if (showVolumeBar) {
            Spacer(modifier = Modifier.height(if (spacious) 16.dp else 10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .overlayEffect()
                    .alpha(0.45f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = ShioriNowPlayingIcons.VolumeLow,
                    contentDescription = "Min Volume",
                    tint = Color.White,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            hapticClick()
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
                    imageVector = ShioriNowPlayingIcons.VolumeFull,
                    contentDescription = "Max Volume",
                    tint = Color.White,
                    modifier = Modifier
                        .size(19.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            hapticClick()
                            onVolumeChange(1f)
                        }
                )
            }
        }

        Spacer(modifier = Modifier.height(when { compact -> 6.dp; spacious -> 18.dp; else -> 12.dp }))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomModeButton(
                active = lyricsButtonActive,
                activeIcon = ShioriNowPlayingIcons.LyricsOn,
                inactiveIcon = ShioriNowPlayingIcons.Lyrics,
                contentDescription = strings.lyricsTab,
                modifier = Modifier.weight(1f),
                onClick = {
                    hapticClick()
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
                        hapticClick()
                        onOpenOutputSwitcher()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (hasExternal) {
                        ShioriNowPlayingIcons.Earphone
                    } else {
                        ShioriNowPlayingIcons.AirPlay
                    },
                    contentDescription = strings.outputCardTitle,
                    tint = Color.White.copy(alpha = if (hasExternal) 0.94f else 0.72f),
                    modifier = Modifier.size(if (hasExternal) 25.dp else 21.dp)
                )
            }
            BottomModeButton(
                active = currentPage == NowPlayingPage.QUEUE,
                activeIcon = ShioriNowPlayingIcons.QueueOn,
                inactiveIcon = ShioriNowPlayingIcons.Queue,
                contentDescription = strings.queueTab,
                modifier = Modifier.weight(1f),
                onClick = {
                    hapticClick()
                    onToggleQueuePage()
                }
            )
        }
    }
}
