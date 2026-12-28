package com.asahi.shiori.ui.nowplaying

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.playback.SleepTimerState
import com.asahi.shiori.ui.components.LocalHapticEnabled
import com.asahi.shiori.ui.components.effects.overlayEffect
import com.asahi.shiori.ui.lyrics.LyricStyleConfig
import com.asahi.shiori.ui.lyrics.LyricView
import com.asahi.shiori.ui.lyrics.VerticalLyricView

/**
 * Pure gesture-driven landscape player layout.
 * - Left pane ([LandscapeVerticalLeftPane]): enlarged cover + metadata <-> compact queue.
 * - Center-right: persistent lyrics (RTL vertical tategaki for CJK when enabled, else horizontal LyricView).
 * - Far-right ([VerticalProgressScrubber] + [VerticalScrubberArcState]): minimal vertical progress scrubber & arc picker.
 * - Top-center: subtle dismiss handle pill (tap or drag down to collapse) while preserving system back.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NowPlayingVerticalLyricLayout(
    track: Track,
    isPlaying: Boolean,
    isVisible: Boolean,
    positionMs: Long,
    durationMs: Long,
    positionProvider: () -> Long,
    activeLyricIndex: Int,
    lyrics: ParsedLyrics,
    lyricStyleConfig: LyricStyleConfig,
    settings: AppSettings,
    useVerticalCjk: Boolean,
    isPhoneImmersive: Boolean,
    isQueueOpen: Boolean,
    onQueueOpenChange: (Boolean) -> Unit,
    queueBackProgress: Float = 0f,
    queue: List<Track>,
    playOrderIndices: List<Int>,
    currentIndex: Int,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSelectQueueIndex: (Int) -> Unit,
    onSelectArcQueueIndex: (Int) -> Unit = onSelectQueueIndex,
    onDismiss: () -> Unit,
    onSeek: (Long) -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    sleepTimerState: SleepTimerState = SleepTimerState(),
    onStartSleepTimer: (Int) -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    coverMorphState: OrientationCoverMorphState? = null,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val effectiveLyricOffsetMs = settings.effectiveLyricOffsetMs(track.uri.toString())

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
    val cutoutBottomDp = cutoutBottomDpVal.dp
    val hasStartCutout = (if (isRtl) cutoutRightDpVal else cutoutLeftDpVal) > 0.5f
    val showAmbientStatus = isPhoneImmersive && settings.landscapeImmersiveStatusInfoEnabled
    val horizontalPadding = PaddingValues(
        start = (if (isRtl) insets.rightDp else insets.leftDp).dp,
        end = (if (isRtl) insets.leftDp else insets.rightDp).dp
    )
    val safeTop = insets.topDp.dp
    val safeBottom = insets.bottomDp.dp
    val coverTopPad = (safeTop - 6.dp).coerceAtLeast(if (showAmbientStatus) cutoutTopDp + 20.dp else cutoutTopDp + 10.dp)
    val coverBottomPad = (safeBottom - 6.dp).coerceAtLeast(cutoutBottomDp + 10.dp)
    val queueTopPad = (safeTop - 6.dp).coerceAtLeast(if (showAmbientStatus) cutoutTopDp + 22.dp else cutoutTopDp + 10.dp)
    val queueBottomPad = (safeBottom - 10.dp).coerceAtLeast(cutoutBottomDp + 8.dp)
    val lyricsTopPad = (safeTop - 6.dp).coerceAtLeast(if (showAmbientStatus) cutoutTopDp + 24.dp else cutoutTopDp + 10.dp)
    val lyricsBottomPad = (safeBottom - 10.dp).coerceAtLeast(cutoutBottomDp + 8.dp)
    val leftSafeMarginPx = with(density) { ((if (isRtl) insets.rightDp else insets.leftDp).dp + 14.dp).toPx() }

    val displayIndices = remember(queue.size, playOrderIndices) {
        if (playOrderIndices.size == queue.size) playOrderIndices else queue.indices.toList()
    }
    val activeDisplayPos = remember(displayIndices, currentIndex) {
        displayIndices.indexOf(currentIndex).coerceAtLeast(0)
    }

    val scrubberState = rememberVerticalScrubberArcState(
        trackId = track.id,
        effectiveLyricOffsetMs = effectiveLyricOffsetMs,
        isPlaying = isPlaying,
        isVisible = isVisible,
        positionMs = positionMs,
        durationMs = durationMs,
        positionProvider = positionProvider,
        activeLyricIndex = activeLyricIndex,
        lyrics = lyrics,
        displayIndices = displayIndices,
        activeDisplayPos = activeDisplayPos,
        currentIndex = currentIndex,
        onSeek = onSeek,
        onTogglePlayPause = onTogglePlayPause,
        onSelectArcQueueIndex = onSelectArcQueueIndex
    )

    val sleepTimerGestureState = rememberSleepTimerLandscapeGestureState()
    val supportArcBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val combinedBackdropBlurDp = maxOf(
        scrubberState.arcBackdropBlurDp,
        sleepTimerGestureState.backdropBlurDp
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                scrubberState.onRootPositioned(
                    origin = coords.positionInWindow(),
                    widthPx = coords.size.width.toFloat(),
                    heightPx = coords.size.height.toFloat()
                )
                sleepTimerGestureState.updateRootWidth(coords.size.width.toFloat())
            }
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (supportArcBlur && combinedBackdropBlurDp > 0.2.dp) {
                        Modifier.blur(combinedBackdropBlurDp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                    } else {
                        Modifier
                    }
                )
                .padding(horizontalPadding)
        ) {
            val maxLeftPaneWidth = (maxWidth * 0.33f).coerceIn(228.dp, 372.dp)
            val availableH = (maxHeight - safeTop - safeBottom).coerceAtLeast(180.dp)
            val isShort = availableH < 460.dp
            val coverStartPad = if (hasStartCutout) {
                if (isShort) 12.dp else 20.dp
            } else {
                if (isShort) 18.dp else 26.dp
            }
            val coverEndPad = if (isShort) 18.dp else 24.dp
            val coverInnerVert = if (isShort) 8.dp else 14.dp
            val coverAvailH = (maxHeight - coverTopPad - coverBottomPad - coverInnerVert * 2).coerceAtLeast(160.dp)
            val coverSize = minOf(
                maxLeftPaneWidth - coverStartPad - coverEndPad,
                coverAvailH * (if (isShort) 0.58f else 0.52f)
            ).coerceIn(140.dp, 320.dp)
            val minLeftPaneWidth = (if (isShort) 212.dp else 240.dp).coerceAtMost(maxLeftPaneWidth)
            val leftPaneWidth = (coverStartPad + coverSize + coverEndPad)
                .coerceIn(minLeftPaneWidth, maxLeftPaneWidth)

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LandscapeVerticalLeftPane(
                    track = track,
                    isPlaying = isPlaying,
                    isQueueOpen = isQueueOpen,
                    onQueueOpenChange = onQueueOpenChange,
                    queueBackProgress = queueBackProgress,
                    queue = queue,
                    playOrderIndices = playOrderIndices,
                    currentIndex = currentIndex,
                    shuffleEnabled = shuffleEnabled,
                    repeatMode = repeatMode,
                    onToggleShuffle = onToggleShuffle,
                    onCycleRepeat = onCycleRepeat,
                    onSelectQueueIndex = onSelectQueueIndex,
                    onPrevious = onPrevious,
                    onTogglePlayPause = onTogglePlayPause,
                    onNext = onNext,
                    leftPaneWidth = leftPaneWidth,
                    coverSize = coverSize,
                    coverStartPad = coverStartPad,
                    coverEndPad = coverEndPad,
                    coverTopPad = coverTopPad,
                    coverBottomPad = coverBottomPad,
                    coverInnerVert = coverInnerVert,
                    queueTopPad = queueTopPad,
                    queueBottomPad = queueBottomPad,
                    isShort = isShort,
                    sleepTimerState = sleepTimerState,
                    isSleepTimerWinding = sleepTimerGestureState.isActive,
                    sleepTimerRecoilPulse = sleepTimerGestureState.recoilPulse,
                    rootWindowOrigin = scrubberState.rootWindowOrigin,
                    onSleepTimerStart = { coverRect, fingerInRoot ->
                        sleepTimerGestureState.handleStart(
                            coverRect = coverRect,
                            fingerInRoot = fingerInRoot,
                            hapticEnabled = hapticEnabled,
                            view = view
                        )
                    },
                    onSleepTimerMove = { fingerInRoot ->
                        sleepTimerGestureState.handleMove(
                            fingerInRoot = fingerInRoot,
                            hapticEnabled = hapticEnabled,
                            view = view
                        )
                    },
                    onSleepTimerEnd = {
                        sleepTimerGestureState.handleEnd(
                            hapticEnabled = hapticEnabled,
                            view = view,
                            onStartSleepTimer = onStartSleepTimer,
                            onCancelSleepTimer = onCancelSleepTimer
                        )
                    },
                    onSleepTimerCancel = sleepTimerGestureState::handleCancel,
                    coverMorphState = coverMorphState
                )

                // CENTER-RIGHT: Persistent Lyrics (Vertical CJK or Horizontal fallback)
                AnimatedContent(
                    targetState = useVerticalCjk,
                    transitionSpec = {
                        fadeIn(tween(260, easing = FastOutSlowInEasing)) togetherWith
                            fadeOut(tween(180, easing = FastOutSlowInEasing))
                    },
                    label = "pure_land_lyric_mode",
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(
                            start = if (useVerticalCjk) 4.dp else 8.dp,
                            end = 6.dp,
                            top = lyricsTopPad + 2.dp,
                            bottom = lyricsBottomPad + 2.dp
                        )
                ) { vertical ->
                    if (vertical) {
                        VerticalLyricView(
                            lyrics = lyrics,
                            activeLyricIndex = activeLyricIndex,
                            positionMs = positionMs,
                            scrubPreviewPositionMs = scrubberState.activePreviewMs,
                            positionProvider = positionProvider,
                            lyricTimeOffsetMs = effectiveLyricOffsetMs,
                            isPlaying = isPlaying,
                            isVisible = isVisible,
                            config = lyricStyleConfig,
                            contentAlphaProvider = { coverMorphState?.contentRevealAlpha ?: 1f },
                            onSeekLine = { target ->
                                scrubberState.clearPendingSeek()
                                onSeek(target)
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        LyricView(
                            lyrics = lyrics,
                            activeLyricIndex = activeLyricIndex,
                            positionMs = positionMs,
                            scrubPreviewPositionMs = scrubberState.activePreviewMs,
                            positionProvider = positionProvider,
                            lyricTimeOffsetMs = effectiveLyricOffsetMs,
                            isPlaying = isPlaying,
                            isVisible = isVisible,
                            config = lyricStyleConfig,
                            compactHeight = false,
                            contentAlphaProvider = { coverMorphState?.contentRevealAlpha ?: 1f },
                            onSeekLine = { target ->
                                scrubberState.clearPendingSeek()
                                onSeek(target)
                            },
                            onBackgroundTap = {},
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp)
                        )
                    }
                }

                // FAR RIGHT: Minimal Vertical Progress Scrubber
                val scrubberOuterPad = (if (isShort) 14.dp else 26.dp) - 4.dp
                VerticalProgressScrubber(
                    displayFraction = scrubberState.displayFraction,
                    currentAnchorFraction = scrubberState.currentAnchorFraction,
                    isPlaying = isPlaying,
                    isDragging = scrubberState.isSeeking,
                    isArmed = scrubberState.isScrubberArmed,
                    hideStraightRail = scrubberState.hideStraightRail,
                    isSnappedToCurrent = scrubberState.isSnappedToCurrent,
                    rootWindowOrigin = scrubberState.rootWindowOrigin,
                    onScrubberPositioned = scrubberState::onScrubberPositioned,
                    onQuickTap = scrubberState::handleQuickTap,
                    onArmStart = scrubberState::handleArmStart,
                    onArmEnd = scrubberState::handleArmEnd,
                    onArcStart = scrubberState::handleArcStart,
                    onArcMove = scrubberState::handleArcMove,
                    onArcEnd = scrubberState::handleArcEnd,
                    onArcCancel = scrubberState::resetArcState,
                    onDragStart = scrubberState::handleDragStart,
                    onDragMove = scrubberState::handleDragMove,
                    onDragEnd = scrubberState::handleDragEnd,
                    onDragCancel = scrubberState::handleDragCancel,
                    coverMorphState = coverMorphState,
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(
                            end = 10.dp,
                            top = safeTop + scrubberOuterPad,
                            bottom = safeBottom + scrubberOuterPad
                        )
                )
            }
        }

        // Layer 1.5: Circular-arc scrubber & outer curved queue wheel (crisp above the blurred lyrics layer)
        VerticalScrubberArcOverlay(
            isArcActive = scrubberState.isArcPickerOpen,
            isCancelZone = scrubberState.isArcCancelZone,
            bendProgress = scrubberState.arcBendProgress,
            wheelReveal = scrubberState.arcWheelReveal,
            displayFraction = scrubberState.displayFraction,
            railXInRoot = scrubberState.railCenterXInRoot,
            railTopYInRoot = scrubberState.railTopYInRoot,
            railBottomYInRoot = scrubberState.railBottomYInRoot,
            maxBulgePx = scrubberState.maxBulgePx,
            scrollPos = scrubberState.arcScrollPos,
            selectedDisplayPos = scrubberState.arcSelectedDisplayPos,
            itemArcPitchPx = scrubberState.arcItemPitchPx,
            fingerAngleRad = scrubberState.arcFingerAngleRad,
            normalizedThumbPos = scrubberState.arcNormalizedThumbPos,
            queue = queue,
            displayIndices = displayIndices,
            currentIndex = currentIndex,
            leftSafeMarginPx = leftSafeMarginPx
        )

        // Layer 1.6: Tension-ribbon & watch-crown ruler overlay for long-press cover sleep timer
        SleepTimerLandscapeOverlay(state = sleepTimerGestureState)

        // Layer 2: Optional fullscreen ambient time & battery overlay (optically level with top pill)
        ImmersiveStatusOverlay(
            visible = showAmbientStatus,
            dimmed = scrubberState.isSeeking || scrubberState.isArcPickerOpen || sleepTimerGestureState.isActive,
            topPillOffsetDp = insets.topPillOffsetDp.dp,
            cutoutTopDp = cutoutTopDp,
            startPaddingDp = insets.topStatusStartDp.dp,
            endPaddingDp = insets.topStatusEndDp.dp,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // Layer 3: Subtle top-center dismiss handle overlay (exact physical horizontal center)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = cutoutTopDp)
                .width(160.dp)
                .height(34.dp)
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
                    .width(34.dp)
                    .height(3.5.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0x4DFFFFFF))
            )
        }
    }
}
