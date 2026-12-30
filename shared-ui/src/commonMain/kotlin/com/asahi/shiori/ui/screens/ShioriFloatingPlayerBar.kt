package com.asahi.shiori.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.playback.SharedPlaybackState
import com.asahi.shiori.ui.components.FlamingoPillScrubber
import com.asahi.shiori.ui.components.FlamingoSilkScrubber
import com.asahi.shiori.ui.components.ScrubberMath
import com.asahi.shiori.ui.components.ShioriCoverArt
import com.asahi.shiori.ui.components.ShioriIcons
import com.asahi.shiori.ui.components.hairlineBorder
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.ShioriMotion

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

internal fun formatSharedDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    val secStr = if (secs < 10L) "0$secs" else "$secs"
    return "$mins:$secStr"
}
