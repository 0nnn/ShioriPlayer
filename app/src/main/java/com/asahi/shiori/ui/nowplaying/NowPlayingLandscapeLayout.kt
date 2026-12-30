package com.asahi.shiori.ui.nowplaying

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.asahi.shiori.domain.adapter.toMediaTrack
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.AudioQuality
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.lyrics.model.ParsedLyrics
import com.asahi.shiori.playback.RepeatMode
import com.asahi.shiori.ui.lyrics.LyricStyleConfig

/**
 * Thin Android wrapper feeding platform [WindowInsets], [ImmersiveStatusOverlay],
 * [windowVerticalDismissDrag], and [OrientationCoverMorphState] anchors into the single-source
 * `:shared-ui` [NowPlayingLandscapeLayout].
 */
@OptIn(ExperimentalLayoutApi::class)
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

    val mediaTrack = remember(track) { track.toMediaTrack() }
    val mediaQueue = remember(queue) { queue.map { it.toMediaTrack() } }
    val dismissDrag = Modifier.windowVerticalDismissDrag(
        onDragStart = onDragStart,
        onDragDelta = onDragDelta,
        onDragEnd = onDragEnd
    )

    NowPlayingLandscapeLayout(
        track = mediaTrack,
        currentPage = currentPage,
        isPlaying = isPlaying,
        isVisible = isVisible,
        isFavorite = isFavorite,
        positionMs = positionMs,
        durationMs = durationMs,
        positionProvider = positionProvider,
        activeLyricIndex = activeLyricIndex,
        lyrics = lyrics,
        lyricStyleConfig = lyricStyleConfig,
        audioQuality = audioQuality,
        settings = settings,
        queue = mediaQueue,
        playOrderIndices = playOrderIndices,
        currentIndex = currentIndex,
        shuffleEnabled = shuffleEnabled,
        repeatMode = RepeatMode.fromCode(repeatMode),
        volumeFraction = volumeFraction,
        activeOutputDevice = activeOutputDevice,
        onDismiss = onDismiss,
        onToggleFavorite = onToggleFavorite,
        onMoreClick = onMoreClick,
        onSeek = onSeek,
        onPrevious = onPrevious,
        onTogglePlayPause = onTogglePlayPause,
        onNext = onNext,
        onToggleTranslation = onToggleTranslation,
        onToggleFurigana = onToggleFurigana,
        onSetVocalActive = onSetVocalActive,
        onVocalStrengthLive = onVocalStrengthLive,
        onCommitVocalStrength = onCommitVocalStrength,
        onVolumeChange = onVolumeChange,
        onOpenOutputSwitcher = onOpenOutputSwitcher,
        onToggleLyricPage = onToggleLyricPage,
        onToggleQueuePage = onToggleQueuePage,
        onToggleShuffle = onToggleShuffle,
        onCycleRepeat = onCycleRepeat,
        onSelectQueueIndex = onSelectQueueIndex,
        useAlbumShowcase = useAlbumShowcase,
        useVerticalCjk = false,
        showVocalSeparation = true,
        contentPadding = contentPadding,
        showTopDismissPill = true,
        showDesktopTopControls = false,
        cutoutTopDp = cutoutTopDp,
        topPillOffsetDp = insets.topPillOffsetDp.dp,
        dismissDragModifier = dismissDrag,
        sharedCoverModifier = sharedCoverModifier,
        coverAnchorModifier = Modifier.orientationCoverAnchor(
            morphState = coverMorphState,
            cornerRadiusDp = if (useAlbumShowcase) 12.dp else 10.dp,
            isActive = true
        ),
        progressAnchorModifier = Modifier.orientationProgressAnchor(
            morphState = coverMorphState,
            isVertical = false,
            trackAlpha = 0.24f,
            fillAlpha = 0.92f,
            isActive = true
        ),
        contentRevealAlphaProvider = { coverMorphState?.contentRevealAlpha ?: 1f },
        immersiveStatusOverlay = {
            ImmersiveStatusOverlay(
                visible = isPhoneImmersive && settings.landscapeImmersiveStatusInfoEnabled,
                dimmed = false,
                topPillOffsetDp = insets.topPillOffsetDp.dp,
                cutoutTopDp = cutoutTopDp,
                startPaddingDp = insets.topStatusStartDp.dp,
                endPaddingDp = insets.topStatusEndDp.dp,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        },
        modifier = modifier
    )
}
