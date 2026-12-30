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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.ui.components.CoverQuality
import com.asahi.shiori.ui.components.FlamingoCoverImage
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
