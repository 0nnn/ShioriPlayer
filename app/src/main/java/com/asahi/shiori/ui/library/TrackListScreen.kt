package com.asahi.shiori.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.asahi.shiori.domain.adapter.toMediaTrack
import com.asahi.shiori.domain.model.Track

@Composable
fun TrackListScreen(
    title: String,
    tracks: List<Track>,
    enableSort: Boolean,
    viewModel: LibraryViewModel,
    onBack: () -> Unit,
    playlistId: Long? = null,
    isFavorites: Boolean = false
) {
    val settings by viewModel.settings.collectAsState()
    val currentTrackUri by viewModel.currentTrackUri.collectAsState()

    val trackByUri = remember(tracks) { tracks.associateBy { it.uri.toString() } }
    val mediaTracks = remember(tracks) { tracks.map(Track::toMediaTrack) }

    TrackListContent(
        title = title,
        tracks = mediaTracks,
        currentTrackUri = currentTrackUri,
        onBack = onBack,
        enableSort = enableSort,
        sortOrder = settings.songSortOrder,
        sortDescending = settings.sortDescending,
        onSelectSortOrder = viewModel::setSortOrder,
        onSelectSortDescending = viewModel::setSortDescending,
        isFavoritesScreen = isFavorites,
        onPlayTrack = { mediaTrack, queue, _, fromSearch ->
            val target = trackByUri[mediaTrack.uri] ?: return@TrackListContent
            val androidQueue = queue.mapNotNull { trackByUri[it.uri] }
            viewModel.playTrack(
                track = target,
                queue = androidQueue.ifEmpty { tracks },
                allTracks = tracks,
                fromSearch = fromSearch
            )
        },
        onPlayShuffled = { queue ->
            val androidQueue = queue.mapNotNull { trackByUri[it.uri] }
            viewModel.playShuffled(androidQueue.ifEmpty { tracks })
        },
        onRemoveFromPlaylist = playlistId?.let { id ->
            { uriStr -> viewModel.removeTrackFromPlaylist(id, uriStr) }
        },
        onToggleFavorite = if (isFavorites) {
            { uriStr -> viewModel.toggleFavorite(uriStr) }
        } else {
            null
        }
    )
}
