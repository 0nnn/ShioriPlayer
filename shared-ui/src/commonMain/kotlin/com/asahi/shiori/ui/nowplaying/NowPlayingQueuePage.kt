package com.asahi.shiori.ui.nowplaying

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.playback.RepeatMode
import com.asahi.shiori.ui.components.ShioriCoverArt
import com.asahi.shiori.ui.components.ShioriNowPlayingIcons
import com.asahi.shiori.ui.components.effects.cutoutEffect
import com.asahi.shiori.ui.components.effects.overlayEffect
import com.asahi.shiori.ui.components.rememberPlatformHapticClick
import com.asahi.shiori.ui.strings.LocalShioriStrings
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape

/**
 * Compact track header used at the top of both Lyric and Queue pages.
 * The `62.dp` cover starts at `28.dp` to align with `LyricView`'s left edge.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlayingHeaderBar(
    track: MediaTrack,
    isFavorite: Boolean,
    onBackToAlbum: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    coverModifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onBackToAlbum
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ShioriCoverArt(
                artworkUri = track.artworkUri,
                contentDescription = track.title,
                cornerRadius = 8.dp,
                placeholderIconSize = 24.dp,
                modifier = Modifier
                    .size(62.dp)
                    .then(coverModifier)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(
                        iterations = Int.MAX_VALUE,
                        velocity = 36.dp
                    )
                )
                Text(
                    text = track.artist,
                    fontSize = 15.sp,
                    color = Color.White.copy(alpha = 0.62f),
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(
                        iterations = Int.MAX_VALUE,
                        velocity = 36.dp
                    )
                )
            }
        }
        Spacer(modifier = Modifier.width(6.dp))
        TrackMetaActionButtons(
            isFavorite = isFavorite,
            onToggleFavorite = onToggleFavorite,
            onMoreClick = onMoreClick
        )
    }
}

/**
 * Single-source NowPlaying Up-Next Queue pane shared across Android and Desktop.
 */
@Composable
fun NowPlayingQueuePage(
    queue: List<MediaTrack>,
    playOrderIndices: List<Int>,
    currentIndex: Int,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val hapticClick = rememberPlatformHapticClick()
    val strings = LocalShioriStrings.current
    val displayIndices = remember(queue.size, playOrderIndices) {
        if (playOrderIndices.size == queue.size) playOrderIndices else queue.indices.toList()
    }
    val activeDisplayPos = displayIndices.indexOf(currentIndex)
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = activeDisplayPos.coerceAtLeast(0)
    )

    LaunchedEffect(activeDisplayPos) {
        if (activeDisplayPos >= 0 && !listState.isScrollInProgress) {
            runCatching { listState.animateScrollToItem(activeDisplayPos) }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = strings.upNext,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.94f)
                )
                Text(
                    text = strings.nowPlayingQueueCountFormat(queue.size),
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    modifier = Modifier
                        .overlayEffect()
                        .alpha(0.38f)
                )
            }
            Row(
                modifier = Modifier
                    .overlayEffect()
                    .alpha(0.60f),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ModePillButton(
                    active = shuffleEnabled,
                    icon = ShioriNowPlayingIcons.Shuffle,
                    contentDescription = strings.shuffleOff,
                    onClick = {
                        hapticClick()
                        onToggleShuffle()
                    }
                )
                ModePillButton(
                    active = repeatMode != RepeatMode.OFF,
                    icon = if (repeatMode == RepeatMode.ONE) {
                        ShioriNowPlayingIcons.RepeatOne
                    } else {
                        ShioriNowPlayingIcons.Repeat
                    },
                    contentDescription = when (repeatMode) {
                        RepeatMode.ONE -> strings.repeatOne
                        RepeatMode.ALL -> strings.repeatAll
                        RepeatMode.OFF -> strings.repeatOff
                    },
                    onClick = {
                        hapticClick()
                        onCycleRepeat()
                    }
                )
            }
        }

        if (queue.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = strings.queueEmpty,
                    fontSize = 15.sp,
                    color = Color.White.copy(alpha = 0.55f)
                )
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 16.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.04f to Color.Black,
                                0.86f to Color.Black,
                                1f to Color.Transparent
                            ),
                            blendMode = BlendMode.DstIn
                        )
                    }
            ) {
                itemsIndexed(
                    items = displayIndices,
                    key = { _, originalIdx -> "${originalIdx}_${queue[originalIdx].uri}" }
                ) { _, originalIdx ->
                    val track = queue[originalIdx]
                    val isCurrent = originalIdx == currentIndex
                    val rowShape = remember { FlamingoRoundedCornerShape(10.dp) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clip(rowShape)
                            .background(if (isCurrent) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable {
                                hapticClick()
                                onSelectIndex(originalIdx)
                            }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ShioriCoverArt(
                            artworkUri = track.artworkUri,
                            contentDescription = track.title,
                            cornerRadius = 5.dp,
                            placeholderIconSize = 20.dp,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                fontSize = 15.sp,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                color = Color.White.copy(alpha = if (isCurrent) 1f else 0.88f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track.artist,
                                fontSize = 12.5.sp,
                                color = Color.White.copy(alpha = 0.56f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModePillButton(
    active: Boolean,
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    val bgAlpha by animateFloatAsState(
        targetValue = if (active) 0.90f else 0f,
        animationSpec = tween(180),
        label = "queue_mode_pill_alpha"
    )
    val shape = remember { FlamingoRoundedCornerShape(10.dp) }
    Box(
        modifier = Modifier
            .size(36.dp)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .clip(shape)
            .background(Color.White.copy(alpha = bgAlpha))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = icon,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "queue_mode_icon"
        ) { vector ->
            Icon(
                imageVector = vector,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier
                    .size(36.dp)
                    .cutoutEffect(enabled = active)
            )
        }
    }
}
