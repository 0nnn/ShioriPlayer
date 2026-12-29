package com.asahi.shiori.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.domain.adapter.toMediaAlbum
import com.asahi.shiori.domain.model.Album

@Composable
fun AlbumsScreen(
    onBack: () -> Unit,
    onAlbumClick: (String) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val albums by viewModel.albums.collectAsState()
    val mediaAlbums = remember(albums) { albums.map(Album::toMediaAlbum) }

    AlbumsContent(
        albums = mediaAlbums,
        onAlbumClick = { onAlbumClick(it.name) },
        onBack = onBack
    )
}
