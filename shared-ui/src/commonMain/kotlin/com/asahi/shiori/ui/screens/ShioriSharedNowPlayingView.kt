package com.asahi.shiori.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.model.AppSettings
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.lyrics.model.VerticalLyricHelper
import com.asahi.shiori.playback.RepeatMode
import com.asahi.shiori.playback.SharedPlaybackState
import com.asahi.shiori.ui.components.FlamingoPillScrubber
import com.asahi.shiori.ui.components.FlamingoSilkScrubber
import com.asahi.shiori.ui.components.ScrubberMath
import com.asahi.shiori.ui.components.ShioriCoverArt
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.components.ShioriQualityBadge
import com.asahi.shiori.ui.components.hairlineBorder
import com.asahi.shiori.ui.lyrics.SharedRubyLyricsView
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.ShioriMotion

private enum class NowPlayingRightTab {
    LYRICS,
    QUEUE
}

/**
 * Shared centered floating MiniPlayer capsule for Samsung DeX, Android Tablets, and Desktop,
 * matching Android's floating MiniPlayerBar with an integrated bottom-edge silk scrubber.
 */
@Composable
fun ShioriFloatingPlayerBar(
    state: SharedPlaybackState,
    positionMs: Long,
    onExpandNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    showVolumeSlider: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    val barShape = remember { FlamingoRoundedCornerShape(18.dp) }
    val borderColor = if (colors.isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.08f)
    val capsuleBg = colors.cardBackground.copy(alpha = if (colors.isDark) 0.90f else 0.94f)

    val safeDuration = state.durationMs.coerceAtLeast(1L)
    val externalFraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    var isSeeking by remember(state.currentTrack?.uri) { mutableStateOf(false) }
    var seekFraction by remember(state.currentTrack?.uri) { mutableFloatStateOf(externalFraction) }
    val displayFraction = if (isSeeking) seekFraction else externalFraction
    val displayPosMs = if (isSeeking) ScrubberMath.positionMsForFraction(seekFraction, safeDuration) else positionMs
    var showVolumePopover by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.widthIn(max = 620.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnimatedVisibility(
            visible = showVolumeSlider && showVolumePopover,
            enter = fadeIn(ShioriMotion.lyricalTween(180)),
            exit = fadeOut(ShioriMotion.lyricalTween(160))
        ) {
            val volShape = remember { FlamingoRoundedCornerShape(14.dp) }
            Row(
                modifier = Modifier
                    .width(220.dp)
                    .shadow(
                        elevation = 12.dp,
                        shape = volShape,
                        spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.50f else 0.14f)
                    )
                    .clip(volShape)
                    .background(capsuleBg, volShape)
                    .hairlineBorder(volShape, color = borderColor)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (state.volume <= 0.01f) ShioriIcons.VolumeOff else ShioriIcons.VolumeUp,
                    contentDescription = strings.volume,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(16.dp)
                )
                FlamingoPillScrubber(
                    fraction = state.volume,
                    enabled = true,
                    onPreviewFraction = onVolumeChange,
                    onSeekCommit = onVolumeChange,
                    restingHeight = 5.dp,
                    activeHeight = 8.dp,
                    touchHeight = 20.dp,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${(state.volume * 100).toInt()}%",
                    fontSize = 11.5.sp,
                    color = colors.textSecondary
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .shadow(
                    elevation = 16.dp,
                    shape = barShape,
                    ambientColor = Color.Black.copy(alpha = if (colors.isDark) 0.45f else 0.10f),
                    spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.55f else 0.14f)
                )
                .clip(barShape)
                .background(capsuleBg, barShape)
                .hairlineBorder(barShape, color = borderColor)
                .clickable(enabled = state.currentTrack != null, onClick = onExpandNowPlaying)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 11.dp, end = 12.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ShioriCoverArt(
                    artworkUri = state.currentTrack?.artworkUri,
                    contentDescription = state.currentTrack?.title,
                    cornerRadius = 10.dp,
                    placeholderIconSize = 20.dp,
                    modifier = Modifier.size(44.dp)
                )

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = state.currentTrack?.title ?: strings.notPlaying,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.15).sp,
                            color = colors.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (state.currentTrack != null) {
                            ShioriQualityBadge(quality = state.audioQuality)
                        }
                    }
                    Text(
                        text = state.currentTrack?.let {
                            if (isSeeking) {
                                "${it.artist} · ${formatSharedDurationMs(displayPosMs)} / ${formatSharedDurationMs(state.durationMs)}"
                            } else {
                                it.artist
                            }
                        } ?: strings.selectSongPrompt,
                        fontSize = 12.5.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    IconButton(onClick = onPrevious, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = ShioriIcons.SkipPrevious,
                            contentDescription = null,
                            tint = colors.onBackground,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = if (state.isPlaying) ShioriIcons.Pause else ShioriIcons.Play,
                            contentDescription = null,
                            tint = colors.onBackground,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    IconButton(onClick = onNext, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = ShioriIcons.SkipNext,
                            contentDescription = null,
                            tint = colors.onBackground,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    if (showVolumeSlider) {
                        IconButton(
                            onClick = { showVolumePopover = !showVolumePopover },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = if (state.volume <= 0.01f) ShioriIcons.VolumeOff else ShioriIcons.VolumeUp,
                                contentDescription = strings.volume,
                                tint = if (showVolumePopover) colors.primary else colors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (state.currentTrack != null && state.durationMs > 0L) {
                FlamingoSilkScrubber(
                    fraction = displayFraction,
                    enabled = true,
                    onDragStateChange = { dragging -> isSeeking = dragging },
                    onPreviewFraction = { frac -> seekFraction = frac },
                    onSeekCommit = { frac ->
                        onSeekTo(ScrubberMath.positionMsForFraction(frac, safeDuration))
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp)
                )
            }
        }
    }
}

/**
 * Shared Immersive Two-Pane Now Playing stage for Desktop and Samsung DeX / Tablets.
 * Features a luminous blurred-artwork ambient backdrop, watercolor cover cross-drift with
 * pause-shrink depth, floating Horizontal / Vertical CJK Ruby lyrics, and an optical
 * rack-focus frosted glass output & volume overlay.
 */
@Composable
fun ShioriSharedNowPlayingView(
    state: SharedPlaybackState,
    positionMs: Long,
    settings: AppSettings,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onCollapse: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSkipToQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onToggleRuby: () -> Unit,
    onToggleTranslation: () -> Unit,
    onToggleVerticalCjk: () -> Unit,
    showVolumeSlider: Boolean = true,
    modifier: Modifier = Modifier
) {
    val strings = LocalShioriStrings.current
    val metrics = LocalWindowMetrics.current
    val useTwoPane = metrics.useTwoPaneNowPlaying || metrics.widthDp >= 780.dp
    var rightTab by remember { mutableStateOf(NowPlayingRightTab.LYRICS) }
    var showOutputCard by remember { mutableStateOf(false) }

    val cjkVerticalEligible = remember(state.lyrics) {
        VerticalLyricHelper.isCjkVerticalEligible(state.lyrics)
    }

    val stageBlur by animateDpAsState(
        targetValue = if (showOutputCard) 18.dp else 0.dp,
        animationSpec = ShioriMotion.lyricalTween(ShioriMotion.CARD_POPUP_DURATION_MS),
        label = "now_playing_rack_focus_blur"
    )
    val stageScale by animateFloatAsState(
        targetValue = if (showOutputCard) 0.97f else 1f,
        animationSpec = ShioriMotion.lyricalTween(ShioriMotion.CARD_POPUP_DURATION_MS),
        label = "now_playing_rack_focus_scale"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF101318))
    ) {
        AmbientArtworkBackdrop(
            artworkUri = state.currentTrack?.artworkUri,
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = stageScale
                    scaleY = stageScale
                }
                .then(if (stageBlur > 0.5.dp) Modifier.blur(stageBlur) else Modifier)
                .padding(horizontal = 32.dp, vertical = 18.dp)
        ) {
            NowPlayingTopHeader(
                collapseLabel = strings.collapseNowPlaying,
                onCollapse = onCollapse
            )

            Spacer(modifier = Modifier.height(14.dp))

            if (useTwoPane) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(40.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NowPlayingLeftStage(
                        state = state,
                        positionMs = positionMs,
                        isFavorite = isFavorite,
                        rightTab = rightTab,
                        outputCardOpen = showOutputCard,
                        onSelectTab = { rightTab = it },
                        onToggleOutputCard = { showOutputCard = !showOutputCard },
                        onToggleFavorite = onToggleFavorite,
                        onTogglePlayPause = onTogglePlayPause,
                        onPrevious = onPrevious,
                        onNext = onNext,
                        onSeekTo = onSeekTo,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat,
                        compact = false,
                        modifier = Modifier
                            .weight(0.44f)
                            .fillMaxHeight()
                    )
                    NowPlayingRightStage(
                        tab = rightTab,
                        state = state,
                        positionMs = positionMs,
                        settings = settings,
                        cjkVerticalEligible = cjkVerticalEligible,
                        onSeekTo = onSeekTo,
                        onSkipToQueueIndex = onSkipToQueueIndex,
                        onRemoveFromQueue = onRemoveFromQueue,
                        onToggleRuby = onToggleRuby,
                        onToggleTranslation = onToggleTranslation,
                        onToggleVerticalCjk = onToggleVerticalCjk,
                        modifier = Modifier
                            .weight(0.56f)
                            .fillMaxHeight()
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    NowPlayingLeftStage(
                        state = state,
                        positionMs = positionMs,
                        isFavorite = isFavorite,
                        rightTab = rightTab,
                        outputCardOpen = showOutputCard,
                        onSelectTab = { rightTab = it },
                        onToggleOutputCard = { showOutputCard = !showOutputCard },
                        onToggleFavorite = onToggleFavorite,
                        onTogglePlayPause = onTogglePlayPause,
                        onPrevious = onPrevious,
                        onNext = onNext,
                        onSeekTo = onSeekTo,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat,
                        compact = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    NowPlayingRightStage(
                        tab = rightTab,
                        state = state,
                        positionMs = positionMs,
                        settings = settings,
                        cjkVerticalEligible = cjkVerticalEligible,
                        onSeekTo = onSeekTo,
                        onSkipToQueueIndex = onSkipToQueueIndex,
                        onRemoveFromQueue = onRemoveFromQueue,
                        onToggleRuby = onToggleRuby,
                        onToggleTranslation = onToggleTranslation,
                        onToggleVerticalCjk = onToggleVerticalCjk,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = showOutputCard,
            enter = fadeIn(ShioriMotion.lyricalTween(300)) +
                scaleIn(ShioriMotion.lyricalTween(ShioriMotion.CARD_POPUP_DURATION_MS), initialScale = 0.93f),
            exit = fadeOut(ShioriMotion.lyricalTween(240)) +
                scaleOut(ShioriMotion.lyricalTween(260), targetScale = 0.95f),
            modifier = Modifier.fillMaxSize()
        ) {
            NowPlayingOutputGlassOverlay(
                volume = state.volume,
                showVolumeSlider = showVolumeSlider,
                onVolumeChange = onVolumeChange,
                onDismiss = { showOutputCard = false }
            )
        }
    }
}

@Composable
private fun AmbientArtworkBackdrop(
    artworkUri: String?,
    modifier: Modifier = Modifier
) {
    val primary = FlamingoTheme.colors.primary
    val fallbackGlow = remember(primary) {
        Brush.radialGradient(
            colors = listOf(
                primary.copy(alpha = 0.28f),
                Color(0xFF151924).copy(alpha = 0.85f),
                Color(0xFF0A0C11)
            )
        )
    }
    val scrim = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF0B0E14).copy(alpha = 0.42f),
                Color(0xFF0A0D12).copy(alpha = 0.58f),
                Color(0xFF080A0F).copy(alpha = 0.82f)
            )
        )
    }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(fallbackGlow)
        )
        Crossfade(
            targetState = artworkUri,
            animationSpec = ShioriMotion.lyricalTween(ShioriMotion.AMBIENT_BLEED_DURATION_MS),
            label = "ambient_artwork_crossfade",
            modifier = Modifier.fillMaxSize()
        ) { uri ->
            if (!uri.isNullOrBlank()) {
                ShioriCoverArt(
                    artworkUri = uri,
                    contentDescription = null,
                    cornerRadius = 0.dp,
                    showHairlineBorder = false,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.45f
                            scaleY = 1.45f
                            alpha = 0.64f
                        }
                        .blur(85.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrim)
        )
    }
}

@Composable
private fun NowPlayingTopHeader(
    collapseLabel: String,
    onCollapse: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .clip(CircleShape)
                .clickable(onClick = onCollapse)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(4.5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.34f))
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.11f))
                .clickable(onClick = onCollapse)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = ShioriIcons.ExpandMore,
                contentDescription = collapseLabel,
                tint = Color.White.copy(alpha = 0.86f),
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = collapseLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.86f)
            )
        }
    }
}

@Composable
private fun NowPlayingLeftStage(
    state: SharedPlaybackState,
    positionMs: Long,
    isFavorite: Boolean,
    rightTab: NowPlayingRightTab,
    outputCardOpen: Boolean,
    onSelectTab: (NowPlayingRightTab) -> Unit,
    onToggleOutputCard: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current

    val safeDuration = state.durationMs.coerceAtLeast(1L)
    val externalFraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    var isSeeking by remember(state.currentTrack?.uri) { mutableStateOf(false) }
    var seekFraction by remember(state.currentTrack?.uri) { mutableFloatStateOf(externalFraction) }
    val displayFraction = if (isSeeking) seekFraction else externalFraction
    val displayPosMs = if (isSeeking) ScrubberMath.positionMsForFraction(seekFraction, safeDuration) else positionMs
    val remainingMs = (state.durationMs - displayPosMs).coerceAtLeast(0L)

    val coverInset by animateDpAsState(
        targetValue = if (state.isPlaying) 4.dp else 18.dp,
        animationSpec = ShioriMotion.sheetSpring(),
        label = "cover_pause_shrink"
    )
    val coverShadow by animateDpAsState(
        targetValue = if (state.isPlaying) 28.dp else 10.dp,
        animationSpec = ShioriMotion.lyricalTween(420),
        label = "cover_shadow"
    )
    val artworkShape = remember { FlamingoRoundedCornerShape(18.dp) }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (!compact) {
            Box(
                modifier = Modifier
                    .widthIn(max = 380.dp)
                    .fillMaxWidth(0.90f)
                    .aspectRatio(1f),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = state.currentTrack,
                    contentKey = { it?.uri },
                    transitionSpec = {
                        (fadeIn(ShioriMotion.lyricalTween(ShioriMotion.COVER_DRIFT_DURATION_MS)) +
                            slideInHorizontally(ShioriMotion.lyricalTween(ShioriMotion.COVER_DRIFT_DURATION_MS)) { it / 9 } +
                            scaleIn(ShioriMotion.lyricalTween(ShioriMotion.COVER_DRIFT_DURATION_MS), initialScale = 0.95f)) togetherWith
                            (fadeOut(ShioriMotion.lyricalTween(340)) +
                                slideOutHorizontally(ShioriMotion.lyricalTween(340)) { -it / 12 } +
                                scaleOut(ShioriMotion.lyricalTween(340), targetScale = 0.96f))
                    },
                    label = "cover_watercolor_drift",
                    modifier = Modifier.fillMaxSize()
                ) { track ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(coverInset)
                            .shadow(
                                elevation = coverShadow,
                                shape = artworkShape,
                                ambientColor = Color.Black.copy(alpha = 0.55f),
                                spotColor = Color.Black.copy(alpha = 0.72f)
                            )
                    ) {
                        ShioriCoverArt(
                            artworkUri = track?.artworkUri,
                            contentDescription = track?.title,
                            shape = artworkShape,
                            placeholderIconSize = 72.dp,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(22.dp))
        }

        Column(
            modifier = Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (compact) {
                    ShioriCoverArt(
                        artworkUri = state.currentTrack?.artworkUri,
                        contentDescription = state.currentTrack?.title,
                        cornerRadius = 12.dp,
                        placeholderIconSize = 26.dp,
                        modifier = Modifier.size(60.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.currentTrack?.title ?: strings.notPlaying,
                        fontSize = if (compact) 19.sp else 22.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.currentTrack?.let { track ->
                            if (track.album.isNotBlank()) "${track.artist} — ${track.album}" else track.artist
                        }.orEmpty(),
                        fontSize = 14.sp,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = if (isFavorite) 0.22f else 0.11f))
                        .clickable(onClick = onToggleFavorite),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isFavorite) ShioriIcons.Star else ShioriIcons.StarBorder,
                        contentDescription = strings.actionToggleFavorite,
                        tint = if (isFavorite) colors.primary else Color.White.copy(alpha = 0.84f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            FlamingoPillScrubber(
                fraction = displayFraction,
                enabled = state.currentTrack != null && state.durationMs > 0L,
                onDragStateChange = { dragging -> isSeeking = dragging },
                onPreviewFraction = { frac -> seekFraction = frac },
                onSeekCommit = { frac ->
                    onSeekTo(ScrubberMath.positionMsForFraction(frac, safeDuration))
                },
                activeColor = Color.White.copy(alpha = 0.94f),
                trackColor = Color.White.copy(alpha = 0.24f),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatSharedDurationMs(displayPosMs),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.64f)
                )
                ShioriQualityBadge(
                    quality = state.audioQuality,
                    onDarkSurface = true
                )
                Text(
                    text = "-${formatSharedDurationMs(remainingMs)}",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.64f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                NowPlayingModeButton(
                    icon = ShioriIcons.Shuffle,
                    contentDescription = if (state.shuffleEnabled) strings.shuffleOn else strings.shuffleOff,
                    active = state.shuffleEnabled,
                    onClick = onToggleShuffle
                )
                IconButton(onClick = onPrevious, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = ShioriIcons.SkipPrevious,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) ShioriIcons.Pause else ShioriIcons.Play,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }
                IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = ShioriIcons.SkipNext,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
                NowPlayingModeButton(
                    icon = if (state.repeatMode == RepeatMode.ONE) ShioriIcons.RepeatOne else ShioriIcons.Repeat,
                    contentDescription = when (state.repeatMode) {
                        RepeatMode.OFF -> strings.repeatOff
                        RepeatMode.ALL -> strings.repeatAll
                        RepeatMode.ONE -> strings.repeatOne
                    },
                    active = state.repeatMode != RepeatMode.OFF,
                    onClick = onCycleRepeat
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                NowPlayingAnchorIcon(
                    icon = ShioriIcons.Lyrics,
                    contentDescription = strings.lyricsTab,
                    active = rightTab == NowPlayingRightTab.LYRICS && !outputCardOpen,
                    onClick = { onSelectTab(NowPlayingRightTab.LYRICS) }
                )
                NowPlayingAnchorIcon(
                    icon = ShioriIcons.Devices,
                    contentDescription = strings.outputCardTitle,
                    active = outputCardOpen,
                    onClick = onToggleOutputCard
                )
                NowPlayingAnchorIcon(
                    icon = ShioriIcons.QueueMusic,
                    contentDescription = strings.queueTab,
                    active = rightTab == NowPlayingRightTab.QUEUE && !outputCardOpen,
                    onClick = { onSelectTab(NowPlayingRightTab.QUEUE) }
                )
            }
        }
    }
}

@Composable
private fun NowPlayingRightStage(
    tab: NowPlayingRightTab,
    state: SharedPlaybackState,
    positionMs: Long,
    settings: AppSettings,
    cjkVerticalEligible: Boolean,
    onSeekTo: (Long) -> Unit,
    onSkipToQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onToggleRuby: () -> Unit,
    onToggleTranslation: () -> Unit,
    onToggleVerticalCjk: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalShioriStrings.current

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                (fadeIn(ShioriMotion.lyricalTween(380)) +
                    slideInVertically(ShioriMotion.lyricalTween(420)) { it / 28 }) togetherWith
                    (fadeOut(ShioriMotion.lyricalTween(240)) +
                        slideOutVertically(ShioriMotion.lyricalTween(260)) { -it / 32 })
            },
            label = "now_playing_right_pane",
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { activeTab ->
            when (activeTab) {
                NowPlayingRightTab.LYRICS -> SharedRubyLyricsView(
                    lyrics = state.lyrics,
                    activeLineIndex = state.activeLyricIndex,
                    positionMs = positionMs,
                    durationMs = state.durationMs,
                    showRuby = settings.lyricFuriganaEnabled,
                    showTranslation = settings.nowPlayingTranslation,
                    verticalCjkMode = settings.landscapeVerticalCjkEnabled,
                    blurEnabled = settings.lyricBlurEffect,
                    onSeekTo = onSeekTo,
                    modifier = Modifier.fillMaxSize()
                )

                NowPlayingRightTab.QUEUE -> NowPlayingQueuePane(
                    queue = state.queue,
                    currentIndex = state.currentIndex,
                    onSkipToQueueIndex = onSkipToQueueIndex,
                    onRemoveFromQueue = onRemoveFromQueue,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = tab == NowPlayingRightTab.LYRICS && !state.lyrics.isEmpty,
            enter = fadeIn(ShioriMotion.lyricalTween(280)),
            exit = fadeOut(ShioriMotion.lyricalTween(200))
        ) {
            Row(
                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NowPlayingLyricPill(
                    label = "文あ",
                    active = settings.nowPlayingTranslation,
                    onClick = onToggleTranslation
                )
                if (state.lyrics.hasRuby) {
                    NowPlayingLyricPill(
                        label = strings.lyricsRuby,
                        active = settings.lyricFuriganaEnabled,
                        onClick = onToggleRuby
                    )
                }
                if (cjkVerticalEligible) {
                    NowPlayingLyricPill(
                        label = strings.lyricsVerticalCjk,
                        active = settings.landscapeVerticalCjkEnabled,
                        onClick = onToggleVerticalCjk
                    )
                }
            }
        }
    }
}

@Composable
private fun NowPlayingQueuePane(
    queue: List<MediaTrack>,
    currentIndex: Int,
    onSkipToQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalShioriStrings.current

    Column(
        modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = strings.upNext,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                color = Color.White
            )
            Text(
                text = strings.songsCountFormat(queue.size),
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.56f)
            )
        }

        if (queue.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = strings.queueEmpty,
                    fontSize = 15.sp,
                    color = Color.White.copy(alpha = 0.54f)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(queue, key = { idx, t -> "${idx}_${t.uri}" }) { idx, track ->
                    NowPlayingQueueRow(
                        track = track,
                        isCurrent = idx == currentIndex,
                        onClick = { onSkipToQueueIndex(idx) },
                        onRemove = { onRemoveFromQueue(idx) }
                    )
                }
            }
        }
    }
}

@Composable
private fun NowPlayingQueueRow(
    track: MediaTrack,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    val strings = LocalShioriStrings.current
    val rowShape = remember { FlamingoRoundedCornerShape(14.dp) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(
                if (isCurrent) Color.White.copy(alpha = 0.14f) else Color.Transparent,
                rowShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ShioriCoverArt(
            artworkUri = track.artworkUri,
            contentDescription = track.title,
            cornerRadius = 9.dp,
            placeholderIconSize = 18.dp,
            modifier = Modifier.size(44.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                fontSize = 14.5.sp,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isCurrent) Color.White else Color.White.copy(alpha = 0.90f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = track.artist,
                fontSize = 12.5.sp,
                color = Color.White.copy(alpha = 0.58f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = formatSharedDurationMs(track.durationMs),
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.48f)
        )
        IconButton(onClick = onRemove, modifier = Modifier.size(30.dp)) {
            Icon(
                imageVector = ShioriIcons.Close,
                contentDescription = strings.actionRemove,
                tint = Color.White.copy(alpha = 0.52f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun NowPlayingOutputGlassOverlay(
    volume: Float,
    showVolumeSlider: Boolean,
    onVolumeChange: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    val cardShape = remember { FlamingoRoundedCornerShape(24.dp) }
    val rowShape = remember { FlamingoRoundedCornerShape(14.dp) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.28f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .shadow(
                    elevation = 28.dp,
                    shape = cardShape,
                    ambientColor = Color.Black.copy(alpha = 0.55f),
                    spotColor = Color.Black.copy(alpha = 0.72f)
                )
                .clip(cardShape)
                .background(Color(0xFF1F222A).copy(alpha = 0.84f), cardShape)
                .hairlineBorder(cardShape, color = Color.White.copy(alpha = 0.22f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = strings.outputCardTitle,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = ShioriIcons.Close,
                        contentDescription = strings.actionCancel,
                        tint = Color.White.copy(alpha = 0.70f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(rowShape)
                    .background(Color.White.copy(alpha = 0.12f), rowShape)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = ShioriIcons.Devices,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = strings.outputLocalDevice,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = ShioriIcons.Check,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp)
                )
            }

            Text(
                text = strings.outputConnectHint,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = Color.White.copy(alpha = 0.58f)
            )

            if (showVolumeSlider) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = if (volume <= 0.01f) ShioriIcons.VolumeOff else ShioriIcons.VolumeUp,
                        contentDescription = strings.volume,
                        tint = Color.White.copy(alpha = 0.80f),
                        modifier = Modifier.size(20.dp)
                    )
                    FlamingoPillScrubber(
                        fraction = volume,
                        enabled = true,
                        onPreviewFraction = onVolumeChange,
                        onSeekCommit = onVolumeChange,
                        restingHeight = 28.dp,
                        activeHeight = 32.dp,
                        touchHeight = 36.dp,
                        activeColor = Color.White.copy(alpha = 0.92f),
                        trackColor = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${(volume * 100).toInt()}%",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                }
            }
        }
    }
}

@Composable
private fun NowPlayingModeButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(if (active) Color.White.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) Color.White else Color.White.copy(alpha = 0.54f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun NowPlayingAnchorIcon(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (active) Color.White.copy(alpha = 0.22f) else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) Color.White else Color.White.copy(alpha = 0.56f),
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
private fun NowPlayingLyricPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(
                if (active) Color.White.copy(alpha = 0.94f) else Color.White.copy(alpha = 0.12f)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) Color(0xFF14161C) else Color.White.copy(alpha = 0.84f)
        )
    }
}
