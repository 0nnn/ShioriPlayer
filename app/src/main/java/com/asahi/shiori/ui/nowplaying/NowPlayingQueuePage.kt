package com.asahi.shiori.ui.nowplaying

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.asahi.shiori.domain.adapter.toMediaTrack
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.playback.RepeatMode

/**
 * Thin Android `Track` overloads delegating directly to single-source `:shared-ui`
 * [PlayingHeaderBar] and [NowPlayingQueuePage].
 */
@Composable
fun PlayingHeaderBar(
    track: Track,
    isFavorite: Boolean,
    onBackToAlbum: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    coverModifier: Modifier = Modifier
) {
    val mediaTrack = remember(track) { track.toMediaTrack() }
    PlayingHeaderBar(
        track = mediaTrack,
        isFavorite = isFavorite,
        onBackToAlbum = onBackToAlbum,
        onToggleFavorite = onToggleFavorite,
        onMoreClick = onMoreClick,
        modifier = modifier,
        coverModifier = coverModifier
    )
}

@Composable
fun NowPlayingQueuePage(
    queue: List<Track>,
    playOrderIndices: List<Int>,
    currentIndex: Int,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val mediaQueue = remember(queue) { queue.map { it.toMediaTrack() } }
    NowPlayingQueuePage(
        queue = mediaQueue,
        playOrderIndices = playOrderIndices,
        currentIndex = currentIndex,
        shuffleEnabled = shuffleEnabled,
        repeatMode = RepeatMode.fromCode(repeatMode),
        onToggleShuffle = onToggleShuffle,
        onCycleRepeat = onCycleRepeat,
        onSelectIndex = onSelectIndex,
        modifier = modifier
    )
}
