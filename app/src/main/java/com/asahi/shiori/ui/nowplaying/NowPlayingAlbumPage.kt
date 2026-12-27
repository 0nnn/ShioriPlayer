package com.asahi.shiori.ui.nowplaying

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.ui.components.CoverQuality
import com.asahi.shiori.ui.components.FlamingoCoverImage
import com.asahi.shiori.ui.components.FlamingoHaptics
import com.asahi.shiori.ui.components.LocalHapticEnabled
import com.asahi.shiori.ui.components.effects.ShadowType
import com.asahi.shiori.ui.components.effects.overlayEffect

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NowPlayingAlbumPage(
    track: Track,
    isPlaying: Boolean,
    isFavorite: Boolean,
    fullScreenStaticCover: Boolean,
    onToggleFavorite: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    sharedCoverModifier: Modifier = Modifier
) {
    val coverInset by animateDpAsState(
        targetValue = if (isPlaying) 7.dp else 34.dp,
        animationSpec = if (isPlaying) {
            SpringSpec(stiffness = 300f, dampingRatio = 1f)
        } else {
            TweenSpec(durationMillis = 350, easing = EaseOutQuart)
        },
        label = "album_cover_inset"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.Bottom
    ) {
        if (fullScreenStaticCover) {
            Spacer(modifier = Modifier.weight(1f))
        } else {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 30.dp)
                    .padding(horizontal = 15.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                val squareSize = minOf(maxWidth - coverInset * 2, maxHeight - coverInset).coerceAtLeast(48.dp)
                FlamingoCoverImage(
                    uri = track.artworkUri,
                    cornerRadius = 9.dp,
                    quality = CoverQuality.FULL,
                    shadowAlpha = 0.24f,
                    shadowType = ShadowType.Large,
                    shadowOverlay = true,
                    modifier = Modifier
                        .padding(bottom = coverInset)
                        .size(squareSize)
                        .then(sharedCoverModifier)
                )
            }
        }

        AnimatedContent(
            targetState = track,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "album_track_meta",
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 32.dp, end = 28.dp)
        ) { current ->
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
                        text = current.title,
                        fontSize = 19.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(
                            iterations = Int.MAX_VALUE,
                            velocity = 36.dp
                        )
                    )
                    Text(
                        text = current.artist,
                        fontSize = 18.5.sp,
                        color = Color.White.copy(alpha = 0.48f),
                        maxLines = 1,
                        modifier = Modifier
                            .overlayEffect()
                            .basicMarquee(
                                iterations = Int.MAX_VALUE,
                                velocity = 36.dp
                            )
                    )
                }

                TrackMetaActionButtons(
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite,
                    onMoreClick = onMoreClick
                )
            }
        }
    }
}

@Composable
internal fun TrackMetaActionButtons(
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onMoreClick: () -> Unit
) {
    val view = LocalView.current
    val hapticEnabled = LocalHapticEnabled.current

    // ic_nowplaying_favorite* and ic_nowplaying_more already include their 28dp circular backing,
    // and ic_nowplaying_more's dots are drawn vertically so rotate 90deg for horizontal ellipsis.
    Row(
        modifier = Modifier.overlayEffect(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = false, radius = 20.dp)
                ) {
                    FlamingoHaptics.click(view, hapticEnabled)
                    onToggleFavorite()
                },
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = isFavorite,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "album_favorite_icon"
            ) { fav ->
                Icon(
                    painter = painterResource(
                        id = if (fav) {
                            R.drawable.ic_nowplaying_favorited
                        } else {
                            R.drawable.ic_nowplaying_favorite
                        }
                    ),
                    contentDescription = stringResource(
                        id = if (fav) R.string.nowplaying_more_fav_remove else R.string.nowplaying_more_fav_add
                    ),
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(36.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(bounded = false, radius = 20.dp)
                ) {
                    FlamingoHaptics.click(view, hapticEnabled)
                    onMoreClick()
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_nowplaying_more),
                contentDescription = stringResource(id = R.string.nowplaying_more_details),
                tint = Color.White,
                modifier = Modifier
                    .size(28.dp)
                    .graphicsLayer { rotationZ = 90f }
            )
        }
    }
}
