package com.asahi.shiori.ui.library

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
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
import com.asahi.shiori.ui.components.CoverQuality
import com.asahi.shiori.ui.components.FlamingoCoverImage
import com.asahi.shiori.ui.components.FlamingoDivider
import com.asahi.shiori.ui.components.FlamingoListScreen
import com.asahi.shiori.ui.components.FlamingoTitleBar
import com.asahi.shiori.ui.components.LocalBarBlurEnabled
import com.asahi.shiori.ui.components.LocalBottomBarInset
import com.asahi.shiori.ui.components.TrackListItem
import com.asahi.shiori.ui.components.adaptiveTopBarTotalHeight
import com.asahi.shiori.ui.theme.FlamingoTheme
import com.asahi.shiori.ui.theme.LocalWindowMetrics
import com.cormor.overscroll.core.overScrollVertical
import com.cormor.overscroll.core.rememberOverscrollFlingBehavior
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

@Composable
fun ArtistDetailScreen(
    artistName: String,
    onBack: () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val tracksFlow = remember(artistName) { viewModel.observeArtistTracks(artistName) }
    val tracks by tracksFlow.collectAsState(initial = emptyList())
    val currentTrackUri by viewModel.currentTrackUri.collectAsState()
    val colors = FlamingoTheme.colors

    val metrics = LocalWindowMetrics.current
    val isShortLandscape = metrics.isLandscape && metrics.heightDp < 520.dp
    val topBarTotalHeight = adaptiveTopBarTotalHeight(metrics)
    val useTwoPane = (metrics.widthDp >= 700.dp && metrics.isLandscape) || metrics.widthDp >= 840.dp

    if (useTwoPane) {
        val barBlurEnabled = LocalBarBlurEnabled.current
        val bottomInset = LocalBottomBarInset.current
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val hazeState = remember(artistName) { HazeState() }
        val listState = rememberLazyListState()
        val showSmallTitle = remember { derivedStateOf { true } }
        val showBackdrop = remember(listState) {
            derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 8 }
        }
        val avatarUri = tracks.firstOrNull { it.artworkUri != null }?.artworkUri

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = statusTop + topBarTotalHeight)
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = 240.dp, max = 340.dp)
                        .weight(0.36f)
                        .fillMaxHeight()
                        .padding(
                            start = 20.dp,
                            end = 18.dp,
                            top = if (isShortLandscape) 8.dp else 20.dp,
                            bottom = bottomInset
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    FlamingoCoverImage(
                        uri = avatarUri,
                        shape = CircleShape,
                        quality = CoverQuality.MEDIUM,
                        placeholderRes = R.drawable.songcredits_monogram_person,
                        modifier = Modifier
                            .fillMaxWidth(0.76f)
                            .widthIn(max = if (isShortLandscape) 136.dp else 216.dp)
                            .aspectRatio(1f)
                    )
                    Spacer(modifier = Modifier.height(if (isShortLandscape) 10.dp else 16.dp))
                    Text(
                        text = artistName,
                        fontSize = if (isShortLandscape) 18.sp else 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onBackground,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = stringResource(id = R.string.page_library_album_desc, tracks.size),
                        fontSize = if (isShortLandscape) 12.5.sp else 13.5.sp,
                        color = colors.textSecondary
                    )
                    if (tracks.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(if (isShortLandscape) 12.dp else 18.dp))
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
                        .weight(0.64f)
                        .fillMaxHeight()
                        .then(if (barBlurEnabled) Modifier.hazeSource(hazeState) else Modifier)
                        .overScrollVertical()
                ) {
                    if (tracks.isEmpty()) {
                        item(key = "artist_tracks_empty_pane") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 72.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(id = R.string.page_library_empty_tracks),
                                    fontSize = 15.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = tracks,
                            key = { _, it -> it.uri.toString() }
                        ) { index, track ->
                            TrackListItem(
                                track = track,
                                isCurrent = currentTrackUri == track.uri.toString(),
                                onClick = { viewModel.playTrack(track, tracks) }
                            )
                            if (index < tracks.lastIndex) {
                                FlamingoDivider(startIndent = 84.dp)
                            }
                        }
                    }
                }
            }

            FlamingoTitleBar(
                title = artistName,
                onBack = onBack,
                showSmallTitle = showSmallTitle,
                showBackdrop = showBackdrop,
                surfaceColor = colors.background,
                hazeState = hazeState
            )
        }
    } else {
        FlamingoListScreen(
            title = artistName,
            subTitle = stringResource(id = R.string.page_library_album_desc, tracks.size),
            onBack = onBack,
            headerActions = {
                if (tracks.isNotEmpty()) {
                    PlayShuffleActionRow(
                        onPlay = { viewModel.playTrack(tracks.first(), tracks) },
                        onShuffle = { viewModel.playShuffled(tracks) },
                        modifier = Modifier
                            .padding(horizontal = 18.dp)
                            .padding(top = 6.dp, bottom = 14.dp)
                    )
                }
            }
        ) {
            if (tracks.isEmpty()) {
                item(key = "artist_tracks_empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 72.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(id = R.string.page_library_empty_tracks),
                            fontSize = 15.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = tracks,
                    key = { _, it -> it.uri.toString() }
                ) { index, track ->
                    TrackListItem(
                        track = track,
                        isCurrent = currentTrackUri == track.uri.toString(),
                        onClick = { viewModel.playTrack(track, tracks) }
                    )
                    if (index < tracks.lastIndex) {
                        FlamingoDivider(startIndent = 84.dp)
                    }
                }
            }
        }
    }
}
