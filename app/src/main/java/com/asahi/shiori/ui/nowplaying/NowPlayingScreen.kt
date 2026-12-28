package com.asahi.shiori.ui.nowplaying

import android.os.Build
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.lyrics.model.VerticalLyricHelper
import com.asahi.shiori.ui.components.CoverQuality
import com.asahi.shiori.ui.components.FlamingoCoverImage
import com.asahi.shiori.ui.components.effects.FloatingLightBackground
import com.asahi.shiori.ui.lyrics.LyricStyleConfig
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class NowPlayingPage {
    ALBUM,
    LYRIC,
    QUEUE
}

@Composable
fun NowPlayingScreen(
    isVisible: Boolean,
    onDismiss: () -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    viewModel: NowPlayingViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val playbackState by viewModel.playbackState.collectAsState()
    val positionMs by viewModel.positionMs.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val favoriteUris by viewModel.favoriteUris.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val volumeFraction by viewModel.volumeFraction.collectAsState()
    val activeOutputDevice by viewModel.activeOutputDevice.collectAsState()
    val sleepTimerState by viewModel.sleepTimerState.collectAsState()
    val currentTrack = playbackState.currentTrack ?: return
    val isFavorite = favoriteUris.contains(currentTrack.uri.toString())
    val effectiveLyricOffsetMs = settings.effectiveLyricOffsetMs(currentTrack.uri.toString())

    DisposableEffect(Unit) {
        viewModel.startOutputObserving()
        onDispose { viewModel.stopOutputObserving() }
    }

    var currentPage by rememberSaveable { mutableStateOf(NowPlayingPage.ALBUM) }
    var isLandscapeQueueOpen by rememberSaveable { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var suppressMoreBackdropBlur by remember { mutableStateOf(false) }
    var showLyricControls by remember { mutableStateOf(true) }
    var isDraggingControl by remember { mutableStateOf(false) }
    var isVocalSliderExpanded by remember { mutableStateOf(false) }
    var isLyricUserScrolling by remember { mutableStateOf(false) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val scope = rememberCoroutineScope()
    val backCancelSpring = remember { spring<Float>(dampingRatio = 0.82f, stiffness = 420f) }
    val subPageBackAnim = remember { Animatable(0f) }
    var subPageBackDirection by remember { mutableFloatStateOf(1f) }
    val landscapeQueueBackAnim = remember { Animatable(0f) }

    LaunchedEffect(isVisible) {
        if (!isVisible) {
            showMoreSheet = false
            suppressMoreBackdropBlur = false
            isLandscapeQueueOpen = false
            isVocalSliderExpanded = false
            subPageBackAnim.snapTo(0f)
            landscapeQueueBackAnim.snapTo(0f)
            if (settings.vocalSeparationActive) {
                viewModel.setVocalActive(false)
            }
        }
    }

    val view = LocalView.current
    val windowMetrics = LocalWindowMetrics.current
    val isPureLandscape = windowMetrics.useTwoPaneNowPlaying && settings.landscapeVerticalLyricsEnabled
    val isPhoneImmersive = shouldHideLandscapeSystemBars(
        isNowPlayingExpanded = isVisible,
        isLandscape = windowMetrics.isLandscape,
        isTablet = windowMetrics.isTablet,
        immersiveEnabled = settings.landscapePhoneImmersiveEnabled
    )

    val coverMorphState = remember { OrientationCoverMorphState() }
    coverMorphState.syncOrientation(
        isVisible = isVisible,
        isLandscape = windowMetrics.isLandscape,
        displayRotation = currentDisplayRotation(view)
    )

    fun markInteraction() {
        lastInteractionMs = System.currentTimeMillis()
        showLyricControls = true
    }

    var lastTwoPane by remember { mutableStateOf(windowMetrics.useTwoPaneNowPlaying) }
    val rotatingLandscapeToPortrait = lastTwoPane && !windowMetrics.useTwoPaneNowPlaying && isVisible
    val effectivePage = if (rotatingLandscapeToPortrait &&
        (settings.landscapeVerticalLyricsEnabled || currentPage != NowPlayingPage.QUEUE)
    ) {
        NowPlayingPage.LYRIC
    } else {
        currentPage
    }
    val effectiveShowLyricControls = if (rotatingLandscapeToPortrait) true else showLyricControls
    SideEffect {
        if (lastTwoPane != windowMetrics.useTwoPaneNowPlaying) {
            lastTwoPane = windowMetrics.useTwoPaneNowPlaying
            if (effectivePage != currentPage) {
                currentPage = effectivePage
                markInteraction()
            } else if (rotatingLandscapeToPortrait) {
                markInteraction()
            }
        }
    }

    // Return from Lyric/Queue back to Album first with live predictive back preview (portrait / standard landscape)
    if (isVisible && !showMoreSheet && !isPureLandscape && effectivePage != NowPlayingPage.ALBUM) {
        PredictiveBackHandler(enabled = true) { progressFlow ->
            try {
                progressFlow.collect { event ->
                    val rawP = event.progress.coerceIn(0f, 1f)
                    val curvedP = 1f - (1f - rawP) * (1f - rawP)
                    subPageBackDirection = if (event.swipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                    subPageBackAnim.snapTo(curvedP)
                }
                subPageBackAnim.snapTo(0f)
                currentPage = NowPlayingPage.ALBUM
                markInteraction()
            } catch (_: CancellationException) {
                scope.launch {
                    subPageBackAnim.animateTo(0f, backCancelSpring)
                }
            }
        }
    }

    // In pure gesture landscape mode, Back scrubs the left-pane queue closed before dismissing NowPlaying
    if (isVisible && !showMoreSheet && isPureLandscape && isLandscapeQueueOpen) {
        PredictiveBackHandler(enabled = true) { progressFlow ->
            try {
                progressFlow.collect { event ->
                    val rawP = event.progress.coerceIn(0f, 1f)
                    val curvedP = 1f - (1f - rawP) * (1f - rawP)
                    landscapeQueueBackAnim.snapTo(curvedP)
                }
                isLandscapeQueueOpen = false
                landscapeQueueBackAnim.snapTo(0f)
            } catch (_: CancellationException) {
                scope.launch {
                    landscapeQueueBackAnim.animateTo(0f, backCancelSpring)
                }
            }
        }
    }

    // Auto-hide controls after 2.8s on Lyric page when idle
    LaunchedEffect(
        isVisible,
        effectivePage,
        effectiveShowLyricControls,
        lastInteractionMs,
        isDraggingControl,
        isLyricUserScrolling,
        showMoreSheet,
        isVocalSliderExpanded
    ) {
        if (isVisible &&
            effectivePage == NowPlayingPage.LYRIC &&
            effectiveShowLyricControls &&
            !isDraggingControl &&
            !isLyricUserScrolling &&
            !showMoreSheet &&
            !isVocalSliderExpanded
        ) {
            delay(2800L)
            showLyricControls = false
        }
    }

    val backdropBlurDp by animateDpAsState(
        targetValue = if (showMoreSheet && !suppressMoreBackdropBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 14.dp else 0.dp,
        animationSpec = tween(220),
        label = "more_sheet_backdrop_blur"
    )

    val bottomFadeProgress by animateFloatAsState(
        targetValue = if (effectiveShowLyricControls) 0f else 1f,
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "lyric_bottom_fade_progress"
    )

    val lyricPageAlpha by animateFloatAsState(
        targetValue = if (effectivePage == NowPlayingPage.LYRIC) 1f else 0f,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "lyric_persistent_layer_alpha"
    )

    val isOrientationTransitioning = coverMorphState.isTransitioning
    val lyricStyleConfig = remember(settings, isOrientationTransitioning) {
        LyricStyleConfig(
            fontSizeSp = settings.lyricFontSizeSp,
            weight = settings.lyricWeight,
            lineBalance = settings.lyricLineBalance,
            showFurigana = settings.lyricFuriganaEnabled,
            showTranslation = settings.nowPlayingTranslation,
            blurEnabled = settings.lyricBlurEffect && !isOrientationTransitioning
        )
    }

    val useFullStaticCover = !isPureLandscape && settings.fullScreenStaticCover && effectivePage == NowPlayingPage.ALBUM
    val portraitProgressHidden = !windowMetrics.useTwoPaneNowPlaying &&
        effectivePage == NowPlayingPage.LYRIC &&
        !effectiveShowLyricControls
    SideEffect {
        if (useFullStaticCover || (isPureLandscape && isLandscapeQueueOpen)) {
            coverMorphState.clearAnchor()
        }
        if (portraitProgressHidden) {
            coverMorphState.clearProgressAnchor()
        }
    }
    val verticalEligible = remember(playbackState.lyrics) {
        VerticalLyricHelper.isCjkVerticalEligible(playbackState.lyrics)
    }
    val landscapeMode = resolveLandscapeLayoutMode(
        pureModeEnabled = settings.landscapeVerticalLyricsEnabled,
        verticalCjkEnabled = settings.landscapeVerticalCjkEnabled,
        verticalEligible = verticalEligible
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Main sheet layer (gently blurred when More sheet is open on API 31+)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coverMorphState.rootCoords = it }
                .then(
                    if (backdropBlurDp > 0.1.dp) {
                        Modifier.blur(backdropBlurDp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                    } else {
                        Modifier
                    }
                )
        ) {
            // Smooth crossfade between static full-screen cover and dynamic floating light background
            Crossfade(
                targetState = useFullStaticCover,
                animationSpec = tween(320, easing = FastOutSlowInEasing),
                label = "nowplaying_bg_crossfade",
                modifier = Modifier.fillMaxSize()
            ) { staticCover ->
                if (staticCover) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        FlamingoCoverImage(
                            uri = currentTrack.artworkUri,
                            cornerRadius = 0.dp,
                            quality = CoverQuality.FULL,
                            showHairlineBorder = false,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.Black.copy(alpha = 0.25f),
                                        0.45f to Color.Transparent,
                                        0.72f to Color.Black.copy(alpha = 0.58f),
                                        1f to Color.Black.copy(alpha = 0.88f)
                                    )
                                )
                        )
                    }
                } else {
                    FloatingLightBackground(
                        artworkUri = currentTrack.artworkUri,
                        isPlaying = playbackState.isPlaying && !isOrientationTransitioning,
                        isLyricPage = isPureLandscape || effectivePage == NowPlayingPage.LYRIC,
                        isVisible = isVisible,
                        settings = settings,
                        audioLevelProvider = viewModel::liveAudioLevel,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                if (windowMetrics.useTwoPaneNowPlaying) {
                    AnimatedContent(
                        targetState = isPureLandscape,
                        transitionSpec = {
                            fadeIn(tween(260, easing = FastOutSlowInEasing)) togetherWith
                                fadeOut(tween(200, easing = FastOutSlowInEasing))
                        },
                        label = "landscape_pure_mode_transition",
                        modifier = Modifier.fillMaxSize()
                    ) { pure ->
                        if (pure) {
                            NowPlayingVerticalLyricLayout(
                                track = currentTrack,
                                isPlaying = playbackState.isPlaying,
                                isVisible = isVisible,
                                positionMs = positionMs,
                                durationMs = playbackState.durationMs,
                                positionProvider = viewModel::currentPositionMs,
                                activeLyricIndex = playbackState.activeLyricIndex,
                                lyrics = playbackState.lyrics,
                                lyricStyleConfig = lyricStyleConfig,
                                settings = settings,
                                useVerticalCjk = landscapeMode == LandscapeLayoutMode.PURE_VERTICAL_CJK,
                                isPhoneImmersive = isPhoneImmersive,
                                isQueueOpen = isLandscapeQueueOpen,
                                onQueueOpenChange = { isLandscapeQueueOpen = it },
                                queueBackProgress = landscapeQueueBackAnim.value,
                                queue = playbackState.queue,
                                playOrderIndices = playbackState.playOrderIndices,
                                currentIndex = playbackState.currentIndex,
                                shuffleEnabled = playbackState.shuffleEnabled,
                                repeatMode = playbackState.repeatMode,
                                onToggleShuffle = viewModel::toggleShuffle,
                                onCycleRepeat = viewModel::cycleRepeatMode,
                                onSelectQueueIndex = viewModel::playAtIndex,
                                onSelectArcQueueIndex = viewModel::seekToQueueIndex,
                                onDismiss = onDismiss,
                                onSeek = viewModel::seekTo,
                                onPrevious = viewModel::seekToPrevious,
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onNext = viewModel::seekToNext,
                                onDragStart = onDragStart,
                                onDragDelta = onDragDelta,
                                onDragEnd = onDragEnd,
                                sleepTimerState = sleepTimerState,
                                onStartSleepTimer = viewModel::startSleepTimer,
                                onCancelSleepTimer = viewModel::cancelSleepTimer,
                                coverMorphState = coverMorphState,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            NowPlayingLandscapeLayout(
                                track = currentTrack,
                                currentPage = effectivePage,
                                isPlaying = playbackState.isPlaying,
                                isVisible = isVisible,
                                isFavorite = isFavorite,
                                positionMs = positionMs,
                                durationMs = playbackState.durationMs,
                                positionProvider = viewModel::currentPositionMs,
                                activeLyricIndex = playbackState.activeLyricIndex,
                                lyrics = playbackState.lyrics,
                                lyricStyleConfig = lyricStyleConfig,
                                audioQuality = playbackState.audioQuality,
                                settings = settings,
                                queue = playbackState.queue,
                                playOrderIndices = playbackState.playOrderIndices,
                                currentIndex = playbackState.currentIndex,
                                shuffleEnabled = playbackState.shuffleEnabled,
                                repeatMode = playbackState.repeatMode,
                                volumeFraction = volumeFraction,
                                activeOutputDevice = activeOutputDevice,
                                onDismiss = onDismiss,
                                onToggleFavorite = { viewModel.toggleFavorite(currentTrack.uri.toString()) },
                                onMoreClick = { showMoreSheet = true },
                                onSeek = viewModel::seekTo,
                                onPrevious = viewModel::seekToPrevious,
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onNext = viewModel::seekToNext,
                                onToggleTranslation = viewModel::toggleTranslation,
                                onToggleFurigana = viewModel::toggleFurigana,
                                onSetVocalActive = viewModel::setVocalActive,
                                onVocalStrengthLive = viewModel::setVocalStrengthLive,
                                onCommitVocalStrength = viewModel::commitVocalStrength,
                                onVolumeChange = viewModel::setVolumeFraction,
                                onOpenOutputSwitcher = viewModel::openSystemOutputSwitcher,
                                onToggleLyricPage = {
                                    currentPage = if (currentPage == NowPlayingPage.LYRIC) {
                                        NowPlayingPage.ALBUM
                                    } else {
                                        NowPlayingPage.LYRIC
                                    }
                                    markInteraction()
                                },
                                onToggleQueuePage = {
                                    currentPage = if (currentPage == NowPlayingPage.QUEUE) {
                                        NowPlayingPage.ALBUM
                                    } else {
                                        NowPlayingPage.QUEUE
                                    }
                                    markInteraction()
                                },
                                onToggleShuffle = viewModel::toggleShuffle,
                                onCycleRepeat = viewModel::cycleRepeatMode,
                                onSelectQueueIndex = viewModel::playAtIndex,
                                useAlbumShowcase = false,
                                isPhoneImmersive = isPhoneImmersive,
                                onDragStart = onDragStart,
                                onDragDelta = onDragDelta,
                                onDragEnd = onDragEnd,
                                coverMorphState = coverMorphState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val backP = subPageBackAnim.value
                                        if (effectivePage != NowPlayingPage.ALBUM && backP > 0f) {
                                            val s = 1f - backP * 0.06f
                                            scaleX = s
                                            scaleY = s
                                            translationX = subPageBackDirection * backP * 18.dp.toPx()
                                            alpha = 1f - backP * 0.42f
                                        }
                                    }
                            )
                        }
                    }
                } else {
                    NowPlayingPortraitLayout(
                        isTablet = windowMetrics.isTablet,
                        isVisible = isVisible,
                        currentTrack = currentTrack,
                        playbackState = playbackState,
                        positionMs = positionMs,
                        positionProvider = viewModel::currentPositionMs,
                        settings = settings,
                        isFavorite = isFavorite,
                        effectiveLyricOffsetMs = effectiveLyricOffsetMs,
                        lyricStyleConfig = lyricStyleConfig,
                        volumeFraction = volumeFraction,
                        activeOutputDevice = activeOutputDevice,
                        currentPage = effectivePage,
                        onPageChange = { currentPage = it },
                        showLyricControls = effectiveShowLyricControls,
                        onShowLyricControlsChange = { showLyricControls = it },
                        bottomFadeProgress = bottomFadeProgress,
                        lyricPageAlpha = lyricPageAlpha,
                        subPageBackProgress = subPageBackAnim.value,
                        subPageBackDirection = subPageBackDirection,
                        onMarkInteraction = ::markInteraction,
                        onTouchLastInteraction = { lastInteractionMs = System.currentTimeMillis() },
                        onLyricUserScrollingChanged = { isLyricUserScrolling = it },
                        onDragControlStateChange = { isDraggingControl = it },
                        onToggleFavorite = { viewModel.toggleFavorite(currentTrack.uri.toString()) },
                        onMoreClick = { showMoreSheet = true },
                        onSeek = viewModel::seekTo,
                        onPrevious = viewModel::seekToPrevious,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onNext = viewModel::seekToNext,
                        onToggleTranslation = viewModel::toggleTranslation,
                        onToggleFurigana = viewModel::toggleFurigana,
                        onSetVocalActive = viewModel::setVocalActive,
                        onVocalStrengthLive = viewModel::setVocalStrengthLive,
                        onCommitVocalStrength = viewModel::commitVocalStrength,
                        onVocalExpandedChange = { isVocalSliderExpanded = it },
                        onVolumeChange = viewModel::setVolumeFraction,
                        onOpenOutputSwitcher = viewModel::openSystemOutputSwitcher,
                        onToggleShuffle = viewModel::toggleShuffle,
                        onCycleRepeat = viewModel::cycleRepeatMode,
                        onSelectQueueIndex = viewModel::playAtIndex,
                        onDismiss = onDismiss,
                        onDragStart = onDragStart,
                        onDragDelta = onDragDelta,
                        onDragEnd = onDragEnd,
                        coverMorphState = coverMorphState
                    )
                }
            }

            OrientationCoverFlightOverlay(
                artworkUri = currentTrack.artworkUri,
                progressFractionProvider = {
                    val d = playbackState.durationMs.coerceAtLeast(1L)
                    (viewModel.currentPositionMs().toFloat() / d.toFloat()).coerceIn(0f, 1f)
                },
                morphState = coverMorphState,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Glass More sheet overlay
        NowPlayingMoreSheet(
            visible = showMoreSheet,
            isTopAnchor = effectivePage != NowPlayingPage.ALBUM,
            track = currentTrack,
            isFavorite = isFavorite,
            playlists = playlists,
            lyricTimeOffsetMs = effectiveLyricOffsetMs,
            sleepTimerState = sleepTimerState,
            onToggleFavorite = { viewModel.toggleFavorite(currentTrack.uri.toString()) },
            onAddToPlaylist = { playlistId ->
                viewModel.addTrackToPlaylist(playlistId, currentTrack.uri.toString())
            },
            onAdjustLyricOffset = { delta -> viewModel.adjustLyricOffset(currentTrack.uri.toString(), delta) },
            onResetLyricOffset = { viewModel.resetLyricOffset(currentTrack.uri.toString()) },
            onStartSleepTimer = viewModel::startSleepTimer,
            onCancelSleepTimer = viewModel::cancelSleepTimer,
            onSaveCover = { callback -> viewModel.saveCoverWithFeedback(currentTrack, callback) },
            onShare = { title -> viewModel.shareTrack(currentTrack, title) },
            onCopy = viewModel::copyToClipboard,
            onLoadTagDetails = { viewModel.loadTrackTagDetails(context, currentTrack) },
            onSuppressBackdropBlurChange = { suppressMoreBackdropBlur = it },
            onDismiss = { showMoreSheet = false }
        )
    }
}

@Composable
internal fun Modifier.windowVerticalDismissDrag(
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: (Float) -> Unit
): Modifier {
    val curStart by rememberUpdatedState(onDragStart)
    val curDelta by rememberUpdatedState(onDragDelta)
    val curEnd by rememberUpdatedState(onDragEnd)
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    return this
        .onGloballyPositioned { coords = it }
        .pointerInput(Unit) {
            val touchSlop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val downWinY = coords?.takeIf { it.isAttached }?.localToWindow(down.position)?.y
                    ?: down.position.y
                var lastWinY = downWinY
                var dragging = false
                var completed = false
                val tracker = VelocityTracker()
                tracker.addPosition(down.uptimeMillis, Offset(0f, downWinY))

                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull()
                            ?: break
                        val curWinY = coords?.takeIf { it.isAttached }?.localToWindow(change.position)?.y
                            ?: change.position.y

                        if (change.changedToUpIgnoreConsumed()) {
                            if (dragging) {
                                change.consume()
                                completed = true
                                curEnd(tracker.calculateVelocity().y)
                            }
                            break
                        }

                        if (change.isConsumed && !dragging) {
                            break
                        }

                        val totalDy = curWinY - downWinY
                        val totalDx = abs(change.position.x - down.position.x)
                        if (!dragging && totalDy > touchSlop && totalDy > totalDx) {
                            dragging = true
                            curStart()
                        }

                        if (dragging) {
                            change.consume()
                            val dy = curWinY - lastWinY
                            tracker.addPosition(change.uptimeMillis, Offset(0f, curWinY))
                            if (dy != 0f) {
                                curDelta(dy)
                            }
                        }
                        lastWinY = curWinY
                    }
                } finally {
                    if (dragging && !completed) {
                        curEnd(0f)
                    }
                }
            }
        }
}
