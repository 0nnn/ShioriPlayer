package com.asahi.shiori.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.domain.adapter.toMediaArtist
import com.asahi.shiori.domain.model.Artist

@Composable
fun ArtistsScreen(
    onBack: () -> Unit,
    onArtistClick: (String) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val artists by viewModel.artists.collectAsState()
    val mediaArtists = remember(artists) { artists.map(Artist::toMediaArtist) }

    ArtistsContent(
        artists = mediaArtists,
        onArtistClick = { onArtistClick(it.name) },
        onBack = onBack
    )
}
