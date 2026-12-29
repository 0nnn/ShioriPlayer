package com.asahi.shiori.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.model.AppSettings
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
 * Shared Two-Pane Now Playing overlay for Desktop and Samsung DeX / Tablets.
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
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    val metrics = LocalWindowMetrics.current
    val useTwoPane = metrics.useTwoPaneNowPlaying || metrics.widthDp >= 780.dp
    var rightTab by remember { mutableStateOf(NowPlayingRightTab.LYRICS) }
    val cjkVerticalEligible = remember(state.lyrics) {
        VerticalLyricHelper.isCjkVerticalEligible(state.lyrics)
    }

    val backdropBrush = remember(colors.isDark, colors.primary, colors.background) {
        Brush.verticalGradient(
            colors = if (colors.isDark) {
                listOf(
                    colors.primary.copy(alpha = 0.22f),
                    Color(0xFF0C0C0F),
                    Color(0xFF070709)
                )
            } else {
                listOf(
                    colors.primary.copy(alpha = 0.12f),
                    colors.groupedBackground,
                    colors.background
                )
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(backdropBrush)
            .padding(horizontal = 28.dp, vertical = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.surfaceElevated)
                    .clickable(onClick = onCollapse)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = ShioriIcons.ExpandMore,
                    contentDescription = strings.collapseNowPlaying,
                    tint = colors.onBackground,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = strings.collapseNowPlaying,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onBackground
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SharedPillButton(
                    label = strings.lyricsTab,
                    emphasized = rightTab == NowPlayingRightTab.LYRICS,
                    onClick = { rightTab = NowPlayingRightTab.LYRICS }
                )
                SharedPillButton(
                    label = "${strings.queueTab} (${state.queue.size})",
                    emphasized = rightTab == NowPlayingRightTab.QUEUE,
                    onClick = { rightTab = NowPlayingRightTab.QUEUE }
                )
                if (rightTab == NowPlayingRightTab.LYRICS) {
                    SharedPillButton(
                        label = strings.lyricsRuby,
                        emphasized = settings.lyricFuriganaEnabled,
                        onClick = onToggleRuby
                    )
                    SharedPillButton(
                        label = strings.lyricsTranslation,
                        emphasized = settings.nowPlayingTranslation,
                        onClick = onToggleTranslation
                    )
                    if (cjkVerticalEligible) {
                        SharedPillButton(
                            label = strings.lyricsVerticalCjk,
                            emphasized = settings.landscapeVerticalCjkEnabled,
                            onClick = onToggleVerticalCjk
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        if (useTwoPane) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(32.dp)
            ) {
                NowPlayingLeftControlPane(
                    state = state,
                    positionMs = positionMs,
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite,
                    onTogglePlayPause = onTogglePlayPause,
                    onPrevious = onPrevious,
                    onNext = onNext,
                    onSeekTo = onSeekTo,
                    onVolumeChange = onVolumeChange,
                    onToggleShuffle = onToggleShuffle,
                    onCycleRepeat = onCycleRepeat,
                    showVolumeSlider = showVolumeSlider,
                    modifier = Modifier
                        .weight(0.44f)
                        .fillMaxHeight()
                )
                NowPlayingRightContentPane(
                    tab = rightTab,
                    state = state,
                    settings = settings,
                    onSeekTo = onSeekTo,
                    onSkipToQueueIndex = onSkipToQueueIndex,
                    onRemoveFromQueue = onRemoveFromQueue,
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
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                NowPlayingLeftControlPane(
                    state = state,
                    positionMs = positionMs,
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite,
                    onTogglePlayPause = onTogglePlayPause,
                    onPrevious = onPrevious,
                    onNext = onNext,
                    onSeekTo = onSeekTo,
                    onVolumeChange = onVolumeChange,
                    onToggleShuffle = onToggleShuffle,
                    onCycleRepeat = onCycleRepeat,
                    showVolumeSlider = showVolumeSlider,
                    modifier = Modifier.fillMaxWidth()
                )
                NowPlayingRightContentPane(
                    tab = rightTab,
                    state = state,
                    settings = settings,
                    onSeekTo = onSeekTo,
                    onSkipToQueueIndex = onSkipToQueueIndex,
                    onRemoveFromQueue = onRemoveFromQueue,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun NowPlayingLeftControlPane(
    state: SharedPlaybackState,
    positionMs: Long,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    showVolumeSlider: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current

    val safeDuration = state.durationMs.coerceAtLeast(1L)
    val externalFraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    var isSeeking by remember(state.currentTrack?.uri) { mutableStateOf(false) }
    var seekFraction by remember(state.currentTrack?.uri) { mutableFloatStateOf(externalFraction) }
    val displayFraction = if (isSeeking) seekFraction else externalFraction
    val displayPosMs = if (isSeeking) (seekFraction * safeDuration).toLong() else positionMs

    val qualityLabel = remember(state.audioQuality, strings) {
        buildList {
            if (state.audioQuality.isHiRes) add(strings.qualityHiRes)
            else if (state.audioQuality.isLossless) add(strings.qualityLossless)
            if (state.audioQuality.sampleRateHz > 0) add("${state.audioQuality.sampleRateHz / 1000f}kHz")
            if (state.audioQuality.bitrateKbps > 0) add("${state.audioQuality.bitrateKbps} kbps")
        }.joinToString(" · ")
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        ShioriCoverArt(
            artworkUri = state.currentTrack?.artworkUri,
            contentDescription = state.currentTrack?.title,
            cornerRadius = 18.dp,
            placeholderIconSize = 72.dp,
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth(0.88f)
                .aspectRatio(1f)
        )

        Spacer(modifier = Modifier.height(22.dp))

        Column(
            modifier = Modifier.widthIn(max = 390.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.currentTrack?.title ?: strings.notPlaying,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.currentTrack?.let { "${it.artist} — ${it.album}" }.orEmpty(),
                        fontSize = 14.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onToggleFavorite, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = if (isFavorite) ShioriIcons.Star else ShioriIcons.StarBorder,
                        contentDescription = strings.actionToggleFavorite,
                        tint = if (isFavorite) colors.primary else colors.textSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            if (qualityLabel.isNotBlank()) {
                Text(
                    text = qualityLabel,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary
                )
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
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(formatSharedDurationMs(displayPosMs), fontSize = 11.5.sp, color = colors.textSecondary)
                ShioriQualityBadge(quality = state.audioQuality)
                Text(formatSharedDurationMs(state.durationMs), fontSize = 11.5.sp, color = colors.textSecondary)
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleShuffle, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = ShioriIcons.Shuffle,
                        contentDescription = if (state.shuffleEnabled) strings.shuffleOn else strings.shuffleOff,
                        tint = if (state.shuffleEnabled) colors.primary else colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onPrevious, modifier = Modifier.size(46.dp)) {
                    Icon(
                        imageVector = ShioriIcons.SkipPrevious,
                        contentDescription = null,
                        tint = colors.onBackground,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(colors.primary)
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) ShioriIcons.Pause else ShioriIcons.Play,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }
                IconButton(onClick = onNext, modifier = Modifier.size(46.dp)) {
                    Icon(
                        imageVector = ShioriIcons.SkipNext,
                        contentDescription = null,
                        tint = colors.onBackground,
                        modifier = Modifier.size(30.dp)
                    )
                }
                IconButton(onClick = onCycleRepeat, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = if (state.repeatMode == RepeatMode.ONE) ShioriIcons.RepeatOne else ShioriIcons.Repeat,
                        contentDescription = when (state.repeatMode) {
                            RepeatMode.OFF -> strings.repeatOff
                            RepeatMode.ALL -> strings.repeatAll
                            RepeatMode.ONE -> strings.repeatOne
                        },
                        tint = if (state.repeatMode != RepeatMode.OFF) colors.primary else colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (showVolumeSlider) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (state.volume <= 0.01f) ShioriIcons.VolumeOff else ShioriIcons.VolumeUp,
                        contentDescription = strings.volume,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    FlamingoPillScrubber(
                        fraction = state.volume,
                        enabled = true,
                        onPreviewFraction = onVolumeChange,
                        onSeekCommit = onVolumeChange,
                        restingHeight = 5.dp,
                        activeHeight = 8.dp,
                        touchHeight = 22.dp,
                        modifier = Modifier.weight(1f)
                    )
                    Text("${(state.volume * 100).toInt()}%", fontSize = 12.sp, color = colors.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun NowPlayingRightContentPane(
    tab: NowPlayingRightTab,
    state: SharedPlaybackState,
    settings: AppSettings,
    onSeekTo: (Long) -> Unit,
    onSkipToQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FlamingoTheme.colors
    val strings = LocalShioriStrings.current
    val cardShape = remember { FlamingoRoundedCornerShape(20.dp) }
    val borderColor = if (colors.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)

    Box(
        modifier = modifier
            .clip(cardShape)
            .background(colors.cardBackground.copy(alpha = if (colors.isDark) 0.56f else 0.72f), cardShape)
            .hairlineBorder(cardShape, color = borderColor)
            .padding(14.dp)
    ) {
        when (tab) {
            NowPlayingRightTab.LYRICS -> SharedRubyLyricsView(
                lyrics = state.lyrics,
                activeLineIndex = state.activeLyricIndex,
                showRuby = settings.lyricFuriganaEnabled,
                showTranslation = settings.nowPlayingTranslation,
                verticalCjkMode = settings.landscapeVerticalCjkEnabled,
                onSeekTo = onSeekTo,
                modifier = Modifier.fillMaxSize()
            )

            NowPlayingRightTab.QUEUE -> {
                if (state.queue.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(text = strings.queueEmpty, fontSize = 14.sp, color = colors.textSecondary)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(state.queue, key = { idx, t -> "${idx}_${t.uri}" }) { idx, track ->
                            SharedTrackRow(
                                track = track,
                                isCurrent = idx == state.currentIndex,
                                leadingIndex = idx + 1,
                                showAlbumColumn = false,
                                onClick = { onSkipToQueueIndex(idx) },
                                trailingAction = {
                                    IconButton(
                                        onClick = { onRemoveFromQueue(idx) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = ShioriIcons.Close,
                                            contentDescription = strings.actionRemove,
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
