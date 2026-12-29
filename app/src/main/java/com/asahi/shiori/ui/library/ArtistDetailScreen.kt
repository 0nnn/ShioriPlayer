package com.asahi.shiori.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.domain.adapter.toMediaTrack
import com.asahi.shiori.domain.model.Track

@Composable
fun ArtistDetailScreen(
    artistName: String,
    onBack: () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val tracksFlow = remember(artistName) { viewModel.observeArtistTracks(artistName) }
    val tracks by tracksFlow.collectAsState(initial = emptyList())
    val currentTrackUri by viewModel.currentTrackUri.collectAsState()

    val trackByUri = remember(tracks) { tracks.associateBy { it.uri.toString() } }
    val mediaTracks = remember(tracks) { tracks.map(Track::toMediaTrack) }

    ArtistDetailContent(
        artistName = artistName,
        tracks = mediaTracks,
        currentTrackUri = currentTrackUri,
        onBack = onBack,
        onPlayTrack = { mediaTrack, _ ->
            val target = trackByUri[mediaTrack.uri] ?: return@ArtistDetailContent
            viewModel.playTrack(target, tracks)
        },
        onPlayShuffled = { viewModel.playShuffled(tracks) }
    )
}
