package com.asahi.shiori.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.R
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.ui.components.CoverQuality
import com.asahi.shiori.ui.components.FlamingoCoverImage
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoTitleBar
import com.asahi.shiori.ui.components.LocalBarBlurEnabled
import com.asahi.shiori.ui.components.LocalBottomBarInset
import com.asahi.shiori.ui.components.adaptiveTopBarTotalHeight
import com.asahi.shiori.ui.components.effects.ShadowType
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.cormor.overscroll.core.overScrollVertical
import com.cormor.overscroll.core.rememberOverscrollFlingBehavior
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

@Composable
fun AlbumDetailScreen(
    albumName: String,
    onBack: () -> Unit,
    onOpenArtist: (String) -> Unit = {},
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val tracksFlow = remember(albumName) { viewModel.observeAlbumTracks(albumName) }
    val tracks by tracksFlow.collectAsState(initial = emptyList())
    val currentTrackUri by viewModel.currentTrackUri.collectAsState()
    val colors = FlamingoTheme.colors
    val barBlurEnabled = LocalBarBlurEnabled.current
    val bottomInset = LocalBottomBarInset.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val hazeState = remember(albumName) { HazeState() }
    val listState = rememberLazyListState()

    val metrics = LocalWindowMetrics.current
    val isShortLandscape = metrics.isLandscape && metrics.heightDp < 520.dp
    val topBarTotalHeight = adaptiveTopBarTotalHeight(metrics)
    val useTwoPane = (metrics.widthDp >= 700.dp && metrics.isLandscape) || metrics.widthDp >= 840.dp
    val showSmallTitle = remember(listState, useTwoPane) {
        derivedStateOf {
            useTwoPane || listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 220
        }
    }

    val coverUri = tracks.firstOrNull { it.artworkUri != null }?.artworkUri
    val albumArtist = tracks.firstOrNull()?.albumArtist?.takeIf { it.isNotBlank() }
        ?: tracks.firstOrNull()?.artist.orEmpty()
    val totalMinutes = remember(tracks) {
        (tracks.sumOf { it.durationMs } / 60_000L).toInt().coerceAtLeast(if (tracks.isNotEmpty()) 1 else 0)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        if (useTwoPane) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = statusTop + topBarTotalHeight)
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = 240.dp, max = 360.dp)
                        .weight(0.38f)
                        .fillMaxHeight()
                        .padding(
                            start = 20.dp,
                            end = 18.dp,
                            top = if (isShortLandscape) 6.dp else 16.dp,
                            bottom = bottomInset
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    FlamingoCoverImage(
                        uri = coverUri,
                        cornerRadius = 11.dp,
                        quality = CoverQuality.MEDIUM,
                        shadowAlpha = 0.24f,
                        shadowType = ShadowType.Medium,
                        shadowOverlay = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = if (isShortLandscape) 152.dp else 268.dp)
                            .aspectRatio(1f)
                    )
                    Spacer(modifier = Modifier.height(if (isShortLandscape) 10.dp else 16.dp))
                    Text(
                        text = albumName,
                        fontSize = if (isShortLandscape) 17.sp else 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (albumArtist.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = albumArtist,
                            fontSize = if (isShortLandscape) 14.sp else 15.5.sp,
                            color = colors.primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .clickable { onOpenArtist(albumArtist) }
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = stringResource(id = R.string.page_library_album_info_others, tracks.size, totalMinutes),
                        fontSize = if (isShortLandscape) 12.sp else 13.sp,
                        color = colors.textSecondary
                    )
                    if (tracks.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(if (isShortLandscape) 10.dp else 16.dp))
                        PlayShuffleActionRow(
                            onPlay = { viewModel.playTrack(tracks.first(), tracks) },
                            onShuffle = { viewModel.playShuffled(tracks) }
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .width(0.5.dp)
                        .fillMaxHeight()
                        .background(colors.divider)
                )
                LazyColumn(
                    state = listState,
                    flingBehavior = rememberOverscrollFlingBehavior { listState },
                    contentPadding = PaddingValues(top = 8.dp, bottom = bottomInset, start = 6.dp, end = 12.dp),
                    modifier = Modifier
                        .weight(0.62f)
                        .fillMaxHeight()
                        .then(if (barBlurEnabled) Modifier.hazeSource(hazeState) else Modifier)
                        .overScrollVertical()
                ) {
                    itemsIndexed(
                        items = tracks,
                        key = { _, track -> track.uri.toString() }
                    ) { index, track ->
                        val numberLabel = track.trackNumber?.takeIf { it > 0 }?.toString() ?: (index + 1).toString()
                        val showArtist = track.artist.isNotBlank() && track.artist != albumArtist
                        AlbumTrackRow(
                            track = track,
                            numberLabel = numberLabel,
                            showArtist = showArtist,
                            isCurrent = currentTrackUri == track.uri.toString(),
                            onClick = { viewModel.playTrack(track, tracks) }
                        )
                        if (index < tracks.lastIndex) {
                            FlamingoDivider(
                                startIndent = 50.dp,
                                modifier = Modifier.padding(end = 18.dp)
                            )
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                flingBehavior = rememberOverscrollFlingBehavior { listState },
                contentPadding = PaddingValues(
                    top = statusTop + topBarTotalHeight,
                    bottom = bottomInset
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (barBlurEnabled) Modifier.hazeSource(hazeState) else Modifier)
                    .overScrollVertical()
            ) {
                item(key = "album_header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        FlamingoCoverImage(
                            uri = coverUri,
                            cornerRadius = 9.dp,
                            quality = CoverQuality.MEDIUM,
                            shadowAlpha = 0.23f,
                            shadowType = ShadowType.Medium,
                            shadowOverlay = false,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 34.dp)
                                .widthIn(max = 268.dp)
                                .aspectRatio(1f)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = albumName,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onBackground,
                            textAlign = TextAlign.Center
                        )
                        if (albumArtist.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = albumArtist,
                                fontSize = 16.sp,
                                color = colors.primary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .clickable { onOpenArtist(albumArtist) }
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(id = R.string.page_library_album_info_others, tracks.size, totalMinutes),
                            fontSize = 13.sp,
                            color = colors.textSecondary
                        )
                        if (tracks.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(16.dp))
                            PlayShuffleActionRow(
                                onPlay = { viewModel.playTrack(tracks.first(), tracks) },
                                onShuffle = { viewModel.playShuffled(tracks) }
                            )
                        }
                    }
                    FlamingoDivider(startIndent = 20.dp)
                }

                itemsIndexed(
                    items = tracks,
                    key = { _, track -> track.uri.toString() }
                ) { index, track ->
                    val numberLabel = track.trackNumber?.takeIf { it > 0 }?.toString() ?: (index + 1).toString()
                    val showArtist = track.artist.isNotBlank() && track.artist != albumArtist
                    AlbumTrackRow(
                        track = track,
                        numberLabel = numberLabel,
                        showArtist = showArtist,
                        isCurrent = currentTrackUri == track.uri.toString(),
                        onClick = { viewModel.playTrack(track, tracks) }
                    )
                    if (index < tracks.lastIndex) {
                        FlamingoDivider(
                            startIndent = 50.dp,
                            modifier = Modifier.padding(end = 18.dp)
                        )
                    }
                }
            }
        }

        FlamingoTitleBar(
            title = albumName,
            onBack = onBack,
            showSmallTitle = showSmallTitle,
            showBackdrop = showSmallTitle,
            surfaceColor = colors.background,
            hazeState = hazeState
        )
    }
}

@Composable
private fun AlbumTrackRow(
    track: Track,
    numberLabel: String,
    showArtist: Boolean,
    isCurrent: Boolean,
    onClick: () -> Unit
) {
    val colors = FlamingoTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = numberLabel,
            fontSize = 15.5.sp,
            color = if (isCurrent) colors.primary else colors.textSecondary,
            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(24.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isCurrent) colors.primary else colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (showArtist) {
                Text(
                    text = track.artist,
                    fontSize = 11.5.sp,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
