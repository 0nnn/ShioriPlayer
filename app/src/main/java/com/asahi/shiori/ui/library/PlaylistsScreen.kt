package com.asahi.shiori.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import com.asahi.shiori.domain.adapter.toMediaPlaylist
import com.asahi.shiori.domain.model.Playlist

@Composable
fun PlaylistsScreen(
    onBack: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenPlaylist: (Long, String) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val playlists by viewModel.playlists.collectAsState()
    val favoriteTracks by viewModel.favoriteTracks.collectAsState()
    val mediaPlaylists = remember(playlists) { playlists.map(Playlist::toMediaPlaylist) }

    PlaylistsContent(
        playlists = mediaPlaylists,
        favoriteCount = favoriteTracks.size,
        onOpenFavorites = onOpenFavorites,
        onOpenPlaylist = { onOpenPlaylist(it.id, it.name) },
        onCreatePlaylist = viewModel::createPlaylist,
        onRenamePlaylist = viewModel::renamePlaylist,
        onDeletePlaylist = viewModel::deletePlaylist,
        onBack = onBack
    )
}
