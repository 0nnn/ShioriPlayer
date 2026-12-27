package com.asahi.shiori.ui.nowplaying

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.ui.components.CoverQuality
import com.asahi.shiori.ui.components.FlamingoCoverImage
import com.asahi.shiori.ui.components.FlamingoHaptics
import com.asahi.shiori.ui.components.LocalHapticEnabled
import com.asahi.shiori.ui.components.effects.cutoutEffect
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape

@Composable
internal fun CompactLandscapeQueuePane(
    queue: List<Track>,
    playOrderIndices: List<Int>,
    currentIndex: Int,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    isShort: Boolean,
    onClose: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current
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

    Column(
        modifier = modifier.padding(
            start = 12.dp,
            end = 10.dp,
            top = if (isShort) 4.dp else 8.dp,
            bottom = if (isShort) 4.dp else 6.dp
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClose
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = stringResource(id = R.string.action_back),
                    tint = Color.White.copy(alpha = 0.80f),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = stringResource(id = R.string.nowplaying_queue_title),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                    color = Color.White.copy(alpha = 0.96f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompactQueueModePill(
                    active = shuffleEnabled,
                    iconRes = R.drawable.ic_nowplaying_shuffle,
                    contentDescription = "Shuffle",
                    onClick = {
                        FlamingoHaptics.click(view, hapticEnabled)
                        onToggleShuffle()
                    }
                )
                CompactQueueModePill(
                    active = repeatMode != Player.REPEAT_MODE_OFF,
                    iconRes = if (repeatMode == Player.REPEAT_MODE_ONE) {
                        R.drawable.ic_nowplaying_repeatone
                    } else {
                        R.drawable.ic_nowplaying_repeat
                    },
                    contentDescription = "Repeat",
                    onClick = {
                        FlamingoHaptics.click(view, hapticEnabled)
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
                    text = stringResource(id = R.string.nowplaying_queue_empty),
                    fontSize = 13.5.sp,
                    color = Color.White.copy(alpha = 0.55f)
                )
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.05f to Color.Black,
                                0.88f to Color.Black,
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
                    val item = queue[originalIdx]
                    val isCurrent = originalIdx == currentIndex
                    val rowShape = remember { FlamingoRoundedCornerShape(12.dp) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .clip(rowShape)
                            .background(if (isCurrent) Color.White.copy(alpha = 0.10f) else Color.Transparent)
                            .clickable {
                                FlamingoHaptics.click(view, hapticEnabled)
                                onSelectIndex(originalIdx)
                            }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FlamingoCoverImage(
                            uri = item.artworkUri,
                            cornerRadius = 6.dp,
                            quality = CoverQuality.THUMB,
                            modifier = Modifier.size(42.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                fontSize = 14.sp,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                color = Color.White.copy(alpha = if (isCurrent) 1f else 0.88f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.artist,
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.52f),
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
private fun CompactQueueModePill(
    active: Boolean,
    iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit
) {
    val bgAlpha by animateFloatAsState(
        targetValue = if (active) 0.88f else 0f,
        animationSpec = tween(180),
        label = "compact_queue_mode_pill"
    )
    val shape = remember { FlamingoRoundedCornerShape(8.dp) }
    Box(
        modifier = Modifier
            .size(30.dp)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .clip(shape)
            .background(Color.White.copy(alpha = bgAlpha))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier
                .size(28.dp)
                .cutoutEffect(enabled = active)
        )
    }
}
