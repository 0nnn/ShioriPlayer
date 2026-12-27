package com.asahi.shiori.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.ui.components.CoverQuality
import com.asahi.shiori.ui.components.FlamingoCoverImage
import com.asahi.shiori.ui.components.FlamingoListScreen
import com.asahi.shiori.ui.components.effects.buildBlurredArtworkBitmap
import com.asahi.shiori.ui.components.hairlineBorder
import androidx.compose.ui.unit.isSpecified
import com.asahi.shiori.ui.theme.FlamingoRoundedCornerShape
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalStablePaneWidthDp
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.asahi.shiori.ui.theme.calculateAdaptiveImageLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenRecentlyPlayed: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val recommendations by viewModel.recommendations.collectAsState()
    val recentTracks by viewModel.recentTracks.collectAsState()
    val listenHistoryEnabled by viewModel.listenHistoryEnabled.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val hasTracks by viewModel.hasTracks.collectAsState()
    val colors = FlamingoTheme.colors

    FlamingoListScreen(
        title = stringResource(id = R.string.page_home_title),
        rightIcon = Icons.Outlined.AccountCircle,
        onRightIcon = onOpenSettings
    ) {
        if (!hasTracks) {
            item(key = "home_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 84.dp, horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (isScanning) {
                            CircularProgressIndicator(
                                color = colors.primary,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = stringResource(id = R.string.tip_scanning),
                                fontSize = 14.5.sp,
                                color = colors.textSecondary
                            )
                        } else {
                            Text(
                                text = stringResource(id = R.string.tip_no_song),
                                fontSize = 15.sp,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
            }
            return@FlamingoListScreen
        }

        if (recommendations.isNotEmpty()) {
            item(key = "home_recommendations") {
                RecommendSection(
                    recommendations = recommendations,
                    onRefresh = viewModel::refreshRecommendations,
                    onTrackClick = { track -> viewModel.playTrack(track, recommendations) }
                )
            }
        }

        if (listenHistoryEnabled && recentTracks.isNotEmpty()) {
            item(key = "home_recent") {
                RecentlyPlayedSection(
                    recentTracks = recentTracks,
                    onSeeAll = onOpenRecentlyPlayed,
                    onTrackClick = { track -> viewModel.playTrack(track, recentTracks) }
                )
            }
        }
    }
}

@Composable
private fun RecommendSection(
    recommendations: List<Track>,
    onRefresh: () -> Unit,
    onTrackClick: (Track) -> Unit
) {
    val colors = FlamingoTheme.colors
    val metrics = LocalWindowMetrics.current
    val isLandscape = metrics.isLandscape
    val isShortLandscape = isLandscape && metrics.heightDp < 520.dp
    val isWide = metrics.widthDp >= 600.dp
    val pagerState = rememberPagerState(pageCount = { recommendations.size })

    val cardWidth = when {
        !isLandscape -> 268.dp
        isShortLandscape -> 176.dp
        else -> 212.dp
    }
    val coverHeight = when {
        !isLandscape -> 268.dp
        isShortLandscape -> 148.dp
        else -> 196.dp
    }
    val infoHeight = when {
        !isLandscape -> 86.dp
        isShortLandscape -> 64.dp
        else -> 74.dp
    }
    val cornerRadius = when {
        !isLandscape -> 14.dp
        isShortLandscape -> 12.dp
        else -> 13.dp
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = if (isShortLandscape) 2.dp else 6.dp,
                bottom = if (isShortLandscape) 6.dp else 10.dp
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(id = R.string.home_recommend_title),
                fontWeight = FontWeight.Bold,
                fontSize = if (isShortLandscape) 18.sp else 20.sp,
                lineHeight = if (isShortLandscape) 20.sp else 22.sp,
                color = colors.onBackground
            )
            Box(
                modifier = Modifier
                    .size(if (isShortLandscape) 28.dp else 32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onRefresh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(id = R.string.home_refresh_recommendations),
                    tint = colors.primary,
                    modifier = Modifier.size(if (isShortLandscape) 18.dp else 20.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(if (isShortLandscape) 4.dp else 6.dp))

        HorizontalPager(
            state = pagerState,
            pageSize = PageSize.Fixed(cardWidth),
            pageSpacing = if (isShortLandscape) 10.dp else 12.dp,
            contentPadding = if (isWide) {
                PaddingValues(horizontal = 20.dp)
            } else {
                PaddingValues(start = 20.dp, end = 120.dp)
            },
            key = { index -> recommendations[index].uri.toString() },
            beyondViewportPageCount = 3
        ) { page ->
            val track = recommendations[page]
            RecommendCard(
                subTitle = stringResource(id = R.string.home_recommend_subtitle),
                track = track,
                cardWidth = cardWidth,
                coverHeight = coverHeight,
                infoHeight = infoHeight,
                cornerRadius = cornerRadius,
                compact = isShortLandscape,
                onClick = { onTrackClick(track) }
            )
        }
    }
}

@Composable
private fun RecommendCard(
    subTitle: String,
    track: Track,
    cardWidth: androidx.compose.ui.unit.Dp,
    coverHeight: androidx.compose.ui.unit.Dp,
    infoHeight: androidx.compose.ui.unit.Dp,
    cornerRadius: androidx.compose.ui.unit.Dp,
    compact: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val colors = FlamingoTheme.colors
    val blurredBitmap = remember(track.artworkUri) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(track.artworkUri) {
        val uri = track.artworkUri ?: return@LaunchedEffect
        blurredBitmap.value = withContext(Dispatchers.IO) {
            buildBlurredArtworkBitmap(context, uri, targetSizePx = 96)
        }
    }

    val shape = remember(cornerRadius) { FlamingoRoundedCornerShape(cornerRadius) }

    Column(modifier = Modifier.width(cardWidth)) {
        Text(
            text = subTitle,
            fontSize = if (compact) 12.5.sp else 14.sp,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(if (compact) 6.dp else 10.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(coverHeight + infoHeight)
                .clip(shape)
                .hairlineBorder(shape, color = Color.Gray.copy(alpha = 0.2f))
                .clickable(onClick = onClick)
        ) {
            FlamingoCoverImage(
                uri = track.artworkUri,
                cornerRadius = 0.dp,
                quality = CoverQuality.MEDIUM,
                showHairlineBorder = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(coverHeight)
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(infoHeight)
                    .background(Color.Black)
            ) {
                blurredBitmap.value?.let { bmp ->
                    Image(
                        bitmap = bmp,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        colorFilter = ColorFilter.tint(Color(0x33000000), BlendMode.Overlay),
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = if (compact) 12.dp else 18.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = track.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (compact) 14.sp else 15.5.sp,
                        lineHeight = if (compact) 15.sp else 16.sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = track.artist,
                        fontSize = if (compact) 11.5.sp else 13.sp,
                        lineHeight = if (compact) 12.sp else 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.68f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = track.album,
                        fontSize = if (compact) 11.sp else 12.5.sp,
                        lineHeight = if (compact) 12.sp else 13.sp,
                        color = Color.White.copy(alpha = 0.60f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentlyPlayedSection(
    recentTracks: List<Track>,
    onSeeAll: () -> Unit,
    onTrackClick: (Track) -> Unit
) {
    val colors = FlamingoTheme.colors
    val metrics = LocalWindowMetrics.current
    val isLandscape = metrics.isLandscape
    val isShortLandscape = isLandscape && metrics.heightDp < 520.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = if (isShortLandscape) 12.dp else 18.dp,
                bottom = 10.dp
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onSeeAll)
                .padding(horizontal = 20.dp, vertical = if (isShortLandscape) 4.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(id = R.string.home_recently_played_title),
                fontWeight = FontWeight.Bold,
                fontSize = if (isShortLandscape) 18.sp else 21.sp,
                color = colors.onBackground
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                painter = painterResource(id = R.drawable.ic_action_next),
                contentDescription = null,
                tint = colors.onBackground,
                modifier = Modifier
                    .height(if (isShortLandscape) 11.5.dp else 13.dp)
                    .alpha(0.42f)
            )
        }

        Spacer(modifier = Modifier.height(if (isShortLandscape) 6.dp else 8.dp))

        val stablePaneWidth = LocalStablePaneWidthDp.current
        val effectivePaneWidth = if (stablePaneWidth.isSpecified) stablePaneWidth else metrics.widthDp
        val itemSpacing = when {
            isShortLandscape -> 10.dp
            effectivePaneWidth >= 600.dp -> 14.dp
            else -> 12.dp
        }
        val cardSize = remember(effectivePaneWidth, isLandscape, isShortLandscape, itemSpacing) {
            when {
                isShortLandscape -> 112.dp
                isLandscape -> calculateAdaptiveImageLayout(
                    containerWidth = effectivePaneWidth,
                    startPadding = 20.dp,
                    endPadding = 20.dp,
                    minImageSize = 132.dp,
                    spacing = itemSpacing
                ).itemSize.coerceIn(132.dp, 156.dp)
                effectivePaneWidth >= 600.dp -> calculateAdaptiveImageLayout(
                    containerWidth = effectivePaneWidth,
                    startPadding = 20.dp,
                    endPadding = 20.dp,
                    minImageSize = 152.dp,
                    spacing = itemSpacing
                ).itemSize.coerceIn(152.dp, 196.dp)
                else -> 142.dp
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(itemSpacing)
        ) {
            items(
                items = recentTracks.take(20),
                key = { it.uri.toString() }
            ) { track ->
                val cardShape = remember { FlamingoRoundedCornerShape(10.dp) }
                Column(
                    modifier = Modifier
                        .width(cardSize)
                        .clip(cardShape)
                        .clickable { onTrackClick(track) }
                ) {
                    FlamingoCoverImage(
                        uri = track.artworkUri,
                        cornerRadius = 10.dp,
                        quality = CoverQuality.MEDIUM,
                        modifier = Modifier.size(cardSize)
                    )
                    Spacer(modifier = Modifier.height(if (isShortLandscape) 5.dp else 6.dp))
                    Text(
                        text = track.title,
                        fontSize = if (isShortLandscape) 13.sp else 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        fontSize = if (isShortLandscape) 11.5.sp else 12.sp,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
