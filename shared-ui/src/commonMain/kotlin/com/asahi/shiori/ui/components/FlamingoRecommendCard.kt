package com.asahi.shiori.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.asahi.shiori.domain.model.MediaTrack
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.ShioriMotion

/**
 * Pure recommendation picker ensuring deterministic variety per refresh seed.
 */
object HomeRecommendations {
    fun pick(tracks: List<MediaTrack>, seed: Int, limit: Int = 10): List<MediaTrack> {
        if (tracks.isEmpty() || limit <= 0) return emptyList()
        if (tracks.size <= limit && seed == 0) return tracks
        val rng = kotlin.random.Random(seed * 31 + tracks.size)
        // Prefer distinct albums first so the "Try These" carousel feels rich and varied
        val byAlbum = tracks.groupBy { it.album }
        val distinctAlbumFirst = byAlbum.values.map { group -> group[rng.nextInt(group.size)] }.shuffled(rng)
        if (distinctAlbumFirst.size >= limit) return distinctAlbumFirst.take(limit)
        val pickedUris = distinctAlbumFirst.map { it.uri }.toHashSet()
        val remainder = tracks.filterNot { it.uri in pickedUris }.shuffled(rng)
        return (distinctAlbumFirst + remainder).take(limit)
    }
}

/**
 * Authentic Android Shiori / Flamingo blurred-bottom recommendation card:
 * subtle "From Your Library" label above, crisp square cover on top, blurred-artwork
 * frosted dark panel with centered bold white Title / Artist / Album below.
 */
@Composable
fun FlamingoRecommendCard(
    subtitle: String,
    track: MediaTrack,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 244.dp,
    coverHeight: Dp = 244.dp,
    infoHeight: Dp = 86.dp,
    cornerRadius: Dp = 15.dp
) {
    val colors = FlamingoTheme.colors
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    val scale by animateFloatAsState(
        targetValue = if (hovered) 1.018f else 1f,
        animationSpec = ShioriMotion.microSpring(),
        label = "rec_card_scale"
    )
    val elevation by animateDpAsState(
        targetValue = if (hovered) 16.dp else 7.dp,
        animationSpec = ShioriMotion.microSpring(),
        label = "rec_card_elev"
    )
    val cardShape = remember(cornerRadius) { FlamingoRoundedCornerShape(cornerRadius) }
    val borderColor = if (colors.isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)

    Column(modifier = modifier.width(cardWidth)) {
        Text(
            text = subtitle,
            fontSize = 13.5.sp,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(8.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(coverHeight + infoHeight)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .shadow(
                    elevation = elevation,
                    shape = cardShape,
                    ambientColor = Color.Black.copy(alpha = if (colors.isDark) 0.45f else 0.12f),
                    spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.55f else 0.16f)
                )
                .clip(cardShape)
                .hairlineBorder(cardShape, color = borderColor)
                .hoverable(hoverSource)
                .clickable(onClick = onClick)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(coverHeight)
            ) {
                ShioriCoverArt(
                    artworkUri = track.artworkUri,
                    contentDescription = track.title,
                    shape = RectangleShape,
                    showHairlineBorder = false,
                    placeholderIconSize = 54.dp,
                    modifier = Modifier.fillMaxSize()
                )
                HoverPlayBadge(
                    visible = hovered,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(infoHeight)
                    .background(Color(0xFF17171B))
            ) {
                // Blurred artwork color bleed under centered typography
                ShioriCoverArt(
                    artworkUri = track.artworkUri,
                    contentDescription = null,
                    shape = RectangleShape,
                    showHairlineBorder = false,
                    placeholderIconSize = 24.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.35f
                            scaleY = 1.35f
                        }
                        .blur(24.dp)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.42f),
                                    Color.Black.copy(alpha = 0.62f)
                                )
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = track.title,
                        fontSize = 15.5.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = track.artist,
                        fontSize = 13.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.74f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = track.album,
                        fontSize = 12.sp,
                        lineHeight = 14.sp,
                        color = Color.White.copy(alpha = 0.58f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Square artwork card with desktop hover micro-lift and floating Play badge.
 */
@Composable
fun FlamingoArtworkTile(
    artworkUri: String?,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    titleHighlighted: Boolean = false,
    cornerRadius: Dp = 12.dp,
    onQuickPlay: (() -> Unit)? = null
) {
    val colors = FlamingoTheme.colors
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    val scale by animateFloatAsState(
        targetValue = if (hovered) 1.022f else 1f,
        animationSpec = ShioriMotion.microSpring(),
        label = "art_tile_scale"
    )
    val tileShape = remember(cornerRadius) { FlamingoRoundedCornerShape(cornerRadius) }

    Column(
        modifier = modifier
            .hoverable(hoverSource)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .shadow(
                    elevation = if (hovered) 12.dp else 5.dp,
                    shape = tileShape,
                    ambientColor = Color.Black.copy(alpha = if (colors.isDark) 0.42f else 0.08f),
                    spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.52f else 0.12f)
                )
        ) {
            ShioriCoverArt(
                artworkUri = artworkUri,
                contentDescription = title,
                cornerRadius = cornerRadius,
                placeholderIconSize = 40.dp,
                modifier = Modifier.fillMaxSize()
            )
            HoverPlayBadge(
                visible = hovered,
                onClick = onQuickPlay,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (titleHighlighted) colors.primary else colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 12.5.sp,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun HoverPlayBadge(
    visible: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val colors = FlamingoTheme.colors
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(ShioriMotion.lyricalTween(180)) + scaleIn(ShioriMotion.microSpring(), initialScale = 0.82f),
        exit = fadeOut(ShioriMotion.lyricalTween(140)) + scaleOut(ShioriMotion.lyricalTween(140), targetScale = 0.85f),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .shadow(
                    elevation = 8.dp,
                    shape = CircleShape,
                    spotColor = Color.Black.copy(alpha = 0.28f)
                )
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.92f))
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = ShioriIcons.Play,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
