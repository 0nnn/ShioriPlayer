package com.asahi.shiori.ui.nowplaying

import android.widget.Toast
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.asahi.shiori.domain.adapter.toMediaPlaylist
import com.asahi.shiori.domain.adapter.toMediaTrack
import com.asahi.shiori.domain.model.Playlist
import com.asahi.shiori.domain.model.Track
import com.asahi.shiori.domain.model.TrackTagDetails
import com.asahi.shiori.playback.SleepTimerState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Thin Android wrapper adding [PredictiveBackHandler] and [Toast] feedback around the
 * single-source `:shared-ui` [NowPlayingMoreSheetContent].
 */
@Composable
fun NowPlayingMoreSheet(
    visible: Boolean,
    isTopAnchor: Boolean,
    track: Track,
    isFavorite: Boolean,
    playlists: List<Playlist>,
    lyricTimeOffsetMs: Int,
    sleepTimerState: SleepTimerState = SleepTimerState(),
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: (Long) -> Unit,
    onAdjustLyricOffset: (Int) -> Unit,
    onResetLyricOffset: () -> Unit,
    onStartSleepTimer: (Int) -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    onSaveCover: ((Boolean) -> Unit) -> Unit,
    onShare: (String) -> Boolean,
    onCopy: (String, String) -> Unit,
    onLoadTagDetails: suspend () -> TrackTagDetails?,
    onSuppressBackdropBlurChange: (Boolean) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val scope = rememberCoroutineScope()
    val backCancelSpring = remember { spring<Float>(dampingRatio = 0.80f, stiffness = 440f) }

    var page by remember { mutableStateOf(MoreMenuPage.Main) }
    val backScrubAnim = remember { Animatable(0f) }
    var backSwipeDir by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(visible, track.uri) {
        backScrubAnim.snapTo(0f)
        if (!visible) page = MoreMenuPage.Main
    }

    if (visible) {
        PredictiveBackHandler(enabled = true) { progressFlow ->
            try {
                progressFlow.collect { event ->
                    val rawP = event.progress.coerceIn(0f, 1f)
                    val curvedP = 1f - (1f - rawP) * (1f - rawP)
                    backSwipeDir = if (event.swipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                    backScrubAnim.snapTo(curvedP)
                }
                backScrubAnim.snapTo(0f)
                if (page != MoreMenuPage.Main) {
                    page = MoreMenuPage.Main
                } else {
                    onDismiss()
                }
            } catch (_: CancellationException) {
                scope.launch {
                    backScrubAnim.animateTo(0f, backCancelSpring)
                }
            }
        }
    }

    val mediaTrack = remember(track) { track.toMediaTrack() }
    val mediaPlaylists = remember(playlists) { playlists.map { it.toMediaPlaylist() } }

    NowPlayingMoreSheetContent(
        visible = visible,
        isTopAnchor = isTopAnchor,
        track = mediaTrack,
        isFavorite = isFavorite,
        playlists = mediaPlaylists,
        lyricTimeOffsetMs = lyricTimeOffsetMs,
        sleepTimerState = sleepTimerState,
        currentPage = page,
        onPageChange = { page = it },
        onToggleFavorite = onToggleFavorite,
        onAddToPlaylist = onAddToPlaylist,
        onAdjustLyricOffset = onAdjustLyricOffset,
        onResetLyricOffset = onResetLyricOffset,
        onStartSleepTimer = onStartSleepTimer,
        onCancelSleepTimer = onCancelSleepTimer,
        onSaveCover = onSaveCover,
        onShare = onShare,
        onCopy = onCopy,
        onFeedbackMessage = { msg ->
            Toast.makeText(appContext, msg, Toast.LENGTH_SHORT).show()
        },
        onLoadTagDetails = onLoadTagDetails,
        onSuppressBackdropBlurChange = onSuppressBackdropBlurChange,
        backScrubProgress = backScrubAnim.value,
        backSwipeDir = backSwipeDir,
        onDismiss = onDismiss
    )
}
