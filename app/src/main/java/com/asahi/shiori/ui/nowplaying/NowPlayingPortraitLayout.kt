package com.asahi.shiori.ui.nowplaying

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.playback.PlaybackUiState
import com.asahi.shiori.ui.components.effects.overlayEffect
import com.asahi.shiori.ui.lyrics.LyricStyleConfig
import com.asahi.shiori.ui.lyrics.LyricView

/**
 * Phone portrait & tablet portrait (centered max 560.dp column) layout for [NowPlayingScreen].
 * Keeps [LyricView] permanently mounted underneath the header bar so toggling Album <-> Lyrics
 * never resets scroll position.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun NowPlayingPortraitLayout(
    isTablet: Boolean,
    isVisible: Boolean,
    currentTrack: Track,
    playbackState: PlaybackUiState,
    positionMs: Long,
    positionProvider: () -> Long,
    settings: AppSettings,
    isFavorite: Boolean,
    effectiveLyricOffsetMs: Int,
    lyricStyleConfig: LyricStyleConfig,
    volumeFraction: Float,
    activeOutputDevice: String?,
    currentPage: NowPlayingPage,
    onPageChange: (NowPlayingPage) -> Unit,
    showLyricControls: Boolean,
    onShowLyricControlsChange: (Boolean) -> Unit,
    bottomFadeProgress: Float,
    lyricPageAlpha: Float,
    subPageBackProgress: Float,
    subPageBackDirection: Float = 1f,
    onMarkInteraction: () -> Unit,
    onTouchLastInteraction: () -> Unit,
    onLyricUserScrollingChanged: (Boolean) -> Unit,
    onDragControlStateChange: (Boolean) -> Unit,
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
    onVocalExpandedChange: (Boolean) -> Unit = {},
    onVolumeChange: (Float) -> Unit,
    onOpenOutputSwitcher: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSelectQueueIndex: (Int) -> Unit,
    onDismiss: () -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    coverMorphState: OrientationCoverMorphState? = null,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(
            modifier = Modifier.then(
                if (isTablet) {
                    Modifier.widthIn(max = 560.dp).fillMaxSize()
                } else {
                    Modifier.fillMaxSize()
                }
            )
        ) {
            val portraitHeight = maxHeight
            val queueContainerHeight = (portraitHeight * 0.563f + 14.dp).coerceAtLeast(160.dp)

            val curPageState by rememberUpdatedState(currentPage)
            val curShowControlsState by rememberUpdatedState(showLyricControls)
            val curMarkInteraction by rememberUpdatedState(onMarkInteraction)
            val touchSlopPx = LocalViewConfiguration.current.touchSlop

            // Permanently-mounted LyricView below header bar so switching Album <-> Lyrics never resets scroll
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 104.dp)
                    .pointerInput(touchSlopPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial
                            )
                            if (curPageState != NowPlayingPage.LYRIC || curShowControlsState) {
                                return@awaitEachGesture
                            }
                            // Wake hidden controls only on a clean tap in the bottom control zone
                            val wakeTopPx = size.height * 0.68f
                            if (down.position.y < wakeTopPx) return@awaitEachGesture

                            val downPos = down.position
                            val downTime = down.uptimeMillis
                            var movedBeyondSlop = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if ((change.position - downPos).getDistance() > touchSlopPx) {
                                    movedBeyondSlop = true
                                }
                                if (change.changedToUpIgnoreConsumed()) {
                                    val duration = change.uptimeMillis - downTime
                                    if (!movedBeyondSlop &&
                                        duration < 400L &&
                                        curPageState == NowPlayingPage.LYRIC &&
                                        !curShowControlsState &&
                                        change.position.y >= wakeTopPx
                                    ) {
                                        // Consume up so lyric lines near the bottom don't accidentally seek
                                        change.consume()
                                        curMarkInteraction()
                                    }
                                    break
                                }
                                if (!change.pressed) break
                            }
                        }
                    }
                    .graphicsLayer {
                        val subFade = (1f - subPageBackProgress * 0.45f).coerceIn(0f, 1f)
                        alpha = lyricPageAlpha * subFade * (coverMorphState?.contentRevealAlpha ?: 1f)
                        val subScale = 1f - subPageBackProgress * 0.06f
                        scaleX = subScale
                        scaleY = subScale
                        translationX = subPageBackDirection * subPageBackProgress * 18.dp.toPx()
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        if (lyricPageAlpha > 0.005f) {
                            drawContent()
                            val solidEnd = lerp(0.38f, 0.86f, bottomFadeProgress)
                            val midStop = lerp(0.45f, 0.94f, bottomFadeProgress)
                            val clearStop = lerp(0.51f, 1.00f, bottomFadeProgress)
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.06f to Color.Black,
                                    solidEnd to Color.Black,
                                    midStop to Color.Black.copy(alpha = 0.35f),
                                    clearStop to Color.Transparent,
                                    1f to Color.Transparent
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        }
                    }
            ) {
                LyricView(
                    lyrics = playbackState.lyrics,
                    activeLyricIndex = playbackState.activeLyricIndex,
                    positionMs = positionMs,
                    positionProvider = positionProvider,
                    lyricTimeOffsetMs = effectiveLyricOffsetMs,
                    isPlaying = playbackState.isPlaying,
                    isVisible = isVisible && currentPage == NowPlayingPage.LYRIC,
                    config = lyricStyleConfig,
                    compactHeight = showLyricControls,
                    applyInternalFade = false,
                    onUserScrollingChanged = { scrolling ->
                        onLyricUserScrollingChanged(scrolling)
                        if (scrolling && showLyricControls) {
                            onTouchLastInteraction()
                        }
                    },
                    onSeekLine = { targetMs ->
                        if (currentPage == NowPlayingPage.LYRIC) {
                            onSeek(targetMs)
                            if (showLyricControls) {
                                onTouchLastInteraction()
                            }
                        }
                    },
                    onBackgroundTap = {
                        if (currentPage == NowPlayingPage.LYRIC && showLyricControls) {
                            onShowLyricControlsChange(false)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            SharedTransitionLayout(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 22.dp)
                    .graphicsLayer {
                        alpha = coverMorphState?.contentRevealAlpha ?: 1f
                    }
            ) {
                AnimatedContent(
                    targetState = currentPage,
                    transitionSpec = {
                        fadeIn(tween(240, easing = FastOutSlowInEasing)) togetherWith
                            fadeOut(tween(220, easing = FastOutSlowInEasing))
                    },
                    label = "nowplaying_page_crossfade",
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (currentPage != NowPlayingPage.ALBUM && subPageBackProgress > 0f) {
                                val s = 1f - subPageBackProgress * 0.06f
                                scaleX = s
                                scaleY = s
                                translationX = subPageBackDirection * subPageBackProgress * 18.dp.toPx()
                                alpha = 1f - subPageBackProgress * 0.42f
                            }
                        }
                ) { page ->
                    val sharedAlbumModifier = Modifier.sharedElement(
                        sharedContentState = rememberSharedContentState(key = "nowplaying_album"),
                        animatedVisibilityScope = this
                    )

                    when (page) {
                        NowPlayingPage.ALBUM -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .windowVerticalDismissDrag(
                                        onDragStart = onDragStart,
                                        onDragDelta = onDragDelta,
                                        onDragEnd = onDragEnd
                                    )
                            ) {
                                NowPlayingAlbumPage(
                                    track = currentTrack,
                                    isPlaying = playbackState.isPlaying,
                                    isFavorite = isFavorite,
                                    fullScreenStaticCover = settings.fullScreenStaticCover,
                                    sharedCoverModifier = sharedAlbumModifier.orientationCoverAnchor(
                                        morphState = coverMorphState,
                                        cornerRadiusDp = 9.dp,
                                        isActive = currentPage == NowPlayingPage.ALBUM && !settings.fullScreenStaticCover
                                    ),
                                    onToggleFavorite = onToggleFavorite,
                                    onMoreClick = onMoreClick,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight(0.595f)
                                )
                            }
                        }

                        NowPlayingPage.LYRIC -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                PlayingHeaderBar(
                                    track = currentTrack,
                                    isFavorite = isFavorite,
                                    coverModifier = sharedAlbumModifier.orientationCoverAnchor(
                                        morphState = coverMorphState,
                                        cornerRadiusDp = 8.dp,
                                        isActive = currentPage == NowPlayingPage.LYRIC
                                    ),
                                    onBackToAlbum = {
                                        onPageChange(NowPlayingPage.ALBUM)
                                        onMarkInteraction()
                                    },
                                    onToggleFavorite = onToggleFavorite,
                                    onMoreClick = onMoreClick,
                                    modifier = Modifier.windowVerticalDismissDrag(
                                        onDragStart = onDragStart,
                                        onDragDelta = onDragDelta,
                                        onDragEnd = onDragEnd
                                    )
                                )
                                // Transparent pass-through area so touches reach the persistent LyricView underneath
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }

                        NowPlayingPage.QUEUE -> {
                            Box(modifier = Modifier.fillMaxSize()) {
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .fillMaxWidth()
                                        .height(queueContainerHeight)
                                        .clipToBounds()
                                ) {
                                    PlayingHeaderBar(
                                        track = currentTrack,
                                        isFavorite = isFavorite,
                                        coverModifier = sharedAlbumModifier.orientationCoverAnchor(
                                            morphState = coverMorphState,
                                            cornerRadiusDp = 8.dp,
                                            isActive = currentPage == NowPlayingPage.QUEUE
                                        ),
                                        onBackToAlbum = {
                                            onPageChange(NowPlayingPage.ALBUM)
                                            onMarkInteraction()
                                        },
                                        onToggleFavorite = onToggleFavorite,
                                        onMoreClick = onMoreClick,
                                        modifier = Modifier.windowVerticalDismissDrag(
                                            onDragStart = onDragStart,
                                            onDragDelta = onDragDelta,
                                            onDragEnd = onDragEnd
                                        )
                                    )
                                    NowPlayingQueuePage(
                                        queue = playbackState.queue,
                                        playOrderIndices = playbackState.playOrderIndices,
                                        currentIndex = playbackState.currentIndex,
                                        shuffleEnabled = playbackState.shuffleEnabled,
                                        repeatMode = playbackState.repeatMode,
                                        onToggleShuffle = onToggleShuffle,
                                        onCycleRepeat = onCycleRepeat,
                                        onSelectIndex = onSelectQueueIndex,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Overlay drag-to-dismiss handle
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(32.dp)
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
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 18.dp, bottom = 9.5.dp)
                        .overlayEffect()
                        .width(32.dp)
                        .height(4.5.dp)
                        .clip(RoundedCornerShape(2.25.dp))
                        .background(Color(0x4DFFFFFF))
                )
            }

            // Bottom Controls overlay (auto-hides smoothly on Lyric page without resizing LyricView)
            val controlsVisible = currentPage != NowPlayingPage.LYRIC || showLyricControls
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                    slideInVertically(
                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                        initialOffsetY = { it / 6 }
                    ),
                exit = fadeOut(tween(220, easing = FastOutSlowInEasing)) +
                    slideOutVertically(
                        animationSpec = tween(240, easing = FastOutSlowInEasing),
                        targetOffsetY = { it / 6 }
                    ),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(if (currentPage == NowPlayingPage.LYRIC) 0.45f else 0.437f)
            ) {
                NowPlayingControls(
                    currentPage = currentPage,
                    isPlaying = playbackState.isPlaying,
                    positionMs = positionMs,
                    durationMs = playbackState.durationMs,
                    lyrics = playbackState.lyrics,
                    audioQuality = playbackState.audioQuality,
                    settings = settings,
                    volumeFraction = volumeFraction,
                    activeOutputDevice = activeOutputDevice,
                    onSeek = onSeek,
                    onPrevious = onPrevious,
                    onTogglePlayPause = onTogglePlayPause,
                    onNext = onNext,
                    onToggleTranslation = onToggleTranslation,
                    onToggleFurigana = onToggleFurigana,
                    onSetVocalActive = onSetVocalActive,
                    onVocalStrengthLive = onVocalStrengthLive,
                    onCommitVocalStrength = onCommitVocalStrength,
                    onVocalExpandedChange = onVocalExpandedChange,
                    onVolumeChange = onVolumeChange,
                    onOpenOutputSwitcher = onOpenOutputSwitcher,
                    onToggleLyricPage = {
                        onPageChange(
                            if (currentPage == NowPlayingPage.LYRIC) {
                                NowPlayingPage.ALBUM
                            } else {
                                NowPlayingPage.LYRIC
                            }
                        )
                        onMarkInteraction()
                    },
                    onToggleQueuePage = {
                        onPageChange(
                            if (currentPage == NowPlayingPage.QUEUE) {
                                NowPlayingPage.ALBUM
                            } else {
                                NowPlayingPage.QUEUE
                            }
                        )
                        onMarkInteraction()
                    },
                    onUserInteract = onMarkInteraction,
                    onDragStateChange = { dragging ->
                        onDragControlStateChange(dragging)
                        if (dragging) onMarkInteraction()
                    },
                    coverMorphState = coverMorphState,
                    progressAnchorActive = controlsVisible,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = coverMorphState?.contentRevealAlpha ?: 1f
                        }
                        .padding(top = if (currentPage == NowPlayingPage.LYRIC) 0.dp else 44.dp)
                        .windowVerticalDismissDrag(
                            onDragStart = onDragStart,
                            onDragDelta = onDragDelta,
                            onDragEnd = onDragEnd
                        )
                )
            }
        }
    }
}
