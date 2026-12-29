package com.asahi.shiori.ui.components

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.asahi.shiori.domain.adapter.toMediaTrack
import com.asahi.shiori.domain.model.Track

/**
 * Thin Android [Track] overload forwarding to shared-ui's single-source [TrackListItem].
 */
@Composable
fun TrackListItem(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    trackNumberLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    val mediaTrack = remember(track) { track.toMediaTrack() }
    TrackListItem(
        track = mediaTrack,
        onClick = onClick,
        modifier = modifier,
        isCurrent = isCurrent,
        trackNumberLabel = trackNumberLabel,
        onLongClick = onLongClick,
        trailing = trailing
    )
}
