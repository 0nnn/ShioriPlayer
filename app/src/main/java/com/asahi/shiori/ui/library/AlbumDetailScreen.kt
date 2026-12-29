package com.asahi.shiori.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.domain.adapter.toMediaTrack
import com.asahi.shiori.domain.model.Track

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

    val trackByUri = remember(tracks) { tracks.associateBy { it.uri.toString() } }
    val mediaTracks = remember(tracks) { tracks.map(Track::toMediaTrack) }

    AlbumDetailContent(
        albumName = albumName,
        tracks = mediaTracks,
        currentTrackUri = currentTrackUri,
        onBack = onBack,
        onPlayTrack = { mediaTrack, _ ->
            val target = trackByUri[mediaTrack.uri] ?: return@AlbumDetailContent
            viewModel.playTrack(target, tracks)
        },
        onPlayShuffled = { viewModel.playShuffled(tracks) },
        onOpenArtist = onOpenArtist
    )
}
